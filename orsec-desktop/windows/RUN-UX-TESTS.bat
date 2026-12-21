@echo off
setlocal
cd /d "%~dp0.."
echo Close ORSEC instances first. These tests use TCP 4178 and open JavaFX windows.
if not exist "build\test-classes" mkdir "build\test-classes"
javac -encoding UTF-8 --release 17 -cp "build\classes;lib\windows\*" -d "build\test-classes" tests\*.java
if errorlevel 1 (pause & exit /b 1)
java -cp "build\test-classes;build\classes;lib\windows\*" UxRegression
if errorlevel 1 (pause & exit /b 1)
java -cp "build\test-classes;build\classes;lib\windows\*" MapIntegrationTest
if errorlevel 1 (pause & exit /b 1)
java -cp "build\test-classes;build\classes;lib\windows\*" CompactLayoutTest
if errorlevel 1 (pause & exit /b 1)
pause
