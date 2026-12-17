param([ValidatePattern('^PC0[1-7]$')][string]$Post = 'PC07', [switch]$Demo, [switch]$Tests, [switch]$Presentation)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot
$candidates = @()
$candidates += Join-Path $projectRoot 'runtime\bin\java.exe'
if ($env:JAVA_HOME) { $candidates += Join-Path $env:JAVA_HOME 'bin\java.exe' }
foreach ($pattern in @('Eclipse Adoptium\jdk-*\bin\java.exe','Java\jdk-*\bin\java.exe','Microsoft\jdk-*\bin\java.exe')) {
 if ($env:ProgramFiles) { $candidates += Get-ChildItem -Path (Join-Path $env:ProgramFiles $pattern) -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | ForEach-Object { $_.FullName } }
}
$candidates += Get-Command java.exe -All -ErrorAction SilentlyContinue | ForEach-Object { $_.Source }
$runtimeExe = $null
foreach ($candidate in ($candidates | Select-Object -Unique)) {
 if (-not (Test-Path -LiteralPath $candidate)) { continue }
 try {
  $versionProcess = New-Object System.Diagnostics.Process
  $versionProcess.StartInfo.FileName = $candidate
  $versionProcess.StartInfo.Arguments = '-version'
  $versionProcess.StartInfo.UseShellExecute = $false
  $versionProcess.StartInfo.CreateNoWindow = $true
  $versionProcess.StartInfo.RedirectStandardError = $true
  $versionProcess.StartInfo.RedirectStandardOutput = $true
  [void]$versionProcess.Start()
  $versionText = $versionProcess.StandardError.ReadToEnd() + $versionProcess.StandardOutput.ReadToEnd()
  $versionProcess.WaitForExit()
  $versionProcess.Dispose()
  if ($versionText -match 'version "(?:1\.)?(\d+)') { if ([int]$Matches[1] -ge 17) { $runtimeExe = $candidate; break } }
 } catch { continue }
}
if (-not $runtimeExe) {
 Write-Host 'Java 17 minimum / JDK 21 recommande. Java 8 ne peut pas lancer ORSEC.' -ForegroundColor Yellow
 Write-Host 'Installer : winget install --id EclipseAdoptium.Temurin.21.JDK -e'
 Write-Host 'Puis fermer et rouvrir le terminal. Aucun changement des donnees n a ete fait.'
 exit 1
}
Write-Host "ORSEC Sprint 7 - $Post - Java : $runtimeExe"
$ErrorActionPreference = 'Continue'
$compiledClass = 'build\classes\dz\orsec\core\DesktopApp.class'
$compiledJar = 'build\orsec-sprint7.jar'
if ((-not (Test-Path -LiteralPath $compiledClass)) -and ((-not (Test-Path -LiteralPath $compiledJar)) -or $Tests)) {
 $compiler = Join-Path (Split-Path -Parent $runtimeExe) 'javac.exe'
 if (-not (Test-Path -LiteralPath $compiler)) { throw 'Sources a compiler : utiliser un JDK 21.' }
 $env:PATH = (Split-Path -Parent $runtimeExe) + ';' + $env:PATH
 & cmd.exe /c BUILD-OFFLINE-WINDOWS.bat
 if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
if ($Tests) {
 $compiler = Join-Path (Split-Path -Parent $runtimeExe) 'javac.exe'
 if (-not (Test-Path -LiteralPath $compiler)) { throw 'JDK requis pour compiler les tests.' }
 New-Item -ItemType Directory -Force -Path 'build\test-classes' | Out-Null
 $testSources = Get-ChildItem -LiteralPath 'tests' -Filter '*.java' | ForEach-Object { $_.FullName }
 & $compiler '-encoding' 'UTF-8' '--release' '17' '-cp' 'build\classes;lib\windows\*;lib\shared\*' '-d' 'build\test-classes' @testSources
 if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
 foreach ($suite in @('SimulationFixTest','SimulationFixUiTest','Sprint4IntegrationTest','Sprint4UiTest','Sprint4RulesTest','CoreSmokeTest','WorkspaceFlowTest','MapIntegrationTest','dz.orsec.core.TichySprint6Test','dz.orsec.core.TichySprint6UiTest','dz.orsec.core.Sprint7WorkshopTest','dz.orsec.core.RevisionWorkflowTest','MediaArchiveClientTest')) {
  & $runtimeExe '-cp' 'build\test-classes;build\classes;lib\windows\*;lib\shared\*' $suite
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
 }
 exit 0
}
$launchArguments = @()
if ($Demo) { $launchArguments += '-Dorsec.demo=true' }
if ($Presentation) { $launchArguments += '-Dorsec.dataset=true' }
$launchArguments += @('-cp','build\classes;build\orsec-sprint7.jar;core\src\main\resources;lib\windows\*;lib\shared\*',('dz.orsec.' + $Post.ToLower() + '.Launcher'))
& $runtimeExe @launchArguments
exit $LASTEXITCODE
