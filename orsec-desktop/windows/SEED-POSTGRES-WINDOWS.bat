@echo off
cd /d "%~dp0.."
java -cp "build\classes;build\orsec-sprint7.jar;core\src\main\resources;lib\windows\*;lib\shared\*" dz.orsec.core.PostgresStore seed
if errorlevel 1 pause
