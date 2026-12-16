@echo off
setlocal
cd /d "%~dp0"
call mvn -q package
if errorlevel 1 exit /b 1
call mvn -q -pl core dependency:copy-dependencies "-DoutputDirectory=%CD%\lib\windows"
if errorlevel 1 exit /b 1
if not exist "build\classes" mkdir "build\classes"
for %%M in (core pc01 pc02 pc03 pc04 pc05 pc06 pc07) do (
 xcopy "%%M\target\classes" "build\classes" /E /I /Y >nul
 if errorlevel 1 exit /b 1
)
echo Built desktop and prepared the existing Windows launchers.
endlocal
