# RAG backend navigation

| Concern | First files | Dependencies / tests |
|---|---|---|
| API | app/main.py | FastAPI, httpx; tests/test_contract.py via application root |
| Answers/provenance | app/answering.py; hybrid.format_sources | Pure extraction/sanitization; offline contract tests |
| Retrieval/ranking | app/hybrid.py, keyword_rank.py | common.embed/qdrant, payload metadata; offline mocked tests |
| HTTP/model config | app/common.py, ../compose.rag.yaml | Ollama/Qdrant endpoints, collection/model compatibility |
| DOCX indexing | app/ingest.py | python-docx, original document, embedding model and collection; explicit operator-only writes |
| Inspection/OCR | app/ingestion.py, ocr.py, Dockerfile.ocr | PyMuPDF, Tesseract ara/fra/eng, original PDF/DOCX |

Run `PYTHONPATH=backend python -m unittest discover -s tests -v` from the orsec-ai root. Full independent setup, missing external data and security restrictions are in ../README.md. Empty placeholders and *.backup.py files are preserved; active runtime starts app.main:app. No source file was relocated within app/ or rewritten for this refactoring.
