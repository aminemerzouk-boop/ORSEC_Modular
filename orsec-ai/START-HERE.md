# ORSEC AI on Windows and PC07

This kit prepares the Docker infrastructure for Module 17. It contains a Compose configuration, a PowerShell smoke test, and a volume import and migration script. Start with Step 1 and advance only after each expected result. The Docker engine, image archive, and model files still need to be verified on your laptop.

## 1. Verify the Linux engine

Open **Docker Desktop** from the Windows Start menu. Wait for the engine to start. Use the WSL 2 engine and Linux containers. Open PowerShell and run:

```powershell
docker version
docker info --format '{{.OSType}}/{{.Architecture}}'
docker compose version
```

**Pass** when `docker version` displays a **Server** section, the engine reports `linux/x86_64` or `linux/amd64`, and Compose reports a version. This checks the engine without pulling an image.

If the `dockerDesktopLinuxEngine` pipe error remains, quit Docker Desktop. Save work in any WSL distributions before running `wsl --shutdown`, which stops all of them. Reopen Docker Desktop and retry. If the engine still cannot start, record the error shown by Docker Desktop and the output of `wsl --status` and `docker context ls`. Stop at this checkpoint so the engine failure can be diagnosed.

## 2. Load your friend's Ollama image

Extract the ZIP and open PowerShell in the folder containing `compose.yaml`. Change the example D: path to your actual archive location.

```powershell
docker image load -i 'D:\ORSEC-Copy\ollama-image.tar'
```

Use the exact tag printed after **Loaded image** in the next command. The example is for an archive that prints `ollama/ollama:0.33.3`. If it prints `:latest`, use that as the source tag. If Docker prints only **Loaded image ID**, use that ID.

```powershell
$loadedImage = 'ollama/ollama:0.33.3'
docker image inspect $loadedImage --format '{{.Os}}/{{.Architecture}}'
```

**Pass** when the image reports `linux/amd64`. Then give that image the local name used by the kit and start Ollama alone.

```powershell
docker image tag $loadedImage orsec-ollama:0.33.3
docker compose config --quiet
docker compose up -d --pull never ollama
docker compose ps ollama
Invoke-RestMethod 'http://127.0.0.1:11434/api/version'
docker compose exec -T ollama ollama list
```

**Pass** when the API reports `0.33.3`. If the API has just started, retry the request after a few seconds. For a failing container, run `docker compose logs --tail 80 ollama`. If port 11434 is in use, set `$env:ORSEC_OLLAMA_PORT = '11435'` in this PowerShell session, rerun Compose, and change the manual API URL to port 11435. The smoke test reads the same environment variable.

## 3. Import and test your copied Llama 3.2

A Docker image archive usually contains the Ollama runtime. A model pulled into a volume lives separately. Check which file format your friend copied.

| What you have | What to use |
| --- | --- |
| A directory with `blobs` and `manifests` | Use the model-store import below. A native Windows Ollama installation usually stores these under `%USERPROFILE%\.ollama\models`. |
| A TAR or ZIP containing `blobs` and `manifests` | Inspect the archive with `tar -tf` first. Extract it to its own folder. Point the import at the directory that holds the two subfolders, or its parent if it is named `models`. |
| A single `.gguf` file | Use the GGUF import below. |
| Only `ollama-image.tar` and the model name | Ask for the model bytes. For a Docker source, your friend can use `docker inspect <ollama-container> --format '{{range .Config.Env}}{{println .}}{{end}}' \| Select-String '^OLLAMA_MODELS='` to check for `OLLAMA_MODELS`, then `docker cp <ollama-container>:/root/.ollama/models .\models` for the default official-image path. Use their configured model path if different. |

### Import an Ollama model store

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Manage-Data.ps1 -Action ImportModels -Path 'D:\ORSEC-Copy\models'
docker compose up -d --pull never ollama
docker compose exec -T ollama ollama list
```

The import stops this kit's Ollama service before copying. It can add models to the existing store and refuses to overwrite a conflicting tag or blob. If your friend has the embedding model too, you can import both together. If `ollama list` already shows the exact copied tag and `ollama show` succeeds, you can proceed to the test.

### Import a GGUF file

With Ollama running, supply the real file path. A Llama 3.2 **Instruct** GGUF is appropriate for testing chat. A raw GGUF can differ from the Ollama library package in its chat template and defaults.

```powershell
$ollamaId = docker compose ps -q ollama
docker cp 'D:\ORSEC-Copy\llama3.2.gguf' "${ollamaId}:/tmp/llama3.2.gguf"
'FROM /tmp/llama3.2.gguf' | Set-Content -Encoding ASCII .\Modelfile
docker cp .\Modelfile "${ollamaId}:/tmp/Modelfile.orsec"
docker compose exec -T ollama ollama create llama3.2-local -f /tmp/Modelfile.orsec
docker compose exec -T ollama ollama list
```

### Check inference and memory

Use the exact name from `ollama list`. Replace the example tag below if you have `llama3.2:1b`, `llama3.2:3b`, or `llama3.2-local:latest`.

```powershell
$chatModel = 'llama3.2:latest'
docker compose exec -T ollama ollama show $chatModel
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Test-Stack.ps1 -ChatModel $chatModel
docker stats --no-stream
docker compose exec -T ollama ollama ps
```

**Pass** when the smoke test returns a short French reply. An empty `ollama ps` after the request is expected with immediate unloading enabled. `docker stats --no-stream` gives a point-in-time reading. Run `docker stats` in a second window during generation to see the peak.

Ollama lists the default Llama 3.2 package as **3B and 2.0 GB on disk**. The optional 1B package is about **1.3 GB on disk**. Test the copied model first. If the 3B model cannot fit or is too slow, close other large apps, retry with Ollama alone, and prefer a copied 1B model if your friend has one. Download the 1B variant only if needed. The 8 GB laptop starts with CPU-only inference, a 2,048-token context, one request at a time, and one loaded model at a time. Runtime RAM also depends on the model file and context. The kit makes no changes to global WSL settings.

## 4. Cache the two remaining dependencies

When connectivity allows, download Qdrant and one lightweight multilingual embedding model. Qdrant stores and searches vectors. EmbeddingGemma turns passages and questions into vectors for that search. Skip the model pull if the exact embedding tag was copied and is listed locally.

```powershell
docker pull --platform linux/amd64 qdrant/qdrant:v1.18.0
docker compose exec -T ollama ollama list
docker compose exec -T ollama ollama pull embeddinggemma:300m
docker compose up -d --pull never qdrant
docker compose ps
```

EmbeddingGemma is approximately **622 MB**. If your connection cannot finish the downloads, your friend can provide the Qdrant archive with `docker image save -o qdrant-image.tar qdrant/qdrant:v1.18.0` after pulling the Linux/amd64 image. Load that archive with `docker image load -i`. For EmbeddingGemma, ask for its model store and use the same Step 3 import. Identical files already present in your store are skipped.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Test-Stack.ps1 -ChatModel $chatModel -Retrieval
```

**Pass** when the test prints an embedding dimension, retrieves `Fiche synthétique Tichy`, and Llama answers with `DEMO-TICHY-42`. The materials are fictitious. The test writes a small `orsec_fixture_…` collection named from the embedding model's digest. It exercises the HTTP and vector retrieval pipeline before the FastAPI implementation. The script derives vector dimensions from the model response. Rebuild the real index if the embedding model changes.

If the dashboard port is in use, set `$env:ORSEC_QDRANT_PORT = '6334'` in this session and rerun Compose and the test. Qdrant is available for local inspection at [http://127.0.0.1:6333/dashboard](http://127.0.0.1:6333/dashboard) with the default port.

## 5. Bundle and verify offline migration

Once the tests pass, export the images and data. Choose a new path on a drive with room for the image and volume archives. Linux image layers, the TAR files, and Docker-managed storage can occupy space at the same time. A USB drive formatted FAT32 has a 4 GiB single-file limit.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Manage-Data.ps1 -Action Backup -Path 'D:\ORSEC-AI-OFFLINE'
```

The backup stops both services and writes `images.tar`, `models.tar`, `vectors.tar`, and `SHA256SUMS`. Copy that folder **and** this extracted kit. Prepare Docker and Compose on PC07 before going offline. Back up approved source documents separately when you have them. A completed backup has all four files. If it fails, leave that directory aside and retry to a new location.

On a Windows PC07 with a working Linux/amd64 engine and empty ORSEC AI volumes, open PowerShell in the copied kit folder and run:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Manage-Data.ps1 -Action Restore -Path 'D:\ORSEC-AI-OFFLINE'
docker compose up -d --pull never
docker compose exec -T ollama ollama list
(Invoke-RestMethod 'http://127.0.0.1:6333/collections').result.collections
```

Verify the saved fixture collection exists **before** rerunning the retrieval test, since the test can create it. Repeat both smoke tests with Internet access disconnected. Keep the original backup if restore is interrupted. The helper refuses to extract into nonempty volumes.

For a Linux/amd64 PC07, run the following in a Bash subshell from the copied kit directory. Use the actual backup path. These commands verify the three archives, create stopped containers and empty volumes, and restore the data without installing PowerShell.

```bash
(
    set -eu
    backup="$(realpath /path/to/ORSEC-AI-OFFLINE)"
    kit="$(pwd -P)"
    docker version --format '{{.Server.Os}}/{{.Server.Arch}}' | grep -x 'linux/amd64'
    (cd "$backup" && sha256sum -c SHA256SUMS)
    for volume in orsec-ai-models orsec-ai-vectors; do
        running="$(docker ps -q --filter "volume=$volume")"
        test -z "$running"
    done
    docker image load -i "$backup/images.tar"
    docker compose create --pull never

    volume_tool() {
        docker run --rm --pull=never --network none --user 0 --entrypoint /bin/sh \
            --mount "type=bind,source=$kit,target=/kit,readonly" \
            --mount "type=bind,source=$backup,target=/files,readonly" \
            --mount "type=volume,source=$1,target=/data" \
            orsec-ollama:0.33.3 /kit/volume-tool.sh "$2" "$3"
    }
    volume_tool orsec-ai-models check-empty orsec-ai-models
    volume_tool orsec-ai-vectors check-empty orsec-ai-vectors
    volume_tool orsec-ai-models restore models.tar
    volume_tool orsec-ai-vectors restore vectors.tar
    docker compose up -d --pull never
)
```

Check the loaded models and saved collection on PC07. You can run the PowerShell smoke test there with PowerShell 7, or use `curl` locally against the Ollama and Qdrant APIs. If PC07 uses another CPU architecture, obtain corresponding images and reassess the Compose platform setting before moving the persistent data.

## Sprint 7 and the teacher's specification

| Evidence | Current state |
| --- | --- |
| Specification, pp. 4 and 10–11 | The platform must work offline. Module 17 covers document management, access rights and history. Bloc 3 associates it with RAG, and the listed deliverables include Docker containers and an operational local RAG/AI engine. |
| Sprint 7 `DesktopApp.java` and `TichyAssistantPane.java` | **Assistant IA** routes to `TichyAssistantPane`. `TichyAnswers` and `TichyKnowledge` use Java rules, project data, and predefined passages. **Chat expérimental** opens a separate view. |
| Sprint 7 `IA-ORSEC/app/main.py` and `OrsecAiClient.java` | The experimental `/chat` endpoint calls `qwen2.5:7b` directly. The Java client points to `http://127.0.0.1:8000/chat`. This path has no vector retrieval. |
| Sprint 7 `README.md` and `ServerHost.java` | PC07 hosts operational synchronization over the LAN, with PostgreSQL available when configured. The AI containers in this kit run alongside that application. |

After the offline check, the next implementation milestone is a FastAPI endpoint that retrieves approved passages and returns verifiable citations. It can use `http://ollama:11434` and `http://qdrant:6333` on the Compose network. Keep both infrastructure APIs private to PC07 and expose the authenticated FastAPI interface to the JavaFX clients later. The existing Java/PostgreSQL path remains authoritative for resources, capacities, decisions and simulation calculations.

## Official references

- [Docker Desktop for Windows](https://docs.docker.com/desktop/setup/install/windows-install/) and [WSL commands](https://learn.microsoft.com/en-us/windows/wsl/basic-commands)
- [Docker image load](https://docs.docker.com/reference/cli/docker/image/load/), [Docker image save](https://docs.docker.com/reference/cli/docker/image/save/) and [Docker volumes](https://docs.docker.com/engine/storage/volumes/)
- [Ollama Docker instructions](https://docs.ollama.com/docker), [release 0.33.3](https://github.com/ollama/ollama/releases/tag/v0.33.3), and [Ollama FAQ](https://docs.ollama.com/faq)
- [Llama 3.2](https://ollama.com/library/llama3.2), [EmbeddingGemma](https://ollama.com/library/embeddinggemma) and [Ollama embeddings API](https://docs.ollama.com/api/embed)
- [Qdrant local quickstart](https://qdrant.tech/documentation/quickstart/) and [v1.18.0 image build](https://github.com/qdrant/qdrant/actions/workflows/docker-image.yml)
