@echo off
setlocal
cd /d "%~dp0"
echo Pour recommencer sans perdre l historique : PC07 / Simulation / Demarrer un scenario.
echo Ce script efface DEFINITIVEMENT les profils, caches et archives d exercice de CET ordinateur.
echo Fermez TOUTES les instances. Executer sur chaque ordinateur utilise.
echo Le profil normal et les preferences d apparence sont conserves.
choice /M "Effacer toutes les donnees fictives locales et leurs archives"
if errorlevel 2 exit /b 0
powershell -NoProfile -Command "foreach ($name in @('.orsec-fire-demo-v35','.orsec-sprint4-exercises')) { $path = Join-Path $env:USERPROFILE $name; if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Recurse -Force } }"
if errorlevel 1 (echo Echec. Fermez les applications. & pause & exit /b 1)
echo Donnees d exercice effacees. Relancer PC07 en premier.
pause
