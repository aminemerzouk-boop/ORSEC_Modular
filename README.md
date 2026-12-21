# ORSEC — shared desktop platform and documentary RAG

| Location | Purpose |
|---|---|
| `orsec-desktop/` | Shared JavaFX platform, one HTTPS service, and 14 account-assigned module interfaces. |
| `orsec-ai/` | Optional local documentary assistant: FastAPI, Llama, Ollama, Qdrant and retrieval. |
| `docs/MODULE_INDEX.md` | Authoritative module slugs, launcher projects, and shared feature ownership. |
| `docs/TEST_MATRIX.md` | Current test commands, module migration checks, and known test boundaries. |
| `docs/RAG_INTEGRATION_GUIDE.md` | Start the optional API and use Assistant IA. |
| `docs/RAG_INTEGRATION_TEST_REPORT.md` | Recorded RAG checks and exclusions. |

The desktop Maven reactor contains `orsec-core` and 14 thin `module-*` launchers. Start the shared service once, then open the desired module client. Account records store a security profile and module slugs; PC01–PC07 are not account roles or assignment fields. Existing accounts with legacy PC/post assignments are migrated when the account directory loads. The module inventory and launch mapping are maintained in [`orsec-desktop/architecture.json`](orsec-desktop/architecture.json).

In the application, open **Assistant IA → RAG documentaire** from the Expertise et bilan interface. Answers display their source and provisional status. Local plan, workflow and simulation tools remain in their existing module tabs. The Java client uses `/api/ask` and `/health` without journaling questions or modifying operational records. The older experimental backend is not restored; models, original documents and vector volumes are separate dependencies and are never downloaded or reindexed automatically.

The shared service uses HTTPS with a pinned TLS fingerprint. For build and launch instructions, see [`orsec-desktop/README.md`](orsec-desktop/README.md). Optional RAG hosting and network protections are documented in [`docs/architecture/AI_INTEGRATION_PLAN.md`](docs/architecture/AI_INTEGRATION_PLAN.md). Older reports and migration maps are preserved as historical evidence and do not describe the current account or launcher model.
