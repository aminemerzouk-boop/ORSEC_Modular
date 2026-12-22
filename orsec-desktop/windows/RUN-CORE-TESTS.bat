@echo off
setlocal
cd /d "%~dp0.."
if not exist "build\classes\dz\orsec\core\DesktopApp.class" (
 call "%~dp0BUILD-OFFLINE-WINDOWS.bat"
 if errorlevel 1 exit /b 1
)
if not exist "build\test-classes" mkdir "build\test-classes"
javac -encoding UTF-8 --release 17 -cp "build\classes;lib\windows\*" -d "build\test-classes" tests\CoreSmokeTest.java
if errorlevel 1 exit /b 1
java -cp "build\test-classes;build\classes;lib\windows\*" CoreSmokeTest
if errorlevel 1 (pause & exit /b 1)
pause
