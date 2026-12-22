@echo off
cd /d "%~dp0.."
powershell -NoProfile -ExecutionPolicy Bypass -File "scripts\Launch-Orsec.ps1" -Module liaison-telecommunications %*
if errorlevel 1 pause
