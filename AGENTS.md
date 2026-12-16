# ORSEC change navigation

Read `docs/MODULE_INDEX.md` first, then the affected module README and direct dependencies.
Use `rg` and bounded reads. Cache findings; reread only changed files. Expand scope when a call, shared record or failing test requires it.

- `orsec-desktop/`: JavaFX modular monolith, existing Maven core + PC01–PC07 launchers.
- `orsec-ai/`: independent Python/FastAPI RAG. JavaFX now calls its read-only /api/ask and /health endpoints through the local RAG adapter.
- `docs/`: architecture, change guide, test matrix, ownership and migration evidence.
- Desktop feature roots are enumerated in `orsec-desktop/architecture.json`. Their retained `dz.orsec.core` package preserves package-private access, reflection and binary names. These are compatibility source sets, not isolated Maven modules.
- New infrastructure packages live under `orsec-desktop/core/src/main/java/dz/orsec/`.

Change only the requested feature and necessary dependencies. Keep authoritative validation in ServerEngine. Coordinate Domain/Codec, database, networking, shared UI, package changes and architecture.json with affected owners. Do not casually make package-private members public.

Preserve class/record identifiers, binary Codec bytes, schema, SQL projections, ports, authorization, resource paths, sample data, historical versions and licenses. Preserve deterministic questions, calculations, plan consultation and simulations. The old Python chatbot was intentionally deleted; never restore it. OrsecAiClient now delegates to dz.orsec.assistant.rag.HttpRagClient. No runtime Java path may call the old endpoint. See docs/RAG_INTEGRATION_GUIDE.md and docs/architecture/AI_INTEGRATION_PLAN.md.

For RAG: API → hybrid/answering → common/keyword_rank; ingestion is a separate write path. Do not reindex, alter models/collections/dimensions/metadata, expose ports to LAN, or remove volumes. Documents under approved remain unverified. No operational record writes belong in RAG.

Run focused executable tests from `docs/TEST_MATRIX.md`, then the full available suite for architectural changes. Maven package alone does not run the historical main-method tests. Use temporary test homes; PostgreSQL tests require a disposable instance. Record failures and unavailable checks honestly.

Keep MODULE_INDEX, architecture.json and module documentation synchronized with actual source changes. The current input is ORSEC_Modular.rar; the integration report and change CSV identify this milestone. Earlier refactoring reports/maps are historical snapshots, not current test certificates. RAG configuration rejects non-loopback hosts and redirects; remote deployment is not enabled. Do not send operational records to RAG.
