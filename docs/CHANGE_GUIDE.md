# Change one feature safely

Start with AGENTS.md → MODULE_INDEX → module README → listed entry class. Read only its necessary calls/contracts. Search with rg before opening a large class; retain findings until those files change.

| Change | Inspect first | Cross-feature coordination | Focused checks |
|---|---|---|---|
| Emergency plan UI | plan/TichyPlanPane; TichyPlanReview | TichyPlan records, revision exports, ServerEngine validation | TichySprint6Test, TichySprint6UiTest |
| GIS layer | maps/TichyMapsPane, TichyMap, TichyGeo; existing resources | ServerEngine for persisted annotations; maps data-generation scripts | MapIntegrationTest, TichyUpgradeTest |
| Database field | platform/Domain, Codec, PostgresStore, PostgresProjection; database SQL | Owner feature, both databases, sync, record versions, wire compatibility | CoreSmokeTest, InfrastructureCompatibilityTest; disposable PostgreSQL test |
| Synchronization | platform/ClientService, ServerHost, Codec; platform.cache.SqliteCache | Feature replay hooks, server validation, pending order/conflicts | CoreSmokeTest, Sprint4IntegrationTest |
| Alert behavior | alerts/TichyAlerts, TichyAlertPane, Communications | Client replay, ServerEngine, simulation | CoreSmokeTest, TichySprint6Test |
| Local rule answer | assistant/TichyAnswers, TichyKnowledge | Domain state and TichyInventory | TichySprint6Test |
| RAG HTTP/configuration | assistant/OrsecAiClient facade; assistant.rag/HttpRagClient and RagConfig; ai.properties.example | Typed answer/source/health contracts, loopback enforcement and deadlines | RagClientIntegrationTest |
| RAG API or JavaFX documentary UI | Python main.py/answering.py; Java AssistantPane/TichyAssistantPane; typed DTOs | hybrid.format_sources and the Java parser; review/citation warnings and UI-thread callbacks | Python offline suite, RagClientIntegrationTest, RagAssistantUiTest |
| Retrieval/ranking | orsec-ai/backend/app/hybrid.py, keyword_rank.py | Payload metadata emitted by ingest.py, collection/model compatibility | Offline unittest suite; controlled retrieval evaluation later |
| Ingestion/OCR | orsec-ai/backend/app/ingest.py, ingestion.py, ocr.py | Document IDs/hash, embeddings, dimension, Qdrant versions | Syntax + fixture-based preview; never auto-index |
| Simulation scenario | simulation/TichyExercise, Exercise, FireDemo | Plan, inventory, alert and server rules | SimulationFixTest, Sprint4IntegrationTest, TichySprint6Test |

The Java feature files above live under core/src/main/features/<feature>/java/dz/orsec/core. New packages use core/src/main/java/dz/orsec. A database-field request is a separate migration task: this refactoring changes no schema or Codec fields.

Keep one small commit per concern. Compile the changed source set through the unchanged core Maven module, run the focused tests, check resource paths and update ownership/index only if paths change. For shared contract edits expand to all dependent features and the full suite. Do not read both applications for a local UI change.
