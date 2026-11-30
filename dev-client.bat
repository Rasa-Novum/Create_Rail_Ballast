@echo off
setlocal
cd /d "%~dp0"
set "target=%~1"
if not defined target set "target=1.21.1-neoforge"

if /i "%target%"=="1.21.1-neoforge" goto launch
if /i "%target%"=="1.20.1-forge" goto launch
if /i "%target%"=="1.20.1-fabric" goto launch
echo Usage: dev-client.bat [1.21.1-neoforge^|1.20.1-forge^|1.20.1-fabric]
exit /b 2

:launch
call gradlew.bat :%target%:runClient --console=plain
exit /b %ERRORLEVEL%
