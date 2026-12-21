@echo off
setlocal
cd /d "%~dp0.."
echo Starting the normal ORSEC service and Secrétariat général interface.
echo No preset username or password is created. On a new profile, create the first administrator locally during bootstrap.
start "ORSEC Service" powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0..\scripts\Launch-Orsec-Service.ps1"
timeout /t 3 /nobreak >nul
call "%~dp0RUN-SECRETARIAT-GENERAL.bat"
exit /b %errorlevel%
