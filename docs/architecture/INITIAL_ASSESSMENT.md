# Initial architecture assessment

Audited 14 December 2026 against both uploaded archives.

| Application | Inventory | Dependency direction |
|---|---|---|
| Desktop | 60 core Java classes; 7 launcher classes; parent POM + 8 child POMs; 20 executable test sources | PC01–PC07 → DesktopApp → feature panes, ClientService and ServerEngine → shared records/Codec/storage |
| RAG | 36 files; active FastAPI/hybrid/answering/common/keyword ranking/ingest; backup versions; OCR samples | API → hybrid + answering → HTTP clients → Qdrant and Ollama |
| Experimental chat | IA-ORSEC/app/main.py + OrsecAiClient | Java /chat → FastAPI → qwen2.5:7b; distinct from Llama RAG |

The archive root says ORSEC-Sprint7 although supplied as Sprint8; Maven is dz.orsec.sprint3:6.0.0-SNAPSHOT. Preserve these historical identifiers.

Core classes share dz.orsec.core; numerous package-private members and tests require it. DesktopApp, WorkshopPane, MissionWorkspace, ServerEngine and Domain cross feature boundaries. Domain also references feature record-kind constants. ServerEngine owns validation and persistence; ClientService owns optimistic replay, networking and SQLite. PostgreSQL projects both binary state and relational records; SQLite preserves snapshots/ordered pending operations. LAN uses TCP 4178, UDP 4179 and the existing shared-key/role headers.

First safe boundary: separate the two applications; group Java compatibility sources by feature without changing binary names; extract independent profile, discovery and legacy HTTP code plus SQLite persistence behind unchanged public entry points. Keep large business/UI classes intact pending narrower, tested extraction. Feature source sets are ownership/navigation boundaries, not isolated Java packages. New infrastructure gets explicit packages and dependency checks.

RAG active API supports only Tichy. Exact fiche selection precedes semantic/keyword ranking; sources remain provisional. Setif has three OCR samples, not a supported query region. rag.py/retrieval.py are empty. Compose uses qwen3-embedding:0.6b, llama3.2:latest, orsec_tichy_dev_v3; common.py defaults to v1 outside Compose. No authentication. No integration will be activated.

Missing from supplied desktop archive: documented lib/, build/ and maps/ directories. Missing from RAG: model binaries, Docker images, vector volumes and original approved documents. OCR needs PyMuPDF/Tesseract separately. Initial Maven attempt could not compile because this host initially had a Java runtime without javac; toolchain recovery and baseline tests are recorded in the final test report.
