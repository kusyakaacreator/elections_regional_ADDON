#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [[ ! -f src/main/resources/assets/regional_elections/geography/aus.json ]]; then
  python3 -m pip install -r requirements.txt
  python3 tools/download_geography.py
else
  printf 'Using the geographic assets bundled with this source archive.\n'
fi
chmod +x ./gradlew
./gradlew build --no-daemon
printf '\nBuild complete: build/libs/regional_elections-0.3.7.jar\n'
