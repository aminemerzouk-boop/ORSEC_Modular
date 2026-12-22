@echo off
cd /d "%~dp0.."
powershell -NoProfile -ExecutionPolicy Bypass -File "scripts\Launch-Orsec.ps1" -Module expertise-bilan %*
if errorlevel 1 pause
