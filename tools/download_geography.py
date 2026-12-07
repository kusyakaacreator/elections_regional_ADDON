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
]
# GeoNames uses ISO-3166 alpha-2 country codes in cities1000.txt/admin2Codes.txt.
COUNTRY_ISO2 = {
    "UKR": "UA", "BLR": "BY", "RUS": "RU", "TUR": "TR", "FRA": "FR",
    "USA": "US", "DEU": "DE", "ITA": "IT", "ESP": "ES", "POL": "PL",
    "CZE": "CZ", "SVK": "SK", "ROU": "RO", "HUN": "HU", "BGR": "BG",
    "GRC": "GR", "SRB": "RS",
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
    req = urllib.request.Request(url, headers={"User-Agent": "RegionalElectionsAddon/0.3.1 (Minecraft mod data build)"})
    with urllib.request.urlopen(req, timeout=90) as response:
        return json.loads(response.read().decode("utf-8"))


def download(url: str, destination: Path) -> Path:
    if destination.exists() and destination.stat().st_size > 0:
        return destination
    destination.parent.mkdir(parents=True, exist_ok=True)
    req = urllib.request.Request(url, headers={"User-Agent": "RegionalElectionsAddon/0.3.1"})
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


def get_city_rows() -> list[tuple[str, str, float, float, int, int, str, str]]:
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


def local_name(country: str, name: str) -> str:
    if country != "UKR":
        return name
    return CITY_LABELS.get(name.casefold(), name)


def load_boundaries(iso: str) -> tuple[dict[str, Any], dict[str, Any]]:
    """Return (metadata, FeatureCollection). Italy uses Natural Earth ADM1 because
    geoBoundaries currently exposes only five macro-areas there, not all 20 regions.
    """
    if iso == "ITA":
        source_url = "https://raw.githubusercontent.com/datasets/geo-ne-admin1/main/data/admin1.geojson"
        raw_path = download(source_url, CACHE_DIR / "natural_earth_admin1.geojson")
        source = json.loads(raw_path.read_text(encoding="utf-8"))
        features = [f for f in source.get("features", [])
                    if str((f.get("properties") or {}).get("adm0_a3", "")).upper() == "ITA"
                    and f.get("geometry")]
        if not features:
            raise RuntimeError("Natural Earth dataset did not contain Italy ADM1 regions")
        return ({
            "boundarySource": "Natural Earth (Admin-1 States/Provinces)",
            "boundaryYearRepresented": "not specified in the source metadata",
            "boundaryLicense": "Public domain; Open Data Commons PDDL 1.0",
            "boundarySourceURL": source_url,
            "boundaryID": "Natural Earth admin1 / ITA",
        }, {"type": "FeatureCollection", "features": features})

    # Greece's 13 peripheries are represented at ADM2 in geoBoundaries;
    # ADM1 there refers to the broader decentralized administrations.
    admin_level = "ADM2" if iso == "GRC" else "ADM1"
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
        "Regional Elections Addon 0.3.1 — geographic data attribution",
        "",
        "Administrative boundaries: geoBoundaries gbOpen (ADM1; Greece uses ADM2 for peripheries), except Italy from Natural Earth ADM1.",
        "Per-country source name, source year, licence and source URL are embedded in each geography JSON file.",
        "geoBoundaries API: https://www.geoboundaries.org/api",
        "Natural Earth ADM1: https://github.com/datasets/geo-ne-admin1 (Public Domain / ODC-PDDL-1.0)",
        "",
        "City locations and population estimates are derived from GeoNames cities1000.zip (populated places with population >= 1,000).",
        "GeoNames data is licensed under CC-BY 4.0: https://www.geonames.org/",
        "",
    ]

    for iso, country_name in COUNTRIES:
        print(f"[{iso}] downloading administrative boundaries…", flush=True)
        meta, geo = load_boundaries(iso)
        features = [f for f in geo.get("features", []) if f.get("geometry")]
        features.sort(key=lambda f: str((f.get("properties") or {}).get("shapeName") or (f.get("properties") or {}).get("name") or "").casefold())
        if not features:
            raise RuntimeError(f"No ADM1 polygon features in {iso}")
        if iso == "ITA" and len(features) != 20:
            raise RuntimeError(f"Expected Italy's 20 regions from Natural Earth, found {len(features)}")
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
            region_output.append({"id": idx, "name": name, "sourceId": str(props.get("shapeID") or props.get("shapeISO") or "")})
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
                    line_draw.line(outer + [outer[0]], fill=(226, 235, 242, 235), width=2)
                for hole in polygon[1:]:
                    hole_points = [project(float(p[0]), float(p[1]), bounds, size, 24) for p in hole]
                    if len(hole_points) >= 3:
                        id_draw.polygon(hole_points, fill=0)
                        line_draw.line(hole_points + [hole_points[0]], fill=(226, 235, 242, 120), width=1)

        prepared = polygons_for_lookup if polygons_for_lookup and all(polygons_for_lookup) else None
        city_candidates = []
        country_iso2 = COUNTRY_ISO2[iso]
        for cc, name, lat, lon, population, geoname_id, admin1_code, admin2_code, feature_code in all_city_rows:
            lon = unwrap_longitude(lon, longitude_start)
            if cc != country_iso2 or population < 1000:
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
            })
        city_candidates.sort(key=lambda c: c["population"], reverse=True)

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
                "sourceLicenseUrl": "https://opendatacommons.org/licenses/pddl/1.0/" if iso == "ITA" else meta.get("licenseSource", "https://www.geoboundaries.org/"),
            },
            "regions": region_output,
            "cities": city_candidates,
        }
        (GEO_DIR / f"{iso.lower()}.json").write_text(json.dumps(payload, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        attribution.extend([
            f"{iso} ({country_name}): {payload['boundary']['source']}; boundary year {payload['boundary']['year']}; licence {payload['boundary']['license']}; {payload['boundary']['sourceUrl']}",
        ])
        print(f"[{iso}] {len(region_output)} regions, {len(city_candidates)} cities → generated", flush=True)
        time.sleep(0.25)

    (ROOT / "GEODATA_ATTRIBUTION.txt").write_text("\n".join(attribution), encoding="utf-8")
    print("Geography assets generated successfully.")


if __name__ == "__main__":
    main()
