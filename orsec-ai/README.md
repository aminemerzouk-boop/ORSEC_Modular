# ORSEC local AI: document RAG and scenario drafting

Active implementation: backend/app/main.py, hybrid.py, keyword_rank.py, answering.py, common.py. `POST /api/ask` remains documentary RAG; `POST /api/scenario/generate` uses the local model to draft fictional scenario JSON without retrieval. Original application/config/data files and backup versions are preserved byte for byte. Empty rag.py/retrieval.py are placeholders. See ../docs/architecture/RAG_READINESS.md and AI_INTEGRATION_PLAN.md for the still-local deployment boundaries.

## Dependencies and execution

Python 3.12 is the existing Docker base. backend/requirements.txt pins FastAPI 0.115.12, Uvicorn 0.34.2, httpx 0.28.1 and python-docx 1.2.0. Inspection/OCR additionally needs PyMuPDF and Tesseract fra/ara/eng; the OCR Dockerfile prepares those tools separately.

Use explicit files so the preserved empty docker-compose.yml is never selected accidentally:

```sh
docker compose -f compose.yaml -f compose.rag.yaml config --quiet
# Ensure these pinned base images already exist when building/running offline.
docker image inspect ollama/ollama:0.33.3 qdrant/qdrant:v1.20.3
# Dockerfile.ollama wraps the Ollama runtime; it does not contain models.
docker compose -f compose.yaml -f compose.rag.yaml build ollama api
# Only after the required model/vector volumes and documents are restored:
docker compose -f compose.yaml -f compose.rag.yaml up -d
curl http://127.0.0.1:8001/health
```

`Dockerfile.ollama` builds `orsec-ollama:0.33.3` from the pinned `ollama/ollama:0.33.3` runtime. Preload that base image first when building offline. Qdrant `qdrant/qdrant:v1.20.3` is also pinned and is not automatically pulled (`pull_policy: never`). Both services are `linux/amd64`. Named volumes are `orsec-ai-models` and `orsec-ai-vectors`; building images does not create or restore the required model/index data. API settings: `llama3.2:latest`; `qwen3-embedding:0.6b`; `orsec_tichy_dev_v3`. Exact embedding dimensions are read from the runtime output/existing collection, not declared in this archive. Do not change them without migration. Original document mounts and model/vector data are absent from the archive; `/health` does not check model/document contents or retrieval quality.

API host publication defaults to 127.0.0.1:8001 (configurable with ORSEC_API_PORT; container port remains 8000) and has no authentication. Docker-internal 0.0.0.0 is not permission to publish on LAN. Host-mode development requires explicit OLLAMA_URL=http://127.0.0.1:11434, QDRANT_URL=http://127.0.0.1:6333 and COLLECTION=orsec_tichy_dev_v3; common.py otherwise defaults to v1 and Docker service DNS. Set CHAT_MODEL/EMBED_MODEL to the existing values, then `uvicorn app.main:app --app-dir backend --host 127.0.0.1 --port 8001`.

No ingestion runs during startup. ingest.py writes vectors and defaults to ten chunks; --preview is read-only but still needs the absent DOCX at /data/approved/tichy/ORSEC TICHY 2026.docx. Ingestion is a separate deliberate operator task. Keep original document IDs/hashes, collection names and metadata. Never run volume deletion or synthetic test writes as routine validation.

## Independent offline tests

```sh
python -m venv .venv
. .venv/bin/activate
pip install -r backend/requirements.txt
PYTHONPATH=backend python -m unittest discover -s tests -v
```

PowerShell: activate .venv/Scripts/Activate.ps1 and set `$env:PYTHONPATH='backend'`. Tests mock service access and do not need Ollama/Qdrant or documents. Original fiche_test.py is a manual utility with both read and write commands. Review it before use. START-HERE.md and README_FIRST.txt are historical setup notes; their older embedding guidance is superseded by the unchanged active Compose configuration above.

## Intégration JavaFX du jalon courant

Ce répertoire est l'unique backend IA de référence. Assistant IA → RAG documentaire appelle /api/ask et /health; Assistant IA → Simulation appelle /api/scenario/generate pour une génération locale sans retrieval. Cette route reçoit le prompt utilisateur, un modèle de départ et jusqu’à 24 JSON de scénario d’exercice version 1 validés côté desktop; les exemples sont résumés en contexte, sans fine-tuning ni modification de poids/index. Ollama reçoit aussi un schéma JSON fermé aligné sur le contrat de Simulation, afin d’interdire les propriétés inconnues à la racine et dans les objets imbriqués. Elle ne lit aucun dossier ORSEC et renvoie un brouillon non vérifié. Le desktop applique ensuite `SimulationScenario.parse` pour les contraintes sémantiques et références croisées; une réponse invalide ne peut pas être enregistrée. L'ancien backend expérimental supprimé n'est pas requis et ne doit pas être restauré.

Voir ../docs/RAG_INTEGRATION_GUIDE.md pour le démarrage local, les contrats API et leurs limites, et ../docs/architecture/AI_INTEGRATION_PLAN.md pour les protections PC07/LAN restant à réaliser. La publication réseau reste strictement sur localhost.
