#!/usr/bin/env python3
"""Fetch ADM1 boundaries and city points, then rasterize them for the Forge client."""
from __future__ import annotations

import io
import json
import math
import os
import sys
import time
import urllib.request
import zipfile
from pathlib import Path
from typing import Any

try:
    from PIL import Image, ImageDraw
except ImportError as exc:
    raise SystemExit("Pillow is required. Install it with: python -m pip install Pillow") from exc

try:
    from shapely.geometry import Point, shape
    from shapely.prepared import prep
except ImportError:
    Point = None
    shape = None
    prep = None

ROOT = Path(__file__).resolve().parents[1]
RESOURCE_ROOT = ROOT / "src/main/resources/assets/regional_elections"
GEO_DIR = RESOURCE_ROOT / "geography"
MAP_DIR = RESOURCE_ROOT / "textures/maps"
CACHE_DIR = ROOT / "build/geography-cache"

COUNTRIES = [
    ("UKR", "Украина"), ("BLR", "Беларусь"), ("RUS", "Россия"),
    ("TUR", "Турция"), ("FRA", "Франция"), ("USA", "США"),
    ("DEU", "Германия"), ("ITA", "Италия"), ("ESP", "Испания"),
    ("POL", "Польша"), ("CZE", "Чехия"), ("SVK", "Словакия"),
    ("ROU", "Румыния"), ("HUN", "Венгрия"), ("BGR", "Болгария"),
    ("GRC", "Греция"), ("SRB", "Сербия"),
    ("ALB", "Албания"), ("SVN", "Словения"), ("HRV", "Хорватия"),
    ("EST", "Эстония"), ("LTU", "Литва"), ("MDA", "Молдова"),
    ("ISR", "Израиль"), ("CYP", "Кипр"), ("GEO", "Грузия"),
    ("ARM", "Армения"), ("KAZ", "Казахстан"), ("AUS", "Австралия"),
    ("LVA", "Латвия"), ("BIH", "Босния и Герцеговина"), ("GBR", "Великобритания"),
    ("DNK", "Дания"), ("AZE", "Азербайджан"), ("MNE", "Черногория"),
    ("CAN", "Канада"), ("PNG", "Папуа — Новая Гвинея"),
]
# GeoNames uses ISO-3166 alpha-2 country codes in cities1000.txt/admin2Codes.txt.
# Compact countries have fewer GeoNames settlements above 15k. We allow the
# next population tier (7.5k+) there to avoid empty-looking regions; these points
# are marked explicitly as SMALL_COUNTRY_TOWN in the JSON and do not change the
# normal 15k threshold for larger states.
SMALL_COUNTRY_CODES = {"ALB", "SVN", "EST", "LTU", "MDA", "ISR", "CYP", "GEO", "ARM",
                       "LVA", "BIH", "DNK", "AZE", "MNE"}

COUNTRY_ISO2 = {
    "UKR": "UA", "BLR": "BY", "RUS": "RU", "TUR": "TR", "FRA": "FR",
    "USA": "US", "DEU": "DE", "ITA": "IT", "ESP": "ES", "POL": "PL",
    "CZE": "CZ", "SVK": "SK", "ROU": "RO", "HUN": "HU", "BGR": "BG",
    "GRC": "GR", "SRB": "RS", "ALB": "AL", "SVN": "SI",
    "HRV": "HR", "EST": "EE", "LTU": "LT", "MDA": "MD",
    "ISR": "IL", "CYP": "CY", "GEO": "GE", "ARM": "AM",
    "KAZ": "KZ", "AUS": "AU", "LVA": "LV", "BIH": "BA",
    "GBR": "GB", "DNK": "DK", "AZE": "AZ", "MNE": "ME",
    "CAN": "CA", "PNG": "PG",
}

# A few familiar Cyrillic labels for the Ukrainian map; all other labels retain
# the source dataset's official/local spelling or GeoNames' ASCII spelling.
CITY_LABELS = {
    "kyiv": "Киев", "kyiv city": "Киев", "kharkiv": "Харьков", "odesa": "Одесса",
    "dnipro": "Днепр", "lviv": "Львов", "zaporizhzhia": "Запорожье",
    "zhytomyr": "Житомир", "ovruch": "Овруч", "zviahel": "Звягель",
    "novohrad-volynskyi": "Звягель", "korosten": "Коростень", "berdychiv": "Бердичев",
    "malyn": "Малин", "chervonohrad": "Шептицкий", "sumy": "Сумы", "poltava": "Полтава",
    "vinnytsia": "Винница", "chernihiv": "Чернигов", "cherkasy": "Черкассы",
    "mykolaiv": "Николаев", "kherson": "Херсон", "ternopil": "Тернополь",
    "rivne": "Ровно", "lutsk": "Луцк", "uzhhorod": "Ужгород", "ivano-frankivsk": "Ивано-Франковск",
    "kropyvnytskyi": "Кропивницкий", "kamianets-podilskyi": "Каменец-Подольский",
    "kryvyi rih": "Кривой Рог", "mariupol": "Мариуполь", "melitopol": "Мелитополь",
}


def fetch_json(url: str) -> dict[str, Any]:
    req = urllib.request.Request(url, headers={"User-Agent": "RegionalElectionsAddon/0.4.0 (Minecraft mod data build)"})
    with urllib.request.urlopen(req, timeout=90) as response:
        return json.loads(response.read().decode("utf-8"))


def download(url: str, destination: Path) -> Path:
    if destination.exists() and destination.stat().st_size > 0:
        return destination
    destination.parent.mkdir(parents=True, exist_ok=True)
    req = urllib.request.Request(url, headers={"User-Agent": "RegionalElectionsAddon/0.4.0"})
    temp = destination.with_suffix(destination.suffix + ".part")
    with urllib.request.urlopen(req, timeout=180) as response, temp.open("wb") as out:
        while chunk := response.read(1024 * 1024):
            out.write(chunk)
    temp.replace(destination)
    return destination


def iter_rings(geometry: dict[str, Any]):
    kind = geometry.get("type")
    coords = geometry.get("coordinates", [])
    if kind == "Polygon":
        yield coords
    elif kind == "MultiPolygon":
        yield from coords
    elif kind == "GeometryCollection":
        for geom in geometry.get("geometries", []):
            yield from iter_rings(geom)


def minimal_longitude_start(features: list[dict[str, Any]]) -> float:
    """Find the start of the shortest longitude interval covering all polygons.

    This keeps Russia and other dateline-spanning territories from being stretched
    across the entire map canvas when coordinates jump between +180 and -180.
    """
    longitudes: list[float] = []
    for feature in features:
        for polygon in iter_rings(feature.get("geometry") or {}):
            for ring in polygon:
                longitudes.extend((float(point[0]) % 360.0) for point in ring)
    if not longitudes:
        raise RuntimeError("The boundary file has no polygon coordinates")
    values = sorted(longitudes)
    if len(values) == 1:
        return values[0]
    largest_gap = -1.0
    start = values[0]
    for index, value in enumerate(values):
        following = values[(index + 1) % len(values)] + (360.0 if index == len(values) - 1 else 0.0)
        gap = following - value
        if gap > largest_gap:
            largest_gap = gap
            start = values[(index + 1) % len(values)]
    return start


def unwrap_longitude(longitude: float, start: float) -> float:
    value = float(longitude) % 360.0
    if value < start:
        value += 360.0
    return value


def unwrap_geometry(geometry: dict[str, Any], start: float) -> dict[str, Any]:
    """Copy a GeoJSON geometry with longitudes shifted into one continuous range."""
    kind = geometry.get("type")
    coordinates = geometry.get("coordinates")

    def convert(value: Any) -> Any:
        if isinstance(value, list) and value and isinstance(value[0], (int, float)):
            return [unwrap_longitude(value[0], start), *value[1:]]
        if isinstance(value, list):
            return [convert(item) for item in value]
        return value

    if kind == "GeometryCollection":
        return {**geometry, "geometries": [unwrap_geometry(item, start) for item in geometry.get("geometries", [])]}
    if coordinates is None:
        return dict(geometry)
    return {**geometry, "coordinates": convert(coordinates)}


def collect_bounds(features: list[dict[str, Any]]) -> tuple[float, float, float, float]:
    xs, ys = [], []
    for feature in features:
        for polygon in iter_rings(feature.get("geometry") or {}):
            if not polygon:
                continue
            for lon, lat, *_ in polygon[0]:
                xs.append(float(lon)); ys.append(float(lat))
    if not xs or not ys:
        raise RuntimeError("The boundary file has no polygon coordinates")
    return min(xs), min(ys), max(xs), max(ys)


def point_in_ring(lon: float, lat: float, ring: list[list[float]]) -> bool:
    inside = False
    if len(ring) < 3:
        return False
    x0, y0 = ring[-1][0], ring[-1][1]
    for point in ring:
        x1, y1 = point[0], point[1]
        if ((y1 > lat) != (y0 > lat)) and lon < (x0 - x1) * (lat - y1) / ((y0 - y1) or 1e-12) + x1:
            inside = not inside
        x0, y0 = x1, y1
    return inside


def feature_contains(feature: dict[str, Any], lon: float, lat: float) -> bool:
    for polygon in iter_rings(feature.get("geometry") or {}):
        if not polygon or not point_in_ring(lon, lat, polygon[0]):
            continue
        if not any(point_in_ring(lon, lat, hole) for hole in polygon[1:]):
            return True
    return False


def city_region_index(features: list[dict[str, Any]], prepared: list[Any] | None, lon: float, lat: float) -> int:
    if prepared is not None and Point is not None:
        point = Point(lon, lat)
        for index, polygon in enumerate(prepared):
            if polygon.covers(point):
                return index
    else:
        for index, feature in enumerate(features):
            if feature_contains(feature, lon, lat):
                return index
    return -1


def get_admin2_names() -> dict[str, str]:
    path = download("https://download.geonames.org/export/dump/admin2Codes.txt", CACHE_DIR / "admin2Codes.txt")
    names: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        cols = line.split("\t")
        if len(cols) >= 2:
            names[cols[0]] = cols[1]
    return names


def get_city_rows() -> list[tuple[str, str, float, float, int, int, str, str, str]]:
    zip_path = download("https://download.geonames.org/export/dump/cities1000.zip", CACHE_DIR / "cities1000.zip")
    rows = []
    with zipfile.ZipFile(zip_path) as archive:
        name = next((n for n in archive.namelist() if n.endswith(".txt")), None)
        if not name:
            raise RuntimeError("GeoNames cities1000.zip does not contain a TXT file")
        with archive.open(name) as stream:
            for raw in io.TextIOWrapper(stream, encoding="utf-8"):
                cols = raw.rstrip("\n").split("\t")
                if len(cols) < 15 or cols[6] != "P":
                    continue
                try:
                    geoname_id = int(cols[0]); lat = float(cols[4]); lon = float(cols[5]); population = int(cols[14] or 0)
                except ValueError:
                    continue
                rows.append((cols[8], cols[1], lat, lon, population, geoname_id, cols[10], cols[11], cols[7]))
    return rows


def project(lon: float, lat: float, bounds: tuple[float, float, float, float], size: tuple[int, int], padding: int) -> tuple[int, int]:
    min_lon, min_lat, max_lon, max_lat = bounds
    width, height = size
    span_lon = max(max_lon - min_lon, 1e-6)
    span_lat = max(max_lat - min_lat, 1e-6)
    scale = min((width - 2 * padding) / span_lon, (height - 2 * padding) / span_lat)
    drawn_w = span_lon * scale
    drawn_h = span_lat * scale
    offset_x = (width - drawn_w) / 2
    offset_y = (height - drawn_h) / 2
    return round(offset_x + (lon - min_lon) * scale), round(offset_y + (max_lat - lat) * scale)



def select_map_cities(cities: list[dict[str, Any]], country_iso: str) -> list[dict[str, Any]]:
    """Select a readable set of voting centres for the map.

    US: state capital plus one large secondary city per state to avoid thousands
    of overlapping county and town labels.
    Compact countries: regional seat plus up to three nearby voting towns.
    Other countries: regional seat, district seats and up to two supporting towns
    per second-order district.
    """
    selected: list[dict[str, Any]] = []
    selected_ids: set[int] = set()

    def add(city: dict[str, Any], role: str) -> None:
        city_id = int(city["id"])
        if city_id in selected_ids:
            return
        item = dict(city)
        item["mapRole"] = role
        selected.append(item)
        selected_ids.add(city_id)

    by_region: dict[int, list[dict[str, Any]]] = {}
    for city in cities:
        by_region.setdefault(int(city["regionId"]), []).append(city)

    if country_iso == "USA":
        for region_id, region_cities in by_region.items():
            ranked = sorted(region_cities, key=lambda c: int(c["population"]), reverse=True)
            seats = [c for c in region_cities if c["featureCode"] in {"PPLC", "PPLA"}]
            seat = max(seats, key=lambda c: int(c["population"])) if seats else (ranked[0] if ranked else None)
            if seat is not None:
                add(seat, "REGIONAL_CENTER" if seats else "REGIONAL_CENTER_FALLBACK")
            # One secondary city is enough for a state-level election map.
            secondary = next((c for c in ranked if int(c["id"]) not in selected_ids), None)
            if secondary is not None:
                add(secondary, "TOWN")
        selected.sort(key=lambda c: (int(c["regionId"]), 0 if c["mapRole"].startswith("REGIONAL_CENTER") else 1,
                                     -int(c["population"])))
        return selected

    if country_iso in SMALL_COUNTRY_CODES:
        for region_id, region_cities in by_region.items():
            ranked = sorted(region_cities, key=lambda c: int(c["population"]), reverse=True)
            seats = [c for c in region_cities if c["featureCode"] in {"PPLC", "PPLA"}]
            seat = max(seats, key=lambda c: int(c["population"])) if seats else (ranked[0] if ranked else None)
            chosen: list[dict[str, Any]] = []
            if seat is not None:
                add(seat, "REGIONAL_CENTER" if seats else "REGIONAL_CENTER_FALLBACK")
                chosen.append(seat)
            extras = 0
            for city in ranked:
                if int(city["id"]) in selected_ids:
                    continue
                far_enough = all(
                    math.hypot((float(city["lon"]) - float(other["lon"])) *
                               math.cos(math.radians(float(city["lat"]))),
                               float(city["lat"]) - float(other["lat"])) >= 0.045
                    for other in chosen
                )
                if not far_enough:
                    continue
                role = "TOWN" if int(city["population"]) >= 15_000 else "SMALL_COUNTRY_TOWN"
                add(city, role)
                chosen.append(city)
                extras += 1
                if extras >= 3:
                    break
        selected.sort(key=lambda c: (int(c["regionId"]), 0 if c["mapRole"].startswith("REGIONAL_CENTER") else 1,
                                     -int(c["population"])))
        return selected

    # One main regional city, ideally the GeoNames first-level administrative seat.
    for region_id, region_cities in by_region.items():
        regional_seats = [c for c in region_cities if c["featureCode"] in {"PPLC", "PPLA"}]
        regional_seats.sort(key=lambda c: int(c["population"]), reverse=True)
        fallback = sorted(region_cities, key=lambda c: int(c["population"]), reverse=True)
        if regional_seats:
            add(regional_seats[0], "REGIONAL_CENTER")
        elif fallback:
            add(fallback[0], "REGIONAL_CENTER_FALLBACK")

    for region_id, region_cities in by_region.items():
        by_district: dict[str, list[dict[str, Any]]] = {}
        for city in region_cities:
            code = str(city.get("admin2Code") or "").strip()
            key = code if code else "__UNASSIGNED__"
            by_district.setdefault(key, []).append(city)

        for district_cities in by_district.values():
            ranked = sorted(district_cities, key=lambda c: int(c["population"]), reverse=True)
            seats = [c for c in district_cities if c["featureCode"] in {"PPLA2", "PPLA3", "PPLA4"}]
            seats.sort(key=lambda c: int(c["population"]), reverse=True)
            district_seat = seats[0] if seats else None
            if district_seat is not None:
                add(district_seat, "DISTRICT_CENTER")
            else:
                fallback_seat = next((c for c in ranked if int(c["id"]) not in selected_ids), None)
                if fallback_seat is not None:
                    add(fallback_seat, "DISTRICT_CENTER_FALLBACK")

            chosen = [c for c in district_cities if int(c["id"]) in selected_ids]
            extras = 0
            for city in ranked:
                if int(city["id"]) in selected_ids:
                    continue
                far_enough = all(
                    math.hypot((float(city["lon"]) - float(other["lon"])) *
                               math.cos(math.radians(float(city["lat"]))),
                               float(city["lat"]) - float(other["lat"])) >= 0.075
                    for other in chosen
                )
                if not far_enough:
                    continue
                add(city, "TOWN")
                chosen.append(city)
                extras += 1
                if extras >= 2:
                    break

    selected.sort(key=lambda c: (int(c["regionId"]),
                                 0 if c["mapRole"].startswith("REGIONAL_CENTER") else
                                 1 if c["mapRole"].startswith("DISTRICT_CENTER") else 2,
                                 -int(c["population"])))
    return selected

def add_empty_region_centres(cities: list[dict[str, Any]], features: list[dict[str, Any]],
                              bounds: tuple[float, float, float, float], size: tuple[int, int],
                              country_iso: str) -> list[dict[str, Any]]:
    """Add clearly-labelled map-centre proxies only when a region has no selected settlement.

    These are not invented towns or population counts: they are geometric anchor
    points labelled as approximate regional centres so every region remains clickable.
    """
    present = {int(city["regionId"]) for city in cities}
    result = list(cities)
    for index, feature in enumerate(features, start=1):
        if index in present:
            continue
        geometry = feature.get("geometry") or {}
        candidate = None
        if shape is not None:
            try:
                point = shape(geometry).representative_point()
                candidate = (float(point.x), float(point.y))
            except Exception:
                candidate = None
        if candidate is None:
            rings = [ring for polygon in iter_rings(geometry) for ring in polygon[:1] if ring]
            if not rings:
                continue
            largest = max(rings, key=len)
            candidate = (sum(float(point[0]) for point in largest) / len(largest),
                         sum(float(point[1]) for point in largest) / len(largest))
        lon, lat = candidate
        px, py = project(lon, lat, bounds, size, 24)
        props = feature.get("properties") or {}
        region_name = str(props.get("shapeName") or props.get("name") or props.get("region") or f"Region {index}")
        result.append({
            "id": -(index * 1000000 + len(country_iso)),
            "name": f"{region_name} — центр региона",
            "nameSource": region_name,
            "x": px, "y": py, "regionId": index,
            "admin2Code": "", "district": "", "population": 0,
            "featureCode": "PPLA", "districtCenter": False, "capital": False,
            "majorCity": False, "lat": lat, "lon": lon,
            "mapRole": "REGIONAL_CENTER_APPROX",
        })
    return result


def local_name(country: str, name: str) -> str:
    if country != "UKR":
        return name
    return CITY_LABELS.get(name.casefold(), name)


def load_boundaries(iso: str) -> tuple[dict[str, Any], dict[str, Any]]:
    """Return (metadata, FeatureCollection) from geoBoundaries gbOpen.

    Italy's 20 regions and Greece's 13 peripheries are represented at ADM2 in
    geoBoundaries. For the other countries, the requested regional layer is ADM1.
    """
    # Italy ADM1 contains only five broad macro-areas; ADM2 contains its 20 regions.
    # Natural Earth's Admin-1 layer is province-level for Italy (110 features),
    # so it must not be used for this regional map.
    admin_level = "ADM2" if iso in {"ITA", "GRC"} else "ADM1"
    meta = fetch_json(f"https://www.geoboundaries.org/api/current/gbOpen/{iso}/{admin_level}/")
    geo_url = meta.get("simplifiedGeometryGeoJSON") or meta.get("gjDownloadURL")
    if not geo_url:
        raise RuntimeError(f"No GeoJSON download URL for {iso}")
    raw_path = download(geo_url, CACHE_DIR / f"{iso.lower()}_{admin_level.lower()}.geojson")
    return meta, json.loads(raw_path.read_text(encoding="utf-8"))


def main() -> None:
    GEO_DIR.mkdir(parents=True, exist_ok=True)
    MAP_DIR.mkdir(parents=True, exist_ok=True)
    all_city_rows = get_city_rows()
    admin2_names = get_admin2_names()
    attribution = [
        "Regional Elections Addon 0.4.0 — geographic data attribution",
        "",
        "Administrative boundaries: geoBoundaries gbOpen (ADM1 for most countries; Italy uses ADM2 for its 20 regions; Greece uses ADM2 for its 13 peripheries).",
        "Per-country source name, source year, licence and source URL are embedded in each geography JSON file.",
        "geoBoundaries API: https://www.geoboundaries.org/api",
        "",
        "City locations and population estimates are derived from GeoNames cities1000.zip (normally >= 15,000; selected compact countries include places from 7,500).",
        "GeoNames data is licensed under CC-BY 4.0: https://www.geonames.org/",
        "",
    ]

    for iso, country_name in COUNTRIES:
        print(f"[{iso}] downloading administrative boundaries…", flush=True)
        meta, geo = load_boundaries(iso)
        features = [f for f in geo.get("features", []) if f.get("geometry")]
        features.sort(key=lambda f: str((f.get("properties") or {}).get("shapeName") or (f.get("properties") or {}).get("name") or "").casefold())
        if not features:
            raise RuntimeError(f"No {'ADM2' if iso in {'ITA', 'GRC'} else 'ADM1'} polygon features in {iso}")
        if iso == "ITA" and len(features) != 20:
            raise RuntimeError(f"Expected Italy's 20 regions from geoBoundaries ADM2, found {len(features)}")
        if iso == "GRC" and len(features) < 13:
            raise RuntimeError(f"Expected Greece's peripheral regions, found only {len(features)} polygons")
        if len(features) > 255:
            raise RuntimeError(f"{iso} has {len(features)} units; the current 8-bit ID mask supports up to 255")

        # Normalize longitudes into the narrowest continuous interval. This is
        # essential for Russia and Alaska/Aleutian-adjacent US geometry.
        longitude_start = minimal_longitude_start(features)
        features = [
            {**feature, "geometry": unwrap_geometry(feature["geometry"], longitude_start)}
            for feature in features
        ]
        bounds = collect_bounds(features)
        span_lon = max(bounds[2] - bounds[0], 0.01)
        span_lat = max(bounds[3] - bounds[1], 0.01)
        width = 1400
        height = max(480, min(1000, round(width * span_lat / span_lon)))
        size = (width, height)
        ids = Image.new("L", size, 0)
        outline = Image.new("RGBA", size, (0, 0, 0, 0))
        id_draw = ImageDraw.Draw(ids)
        line_draw = ImageDraw.Draw(outline)
        region_output = []
        polygons_for_lookup = []

        for idx, feature in enumerate(features, start=1):
            props = feature.get("properties") or {}
            name = str(props.get("shapeName") or props.get("name") or props.get("region") or props.get("shapeISO") or f"Region {idx}")
            # Terrain is baked into the map texture itself, not swapped only
            # when a user selects a region. Themes are intentionally broad and
            # deterministic; map overlay colors remain translucent above them.
            ring_points = [point for polygon in iter_rings(feature["geometry"])
                           for ring in polygon[:1] for point in ring]
            avg_lon = sum(float(point[0]) for point in ring_points) / max(1, len(ring_points))
            avg_lat = sum(float(point[1]) for point in ring_points) / max(1, len(ring_points))
            theme = "grass"
            if iso in {"RUS", "CAN"} and avg_lat >= 65:
                theme = "snow"
            elif iso in {"RUS", "CAN"} and avg_lat >= 50:
                theme = "taiga"
            elif iso in {"LVA", "EST", "DNK"} and avg_lat >= 56:
                theme = "snow"
            elif iso in {"KAZ", "AZE"} and avg_lat >= 38:
                theme = "steppe"
            elif iso in {"ISR"} or (iso == "AUS" and -34 <= avg_lat <= -20) or (iso == "KAZ" and avg_lat < 43):
                theme = "desert"
            elif iso in {"GEO", "ARM", "ALB", "SVN"}:
                theme = "mountain"
            elif iso in {"PNG"} or (iso == "AUS" and avg_lat >= -20):
                theme = "tropical"
            region_output.append({"id": idx, "name": name,
                                  "sourceId": str(props.get("shapeID") or props.get("shapeISO") or ""),
                                  "theme": theme})
            if shape is not None:
                try:
                    polygons_for_lookup.append(prep(shape(feature["geometry"])))
                except Exception:
                    polygons_for_lookup.append(None)
            else:
                polygons_for_lookup = None

            for polygon in iter_rings(feature["geometry"]):
                if not polygon:
                    continue
                outer = [project(float(p[0]), float(p[1]), bounds, size, 24) for p in polygon[0]]
                if len(outer) >= 3:
                    id_draw.polygon(outer, fill=idx)
                    line_draw.line(outer + [outer[0]], fill=(226, 235, 242, 150), width=1)
                for hole in polygon[1:]:
                    hole_points = [project(float(p[0]), float(p[1]), bounds, size, 24) for p in hole]
                    if len(hole_points) >= 3:
                        id_draw.polygon(hole_points, fill=0)
                        line_draw.line(hole_points + [hole_points[0]], fill=(226, 235, 242, 82), width=1)

        prepared = polygons_for_lookup if polygons_for_lookup and all(polygons_for_lookup) else None
        city_candidates = []
        country_iso2 = COUNTRY_ISO2[iso]
        for cc, name, lat, lon, population, geoname_id, admin1_code, admin2_code, feature_code in all_city_rows:
            lon = unwrap_longitude(lon, longitude_start)
            minimum_population = 7_500 if iso in SMALL_COUNTRY_CODES else 15_000
            if cc != country_iso2 or population < minimum_population:
                continue
            if lon < bounds[0] - 0.25 or lon > bounds[2] + 0.25 or lat < bounds[1] - 0.25 or lat > bounds[3] + 0.25:
                continue
            region_index = city_region_index(features, prepared, lon, lat)
            if region_index < 0:
                continue
            px, py = project(lon, lat, bounds, size, 24)
            city_candidates.append({
                "id": geoname_id,
                "name": local_name(iso, name),
                "nameSource": name,
                "x": px,
                "y": py,
                "regionId": region_index + 1,
                "admin2Code": admin2_code,
                "district": admin2_names.get(f"{cc}.{admin1_code}.{admin2_code}", "") if admin2_code else "",
                "population": population,
                "featureCode": feature_code,
                "districtCenter": feature_code in {"PPLA2", "PPLA3", "PPLA4"},
                "capital": feature_code in {"PPLC", "PPLA"},
                "majorCity": population >= 180_000,
                "lat": lat,
                "lon": lon,
            })
        city_candidates = select_map_cities(city_candidates, iso)
        city_candidates = add_empty_region_centres(city_candidates, features, bounds, size, iso)

        ids.save(MAP_DIR / f"{iso.lower()}_ids.png", optimize=True)
        outline.save(MAP_DIR / f"{iso.lower()}_outline.png", optimize=True)
        payload = {
            "iso": iso,
            "country": country_name,
            "width": width,
            "height": height,
            "bounds": [round(v, 6) for v in bounds],
            "boundary": {
                "source": meta.get("boundarySource", "geoBoundaries"),
                "year": meta.get("boundaryYearRepresented", meta.get("boundaryYear", "unknown")),
                "license": meta.get("boundaryLicense", "see geoBoundaries metadata"),
                "sourceUrl": meta.get("boundarySourceURL", "https://www.geoboundaries.org/api"),
                "boundaryId": meta.get("boundaryID", ""),
                "sourceLicenseUrl": meta.get("licenseSource", "https://www.geoboundaries.org/"),
            },
            "regions": region_output,
            "cities": city_candidates,
        }
        (GEO_DIR / f"{iso.lower()}.json").write_text(json.dumps(payload, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        attribution.extend([
            f"{iso} ({country_name}): {payload['boundary']['source']}; boundary year {payload['boundary']['year']}; licence {payload['boundary']['license']}; {payload['boundary']['sourceUrl']}",
        ])
        print(f"[{iso}] {len(region_output)} regions, {len(city_candidates)} selected city markers → generated", flush=True)
        time.sleep(0.25)

    (ROOT / "GEODATA_ATTRIBUTION.txt").write_text("\n".join(attribution), encoding="utf-8")
    print("Geography assets generated successfully.")


if __name__ == "__main__":
    main()
