#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
required_maps=(ukr blr rus tur fra usa deu ita esp pol cze svk rou hun bgr grc srb alb svn hrv est ltu mda isr cyp geo arm kaz aus lva bih gbr dnk aze mne can png)
missing_maps=0
for iso in "${required_maps[@]}"; do
  if [[ ! -f "src/main/resources/assets/regional_elections/geography/${iso}.json" ||
        ! -f "src/main/resources/assets/regional_elections/textures/maps/${iso}_ids.png" ||
        ! -f "src/main/resources/assets/regional_elections/textures/maps/${iso}_outline.png" ]]; then
    missing_maps=1
  fi
done
if [[ "$missing_maps" -eq 1 ]]; then
  python3 -m pip install -r requirements.txt
  python3 tools/download_geography.py
else
  printf 'Using the geographic assets bundled with this source archive.\n'
fi
chmod +x ./gradlew
./gradlew build --no-daemon
printf '\nBuild complete: build/libs/regional_elections-0.3.9.jar\n'
