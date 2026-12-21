# Module ownership template

The account-assigned standalone modules are listed in `orsec-desktop/architecture.json`; each module project depends on the shared `orsec-core` artifact. The table below assigns maintainers to shared feature code and platform boundaries, not to user account roles.

| Owner area | Primary member | Reviewer | Normal change scope |
|---|---|---|---|
| shell | To assign | To assign | `orsec-desktop/core/src/main/features/shell/java` |
| plan | To assign | To assign | `orsec-desktop/core/src/main/features/plan/java` |
| revision | To assign | To assign | `orsec-desktop/core/src/main/features/revision/java` |
| missions | To assign | To assign | `orsec-desktop/core/src/main/features/missions/java` |
| population | To assign | To assign | `orsec-desktop/core/src/main/features/population/java` |
| alerts | To assign | To assign | `orsec-desktop/core/src/main/features/alerts/java` |
| maps | To assign | To assign | `orsec-desktop/core/src/main/features/maps/java` |
| simulation | To assign | To assign | `orsec-desktop/core/src/main/features/simulation/java` |
| assistant | To assign | To assign | `orsec-desktop/core/src/main/features/assistant/java` |
| registry | To assign | To assign | `orsec-desktop/core/src/main/features/registry/java` |
| platform / authorization | To assign | To assign | `orsec-desktop/core/src/main/features/platform/java` |
| module launchers / backend adapters | To assign | To assign | `orsec-desktop/module-*/` and `orsec-desktop/core/src/main/java/dz/orsec/modules/` |
| build / deployment | To assign | To assign | `orsec-desktop/pom.xml`, `module-*/pom.xml`, build/launch scripts and `architecture.json` |
| RAG API/retrieval | To assign | To assign | `orsec-ai/backend/app/main.py`, `hybrid.py`, `answering.py`, `keyword_rank.py` |
| RAG ingestion/storage | To assign | To assign | `ingest.py`, `ingestion.py`, `ocr.py`, `common.py`, compose files |

Shared interfaces: `Domain`/`Codec`, `ClientService`/`ServerEngine`, account/module authorization, database projection, shared UI, Maven roots and build/launch scripts require review from affected owners. The RAG integration contract requires desktop assistant and RAG owners. Do not assign contributors to edit `DesktopApp` or `ServerEngine` concurrently without coordinating exact methods.

Integration checklist: keep a feature branch and one concern per change; agree shared contracts first; avoid bulk formatting; update the module manifest and docs when paths/interfaces change; include focused test results; integrate shared platform changes before dependent feature changes; resolve conflicts by checking behavior, then rerun dependent tests. Source sets share one Java package, so a folder boundary does not protect against accidental package-private coupling.
