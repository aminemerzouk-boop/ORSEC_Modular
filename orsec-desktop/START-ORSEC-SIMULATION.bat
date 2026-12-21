@echo off
setlocal
cd /d "%~dp0"
echo Starting the isolated ORSEC DEMO service and opening the instructor module.
echo This uses a separate profile from normal ORSEC data.
echo Close the service window when you are finished.
echo.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Launch-Orsec-Simulation.ps1"
if errorlevel 1 pause
