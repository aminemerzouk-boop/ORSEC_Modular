@echo off
cd /d "%~dp0.."
echo ORSEC - Build all JavaFX modules
call mvn install -DskipTests
pause
