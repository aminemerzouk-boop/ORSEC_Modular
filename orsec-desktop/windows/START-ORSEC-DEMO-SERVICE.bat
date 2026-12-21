@echo off
setlocal
cd /d "%~dp0.."
echo ORSEC — isolated DEMO exercise service
echo Normal ORSEC data is not used by this service.
echo New module accounts use the exact module slug and password 123456789123.
echo Training-only credentials. Keep this window open while the exercise is running.
echo.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0..\scripts\Launch-Orsec-Service.ps1" -Demo -SeedSimulationAccounts
if errorlevel 1 pause
