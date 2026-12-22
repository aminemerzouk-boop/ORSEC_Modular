@echo off
setlocal
cd /d "%~dp0.."
echo This reset removes only the isolated Tichy presentation profile.
echo The normal ORSEC profile and unrelated local data are not touched.
echo Close every ORSEC service and module window before continuing.
choice /C YN /M "Delete the isolated presentation accounts, cache, and TLS pin"
if errorlevel 2 exit /b 0
powershell -NoProfile -ExecutionPolicy Bypass -Command "try { $path = Join-Path $env:USERPROFILE '.orsec-tichy-presentation-v7'; if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Recurse -Force }; exit 0 } catch { Write-Error $_; exit 1 }"
if errorlevel 1 (echo Reset failed. Close ORSEC windows and try again. & pause & exit /b 1)
echo Presentation profile reset. Start windows\START-TEACHER-DEMO.bat to reload the fictional dataset.
endlocal
