@echo off
cd /d "%~dp0"
call gradlew.bat build
echo.
echo Fertige Mod liegt in build\libs
pause
