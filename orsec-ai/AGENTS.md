# RAG scope

Follow ../AGENTS.md. Preserve the existing backend/app layout and backups.
Active API: backend/app/main.py; active retrieval: hybrid.py + keyword_rank.py.
rag.py and retrieval.py are empty; *.backup.py files are historical, not entry points.
Test without services: `PYTHONPATH=backend python -m unittest discover -s tests -v`.
Use explicit compose files: compose.yaml + compose.rag.yaml. The old docker-compose.yml is preserved and empty.
JavaFX integration is implemented through the Java read-only RAG adapter. Do not restore the deleted experimental backend. No Python/Compose runtime changes were needed. Do not run ingest or synthetic fiche_test write commands automatically. No model pulls, Qdrant changes, volume cleanup or LAN publication are part of this refactoring.
