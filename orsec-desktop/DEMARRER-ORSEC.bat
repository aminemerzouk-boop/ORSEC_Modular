@echo off
setlocal
cd /d "%~dp0"
echo Starting the shared ORSEC service and the Secrétariat général interface.
start "ORSEC Service" powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Launch-Orsec-Service.ps1"
timeout /t 3 /nobreak >nul
call "%~dp0RUN-SECRETARIAT-GENERAL.bat"
exit /b %errorlevel%
