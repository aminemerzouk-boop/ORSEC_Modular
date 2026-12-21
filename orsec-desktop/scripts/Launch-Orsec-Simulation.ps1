$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot
$port = 4178

$probe = New-Object System.Net.Sockets.TcpClient
$occupied = $false
try { $probe.Connect('127.0.0.1', $port); $occupied = $true }
catch { }
finally { $probe.Dispose() }
if ($occupied) {
    Write-Host "Port $port is already in use. Close the existing ORSEC service before starting the isolated simulation." -ForegroundColor Yellow
    exit 2
}

$serviceScript = Join-Path $PSScriptRoot 'Launch-Orsec-Service.ps1'
$serviceArguments = '-NoProfile -ExecutionPolicy Bypass -File "' + $serviceScript + '" -Demo -SeedSimulationAccounts'
$serviceProcess = Start-Process -FilePath 'powershell.exe' -ArgumentList $serviceArguments `
    -WorkingDirectory $projectRoot -PassThru

$deadline = (Get-Date).AddMinutes(2)
$serviceReady = $false
while ((Get-Date) -lt $deadline) {
    $serviceProcess.Refresh()
    if ($serviceProcess.HasExited) {
        Write-Host "The DEMO service exited during startup (exit code $($serviceProcess.ExitCode)). Check its service window." -ForegroundColor Red
        exit 1
    }
    $probe = New-Object System.Net.Sockets.TcpClient
    try {
        $probe.Connect('127.0.0.1', $port)
        $serviceReady = $true
    } catch {
        Start-Sleep -Seconds 1
    } finally {
        $probe.Dispose()
    }
    if ($serviceReady) { break }
}
if (-not $serviceReady) {
    Write-Host 'The DEMO service did not open port 4178 within two minutes. Check the service window.' -ForegroundColor Red
    exit 1
}

Write-Host 'DEMO service ready. Opening the Expertise et bilan instructor module.' -ForegroundColor Green
& (Join-Path $PSScriptRoot 'Launch-Orsec.ps1') -Module 'expertise-bilan' -Demo
