@echo off
setlocal
cd /d "%~dp0"
echo ORSEC isolated simulation — separate from normal ORSEC data.
echo Missing module accounts are created in the simulation profile; existing accounts are never overwritten.
echo Use the first word of each module as the username; see SIMULATION-LOGINS.txt.
echo Password for seeded accounts: 123456789123
echo Training-only credentials. Never use them with the normal ORSEC service.
echo Close the service window when the exercise is finished.
echo.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Launch-Orsec-Simulation.ps1"
if errorlevel 1 pause
