@echo off
setlocal
cd /d "%~dp0.."
echo Close ORSEC instances first. Port 4178 is required.
echo This test opens seven JavaFX clients and writes fictional rehearsal screenshots.
if not exist "build\test-classes" mkdir "build\test-classes"
javac -encoding UTF-8 --release 17 -cp "build\classes;lib\windows\*" -d "build\test-classes" tests\*.java
if errorlevel 1 (pause & exit /b 1)
java -cp "build\test-classes;build\classes;lib\windows\*" FirePresentationTest
if errorlevel 1 (pause & exit /b 1)
pause
