@echo off
setlocal
cd /d "%~dp0"

echo.
echo ORSEC - Teacher presentation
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
echo RESET removes the presentation account, saved changes and TLS pin.
echo Close every ORSEC window before continuing. Your normal profile is not removed.
choice /C YN /M "Reset the isolated presentation profile"
if errorlevel 2 goto cancelled
powershell -NoProfile -ExecutionPolicy Bypass -Command "try { $path = Join-Path $env:USERPROFILE '.orsec-tichy-presentation-v7'; if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Recurse -Force }; exit 0 } catch { Write-Error $_; exit 1 }"
if errorlevel 1 (
  echo Reset failed. Close ORSEC and try again.
  pause
  exit /b 1
)

echo Presentation profile reset. The mock data will be loaded when PC07 starts.

goto launch

:cancelled
echo No changes made. Cancelled.
exit /b 0

:launch
echo.
echo Starting PC07 in presentation mode. On the first run, create your own presentation admin account.
echo No default username or password is configured.
call "RUN-PRESENTATION-PC07.bat"
exit /b %errorlevel%
