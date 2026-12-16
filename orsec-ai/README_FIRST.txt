ORSEC RAG STARTER - development only
===================================

SAFE: This starter uses a SECOND Compose file; it does not edit your existing compose.yaml.
Your current Ollama model volume and Qdrant volume are not changed or removed by creating the files.
NOTE: Ollama and Qdrant must already be running (as you confirmed).

1) EXTRACT the ZIP contents into:
   D:\chatgpt downloads\ORSEC-AI\
   Do not replace compose.yaml, Manage-Data.ps1, or your existing documents.
   You should have compose.rag.yaml and backend\Dockerfile, etc.

2) From PowerShell:
   cd 'D:\chatgpt downloads\ORSEC-AI'
   docker compose -f .\compose.yaml -f .\compose.rag.yaml config --quiet
   docker compose -f .\compose.yaml -f .\compose.rag.yaml build api
   docker compose -f .\compose.yaml -f .\compose.rag.yaml up -d --no-deps api

3) Check readiness:
   Invoke-RestMethod http://127.0.0.1:8000/health

4) Index only 10 Tichy chunks for a quick test:
   docker compose -f .\compose.yaml -f .\compose.rag.yaml run --rm --no-deps api python -m app.ingest --limit 10

5) Test question from PowerShell:
   $body = @{ question = 'Quelles sont les responsabilites du plan ORSEC ?'; region = 'tichy' } | ConvertTo-Json
   Invoke-RestMethod -Uri http://127.0.0.1:8000/api/ask -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 300 | ConvertTo-Json -Depth 6

6) After the test, for full text index (can be slow on 8GB RAM):
   docker compose -f .\compose.yaml -f .\compose.rag.yaml run --rm --no-deps api python -m app.ingest --limit 0

Important:
- The first 10 chunks may not contain the answer to your question. That's expected.
- This is a prototype, not for real operational decisions. Your documents are NOT certified approved by placing them in the folder.
- No authentication. API bound ONLY to local Windows loopback: do NOT expose to LAN.
- The source reference identifies the DOCX block, not a verified page number.
- Reindexing the SAME source version uses stable point IDs, avoiding duplicates. If you CHANGE source content, old-version chunks are NOT automatically removed. Document update/version management is a later milestone.
- Ollama keep-alive zero may make queries slow on the 8GB laptop.
- NEVER run docker compose down -v or docker volume prune.
- The next milestone is evaluate retrieval accuracy and source references, then add approval workflow and Sétif OCR.
