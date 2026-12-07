#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
python3 -m pip install -r requirements.txt
python3 tools/download_geography.py
chmod +x ./gradlew
./gradlew build --no-daemon
printf '\nBuild complete: build/libs/regional_elections-0.3.5.jar\n'
