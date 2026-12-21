@echo off
setlocal
cd /d "%~dp0"
echo ORSEC — isolated DEMO exercise service
echo Normal ORSEC data is not used by this service.
echo Keep this window open while the exercise is running.
echo.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Launch-Orsec-Service.ps1" -Demo
if errorlevel 1 pause
