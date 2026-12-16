param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('ImportModels', 'Backup', 'Restore')]
    [string]$Action,

    [Parameter(Mandatory = $true)]
    [string]$Path
)

$ErrorActionPreference = 'Stop'
$ollamaImage = 'orsec-ollama:0.33.3'
$qdrantImage = 'qdrant/qdrant:v1.18.0'
$modelVolume = 'orsec-ai-models'
$vectorVolume = 'orsec-ai-vectors'
$files = @('images.tar', 'models.tar', 'vectors.tar')

function Invoke-Docker {
    & docker @args
    if ($LASTEXITCODE -ne 0) {
        throw "Docker command failed with exit code $LASTEXITCODE."
    }
}

function Invoke-VolumeTool($volume, $operation, $value, $volumeMode = 'rw', $fileMode = 'ro') {
    $volumeMount = "type=volume,source=$volume,target=/data"
    if ($volumeMode -eq 'ro') { $volumeMount += ',readonly' }
    $fileMount = "type=bind,source=$folder,target=/files"
    if ($fileMode -eq 'ro') { $fileMount += ',readonly' }
    Invoke-Docker run --rm --pull=never --network none --user 0 --entrypoint /bin/sh `
        --mount "type=bind,source=$PSScriptRoot,target=/kit,readonly" `
        --mount $fileMount --mount $volumeMount $ollamaImage /kit/volume-tool.sh $operation $value
}

function Assert-VolumeStopped($volume) {
    if (Invoke-Docker ps -q --filter "volume=$volume") {
        throw "A running container uses $volume. Stop the ORSEC AI services and retry."
    }
}

function Assert-BindPath($directory) {
    if ($directory -match '[,"]') {
        throw 'Use a directory path without commas or double quotes for this Docker bind mount.'
    }
}

$folder = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Path)
if ($Action -eq 'ImportModels' -and (Test-Path -LiteralPath (Join-Path $folder 'models/blobs') -PathType Container)) {
    $folder = Join-Path $folder 'models'
}
Assert-BindPath $PSScriptRoot
Assert-BindPath $folder

Push-Location -LiteralPath $PSScriptRoot
try {
    $engine = Invoke-Docker version --format '{{.Server.Os}}/{{.Server.Arch}}'
    if ($engine -ne 'linux/amd64') { throw "Expected a linux/amd64 Docker engine. Found $engine." }

    switch ($Action) {
        'ImportModels' {
            foreach ($subdirectory in @('blobs', 'manifests')) {
                if (!(Test-Path -LiteralPath (Join-Path $folder $subdirectory) -PathType Container)) {
                    throw 'Select an Ollama model folder containing both blobs and manifests.'
                }
            }
            Invoke-Docker compose stop ollama
            Assert-VolumeStopped $modelVolume
            Invoke-Docker compose create --pull never ollama
            Invoke-VolumeTool $modelVolume import-models 'models'
            Write-Host 'Model files copied. Start Ollama and run ollama list to confirm the tag.'
        }
        'Backup' {
            if (Test-Path -LiteralPath $folder) {
                throw 'Choose a new backup directory.'
            }
            Invoke-Docker image inspect $ollamaImage $qdrantImage --format '{{.Id}}'
            Invoke-Docker volume inspect $modelVolume $vectorVolume --format '{{.Name}}'
            Invoke-Docker compose stop
            Assert-VolumeStopped $modelVolume
            Assert-VolumeStopped $vectorVolume
            [void][System.IO.Directory]::CreateDirectory($folder)

            Invoke-Docker image save -o (Join-Path $folder 'images.tar') $ollamaImage $qdrantImage
            Invoke-VolumeTool $modelVolume archive 'models.tar' 'ro' 'rw'
            Invoke-VolumeTool $vectorVolume archive 'vectors.tar' 'ro' 'rw'

            $checksums = foreach ($file in $files) {
                $hash = (Get-FileHash -LiteralPath (Join-Path $folder $file) -Algorithm SHA256).Hash
                '{0}  {1}' -f $hash.ToLowerInvariant(), $file
            }
            $checksumPath = Join-Path $folder 'SHA256SUMS'
            [System.IO.File]::WriteAllText($checksumPath, (($checksums -join "`n") + "`n"))
            Write-Host "Backup complete in $folder. The services are stopped."
        }
        'Restore' {
            $checksums = Get-Content -LiteralPath (Join-Path $folder 'SHA256SUMS')
            foreach ($file in $files) {
                $hash = (Get-FileHash -LiteralPath (Join-Path $folder $file) -Algorithm SHA256).Hash
                if (('{0}  {1}' -f $hash.ToLowerInvariant(), $file) -cnotin $checksums) {
                    throw "SHA-256 verification failed for $file."
                }
            }
            Assert-VolumeStopped $modelVolume
            Assert-VolumeStopped $vectorVolume
            Invoke-Docker image load -i (Join-Path $folder 'images.tar')
            Invoke-Docker compose create --pull never
            Invoke-VolumeTool $modelVolume check-empty $modelVolume 'ro'
            Invoke-VolumeTool $vectorVolume check-empty $vectorVolume 'ro'
            Invoke-VolumeTool $modelVolume restore 'models.tar'
            Invoke-VolumeTool $vectorVolume restore 'vectors.tar'
            Write-Host 'Restore complete. Start the services and run the smoke test.'
        }
    }
} finally {
    Pop-Location
}
