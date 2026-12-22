@echo off
cd /d "%~dp0.."
echo Fermez ORSEC. TCP 4178 et UDP 4179 sont requis.
powershell -NoProfile -ExecutionPolicy Bypass -File "scripts\Launch-Orsec.ps1" -Tests
pause
