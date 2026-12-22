param([switch]$Demo, [switch]$Presentation, [switch]$SeedSimulationAccounts)
$ErrorActionPreference = 'Stop'
if ($Demo -and $Presentation) { Write-Error 'Choose either DEMO exercise mode or presentation-data mode, not both.'; exit 2 }
if ($SeedSimulationAccounts -and -not $Demo) { Write-Error 'Preset module accounts are available only in isolated DEMO exercise mode.'; exit 2 }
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
  $versionProcess.WaitForExit(); $versionProcess.Dispose()
  if ($versionText -match 'version "(?:1\.)?(\d+)') { if ([int]$Matches[1] -ge 17) { $runtimeExe = $candidate; break } }
 } catch { continue }
}
if (-not $runtimeExe) { Write-Host 'Java 17 minimum requis; JDK 21 recommandé.' -ForegroundColor Yellow; exit 1 }
if (-not (Test-Path -LiteralPath 'build\classes\dz\orsec\core\OrsecServerMain.class')) {
 $compiler = Join-Path (Split-Path -Parent $runtimeExe) 'javac.exe'
 if (-not (Test-Path -LiteralPath $compiler)) { throw 'JDK requis pour compiler le service ORSEC.' }
 $env:PATH = (Split-Path -Parent $runtimeExe) + ';' + $env:PATH
 & cmd.exe /c windows\BUILD-OFFLINE-WINDOWS.bat
 if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
$launchArguments = @()
if ($Demo) { $launchArguments += '-Dorsec.demo=true' }
elseif ($Presentation) { $launchArguments += '-Dorsec.dataset=true' }
if ($SeedSimulationAccounts) { $launchArguments += '-Dorsec.demo.seedModuleAccounts=true' }
$launchArguments += @('-cp','build\classes;core\src\main\resources;lib\windows\*;lib\shared\*','dz.orsec.core.OrsecServerMain')
& $runtimeExe @launchArguments
exit $LASTEXITCODE
