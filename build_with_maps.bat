@echo off
setlocal
cd /d "%~dp0"
set MISSING_MAPS=0
for %%I in (ukr blr rus tur fra usa deu ita esp pol cze svk rou hun bgr grc srb alb svn hrv est ltu mda isr cyp geo arm kaz aus lva bih gbr dnk aze mne can png) do (
  if not exist src\main\resources\assets\regional_elections\geography\%%I.json set MISSING_MAPS=1
  if not exist src\main\resources\assets\regional_elections\textures\maps\%%I_ids.png set MISSING_MAPS=1
  if not exist src\main\resources\assets\regional_elections\textures\maps\%%I_outline.png set MISSING_MAPS=1
)
if "%MISSING_MAPS%"=="1" (
  where py >nul 2>nul
  if errorlevel 1 (
    echo Python launcher was not found. Install Python 3.10 or newer.
    exit /b 1
  )
  py -3 -m pip install -r requirements.txt
  if errorlevel 1 exit /b 1
  py -3 tools\download_geography.py
  if errorlevel 1 exit /b 1
) else (
  echo Using the geographic assets bundled with this source archive.
)
call gradlew.bat build --no-daemon
if errorlevel 1 exit /b 1
echo.
echo Build complete: build\libs\regional_elections-0.4.2.jar
endlocal
