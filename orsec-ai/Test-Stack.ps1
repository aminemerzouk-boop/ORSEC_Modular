param(
    [Parameter(Mandatory = $true)]
    [string]$ChatModel,

    [switch]$Retrieval,

    [string]$EmbeddingModel = 'embeddinggemma:300m'
)

$ErrorActionPreference = 'Stop'
$ollamaPort = if ($env:ORSEC_OLLAMA_PORT) { $env:ORSEC_OLLAMA_PORT } else { '11434' }
$qdrantPort = if ($env:ORSEC_QDRANT_PORT) { $env:ORSEC_QDRANT_PORT } else { '6333' }
$ollama = "http://127.0.0.1:$ollamaPort"
$qdrant = "http://127.0.0.1:$qdrantPort"

function Invoke-Json($uri, $method, $payload) {
    $json = $payload | ConvertTo-Json -Depth 12 -Compress
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($json)
    Invoke-RestMethod -Uri $uri -Method $method -Body $bytes `
        -ContentType 'application/json; charset=utf-8' -TimeoutSec 300
}

function Get-LocalModel($requestedTag, $localModels) {
    if ($requestedTag -notmatch ':') { $requestedTag += ':latest' }
    $model = $localModels | Where-Object { $_.name -eq $requestedTag } | Select-Object -First 1
    if ($null -eq $model) { throw "Model $requestedTag is missing. Check ollama list inside the container." }
    return $model
}

$version = Invoke-RestMethod "$ollama/api/version" -TimeoutSec 15
if ($version.version -ne '0.33.3') { throw "Expected Ollama 0.33.3, got $($version.version)." }

$localModels = (Invoke-RestMethod "$ollama/api/tags" -TimeoutSec 15).models
$chat = Get-LocalModel $ChatModel $localModels
$prompt = 'Réponds en français avec une courte phrase confirmant le démarrage du test local.'

if ($Retrieval) {
    $embedding = Get-LocalModel $EmbeddingModel $localModels
    $qdrantInfo = Invoke-RestMethod "$qdrant/" -TimeoutSec 15
    if ($qdrantInfo.version -ne '1.18.0') { throw "Expected Qdrant 1.18.0, got $($qdrantInfo.version)." }

    $passages = @(
        'DONNÉES FICTIVES. Le code du dossier de test documentaire est DEMO-TICHY-42.',
        'DONNÉES FICTIVES. La couleur du classeur de démonstration est violette.'
    )
    $question = 'Quel identifiant a été attribué au dossier fictif de Tichy ?'
    $embed = Invoke-Json "$ollama/api/embed" Post @{
        model = $embedding.name
        input = @(
            "title: Fiche synthétique Tichy | text: $($passages[0])"
            "title: Inventaire synthétique | text: $($passages[1])"
            "task: search result | query: $question"
        )
        keep_alive = '0s'
    }
    $dimension = $embed.embeddings[0].Count
    if ($embed.embeddings.Count -ne 3 -or $dimension -le 0) {
        throw 'Ollama did not return three usable vectors.'
    }

    $collection = 'orsec_fixture_' + $embedding.digest.Substring(0, 12)
    $uri = "$qdrant/collections/$collection"
    $collections = (Invoke-RestMethod "$qdrant/collections" -TimeoutSec 15).result.collections
    if ($collection -notin $collections.name) {
        Invoke-Json $uri Put @{ vectors = @{ size = $dimension; distance = 'Cosine' } } | Out-Null
    }
    Invoke-Json "$uri/points?wait=true" Put @{
        points = @(
            @{ id = 1; vector = @($embed.embeddings[0]); payload = @{ document = 'Fiche synthétique Tichy'; text = $passages[0] } }
            @{ id = 2; vector = @($embed.embeddings[1]); payload = @{ document = 'Inventaire synthétique'; text = $passages[1] } }
        )
    } | Out-Null

    $result = Invoke-Json "$uri/points/query" Post @{
        query = @($embed.embeddings[2])
        limit = 1
        with_payload = $true
    }
    $hit = $result.result.points | Select-Object -First 1
    if ($null -eq $hit -or $hit.id -ne 1) { throw 'Qdrant did not rank the expected synthetic document first.' }

    Write-Host "Embedding dimensions: $dimension"
    Write-Host "Retrieved source: $($hit.payload.document)"
    $prompt = "Utilise uniquement cet extrait fictif pour répondre en français. Extrait: $($hit.payload.text) Question: $question"
}

$response = Invoke-Json "$ollama/api/generate" Post @{
    model = $chat.name
    prompt = $prompt
    stream = $false
    keep_alive = '0s'
    options = @{ num_ctx = 2048; num_predict = 64; num_thread = 4; temperature = 0 }
}
if (-not $response.done -or [string]::IsNullOrWhiteSpace($response.response)) {
    throw 'Ollama did not return a completed, nonempty response.'
}
Write-Host "Ollama $($version.version) / $($chat.name)"
Write-Host $response.response
if ($Retrieval -and $response.response -notmatch '\bDEMO-TICHY-42\b') {
    throw 'Retrieval passed, but Llama did not reproduce the expected synthetic identifier.'
}
Write-Host 'Smoke test passed.'
