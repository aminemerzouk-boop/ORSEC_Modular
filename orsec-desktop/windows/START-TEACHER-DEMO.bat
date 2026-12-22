@echo off
setlocal
cd /d "%~dp0.."

echo.
echo ORSEC — teacher presentation
 echo Uses the isolated presentation profile: %USERPROFILE%\.orsec-tichy-presentation-v7
 echo The normal ORSEC profile is not changed.
echo.
echo K = Keep the presentation data from the previous run.
echo R = Reset only the presentation profile and reload the mock dataset.
choice /C KR /M "Choose K or R"
if errorlevel 2 goto reset

goto launch

:reset
echo.
echo RESET removes the presentation accounts, saved changes and TLS pin.
echo Close all ORSEC service and module windows before continuing.
choice /C YN /M "Reset the isolated presentation profile"
if errorlevel 2 goto cancelled
powershell -NoProfile -ExecutionPolicy Bypass -Command "try { $path = Join-Path $env:USERPROFILE '.orsec-tichy-presentation-v7'; if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Recurse -Force }; exit 0 } catch { Write-Error $_; exit 1 }"
if errorlevel 1 (
  echo Reset failed. Close ORSEC windows and try again.
  pause
  exit /b 1
)
echo Presentation profile reset. The mock data will be loaded when the shared service starts.

goto launch

:cancelled
echo No changes made. Cancelled.
exit /b 0

:launch
echo.
echo Starting the shared ORSEC service and Information du public interface.
echo Information du public connects to the isolated presentation service.
start "ORSEC Service" powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0..\scripts\Launch-Orsec-Service.ps1" -Presentation
timeout /t 3 /nobreak >nul
call "%~dp0RUN-INFORMATION-PUBLIC.bat" -Presentation
exit /b %errorlevel%
