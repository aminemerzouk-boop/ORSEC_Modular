@echo off
setlocal
cd /d "%~dp0.."
call mvn -q package
if errorlevel 1 exit /b 1
call mvn -q -pl core dependency:copy-dependencies "-DoutputDirectory=%CD%\lib\windows"
if errorlevel 1 exit /b 1
if not exist "build\classes" mkdir "build\classes"
for %%M in (core module-secours-evacuation module-securite-publique module-sante-salubrite module-information-public module-solidarite-ravitaillement module-energie module-hebergement-provisoire module-travaux-publics module-eau-potable module-equipements-materiels module-liaison-telecommunications module-transport module-expertise-bilan module-secretariat-general) do (
 xcopy "%%M\target\classes" "build\classes" /E /I /Y >nul
 if errorlevel 1 exit /b 1
)
echo Built shared platform service and 14 standalone module interfaces.
endlocal
