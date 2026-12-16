# Module ownership template

| Module | Primary member | Reviewer | Normal change scope |
|---|---|---|---|
| shell | To assign | To assign | orsec-desktop/core/src/main/features/shell/java |
| plan | To assign | To assign | orsec-desktop/core/src/main/features/plan/java |
| revision | To assign | To assign | orsec-desktop/core/src/main/features/revision/java |
| missions | To assign | To assign | orsec-desktop/core/src/main/features/missions/java |
| population | To assign | To assign | orsec-desktop/core/src/main/features/population/java |
| alerts | To assign | To assign | orsec-desktop/core/src/main/features/alerts/java |
| maps | To assign | To assign | orsec-desktop/core/src/main/features/maps/java |
| simulation | To assign | To assign | orsec-desktop/core/src/main/features/simulation/java |
| assistant | To assign | To assign | orsec-desktop/core/src/main/features/assistant/java |
| registry | To assign | To assign | orsec-desktop/core/src/main/features/registry/java |
| platform | To assign | To assign | orsec-desktop/core/src/main/features/platform/java |
| workstations | To assign | To assign | orsec-desktop/pc01–pc07 |
| RAG API/retrieval | To assign | To assign | orsec-ai/backend/app/main.py, hybrid.py, answering.py, keyword_rank.py |
| RAG ingestion/storage | To assign | To assign | ingest.py, ingestion.py, ocr.py, common.py, compose files |

Shared interfaces: Domain/Codec, ClientService/ServerEngine, database SQL/projection, shared UI, Maven roots and build/launch scripts require the affected feature owners' review. The RAG integration contract requires desktop assistant and RAG owners. Do not assign contributors to edit DesktopApp or ServerEngine concurrently without coordinating the exact methods.

Integration checklist: keep a feature branch and one concern per change; agree shared contracts first; avoid bulk formatting; update module documentation when paths/interfaces change; include focused test results; integrate shared platform changes before dependent feature branches; resolve conflicts by checking behavior, then rerun dependent tests. Source sets share one Java package, so a folder boundary does not protect against accidental package-private coupling.
