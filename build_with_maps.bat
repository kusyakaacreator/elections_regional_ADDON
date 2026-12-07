@echo off
setlocal
cd /d "%~dp0"
if not exist src\main\resources\assets\regional_elections\geography\ukr.json (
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
echo Build complete: build\libs\regional_elections-0.3.6.jar
endlocal
