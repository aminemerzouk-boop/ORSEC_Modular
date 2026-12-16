
@echo off
setlocal EnableExtensions EnableDelayedExpansion

cd /d "%~dp0"

if not exist "build" mkdir "build"
if not exist "build\classes" mkdir "build\classes"

>"build\sources.txt" (
  for /r "core\src\main" %%F in (*.java) do (
    set "src=%%F"
    set "src=!src:\=/!"
    echo "!src!"
  )

  for %%P in (pc01 pc02 pc03 pc04 pc05 pc06 pc07) do (
    for /r "%%P\src\main\java" %%F in (*.java) do (
      set "src=%%F"
      set "src=!src:\=/!"
      echo "!src!"
    )
  )
)

echo Compiling ORSEC using bundled Windows JavaFX runtime...

javac -encoding UTF-8 --release 17 -cp "lib\windows\*;lib\shared\*" -d "build\classes" @"build\sources.txt"

if errorlevel 1 (
  echo BUILD FAILED. Check Java version and source files.
  exit /b 1
)

xcopy "core\src\main\resources" "build\classes" /E /I /Y >nul

if errorlevel 1 exit /b 1

echo BUILD OK. Launch RUN-PC07-LOCAL.bat first for Sprint 7.

endlocal
