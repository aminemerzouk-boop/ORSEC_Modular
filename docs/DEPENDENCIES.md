# Dependencies and communication paths

The Maven reactor contains `orsec-core` and 14 standalone `module-*` launchers. Every interface depends on the shared core; it does not own a server, account database, cache protocol, or parallel authorization implementation. The authoritative slugs, launcher packages, backend adapters, and Windows launchers are recorded in [`orsec-desktop/architecture.json`](../orsec-desktop/architecture.json). `build-helper-maven-plugin` 3.6.0 registers eleven compatibility feature roots into core. Java release remains 17; OpenJFX is 21.0.2. Maven needs an initial dependency download or a populated local cache.

| Boundary | Implemented communication | Rule |
|---|---|---|
| Module launcher → shared shell | `DesktopApp.launchModule(moduleSlug, args)` | The account must hold that canonical module assignment. There are no PC01–PC07 launcher projects in the current reactor. |
| Module UI → module backend → shared client | `ModuleBackend` / `ModuleBackendRegistry` → `ClientService` | Each module has one registered backend adapter; all modules use the shared sync, media, audit, cache, and storage APIs. |
| UI → client → service | `Domain.Operation` with module identity via `ClientService` and HTTPS `ServerHost` | `PermissionPolicy` checks profile × module × record; `ServerEngine` remains authoritative for business validation. |
| Client → per-account/per-module SQLite | `SqliteCache.load/save`; Codec blobs | The client owns synchronization and replay; the storage adapter handles SQL only. |
| Service → persistence | `PostgresStore` + `PostgresProjection`; atomic file fallback | PostgreSQL is opt-in; the file store remains available without database configuration. |
| Compatibility facades → infrastructure | `AppPaths` → `ProfilePaths`; `Discovery` → `UdpDiscovery`; `ClientService` → `SqliteCache`; `OrsecAiClient` → `HttpRagClient` | Keep the shared public entry points; infrastructure has no operational feature dependencies except the explicit `Domain`/`Codec` cache contract. |
| RAG API → retrieval/answering | `main.py` → `hybrid.py` / `answering.py` → `common.py` / `keyword_rank.py` | Documentary retrieval only; no operational writes. |
| Ingestion → vector storage | `ingest.py` → DOCX + embeddings + Qdrant upserts | Explicit operator action; never run during desktop startup. |
| Desktop → RAG | `AssistantPane` → `DocumentAssistant` / `OrsecAiClient` → `HttpRagClient` → `/api/ask` and `/health` | Asynchronous, JSON via existing Gson; loopback URLs only, redirects disabled, no operational write API. |

`Domain.Record`, `State`, `Operation`, `Result`, Codec v1/v2 readers and v3 writer, IDs, schema, and class-relative resources remain shared compatibility contracts. The authenticated service uses TLS on TCP 4178; clients pin the service fingerprint and send `X-ORSEC-MODULE` plus `X-ORSEC-RUN`. UDP 4179 is used for LAN discovery. Account identities persist profile and module slugs, not posts. Offline queues and SQLite caches are scoped to an account and module; rejected operations remain visible as conflicts. PostgreSQL is used when configured; otherwise the service persists an atomic binary snapshot.

## Existing source-set coupling

The table below is generated from conservative identifier references after stripping comments/strings. It is not a method call graph. Reciprocal references and package-private access remain: in particular platform ↔ features, plan ↔ revision and maps ↔ simulation. These are known retained dependencies, not an acyclic architecture claim. Public facade extraction alone does not remove them. New infrastructure packages may not depend on legacy features, except `SqliteCache`'s explicit `Domain`/`Codec` contracts; the shared module API and headless service entry point are tracked separately in `architecture.json`.

| Source set | Direct referenced source sets |
|---|---|
| shell | alerts, assistant, maps, missions, plan, platform, population, registry, revision, simulation |
| plan | alerts, platform, revision, shell, simulation |
| revision | alerts, maps, missions, plan, platform, registry, shell |
| missions | alerts, maps, plan, platform, population, shell, simulation |
| population | missions, plan, platform, simulation |
| alerts | plan, platform, shell, simulation |
| maps | plan, platform, shell, simulation |
| simulation | alerts, maps, missions, plan, platform, population, registry, revision, shell |
| assistant | missions, plan, platform, simulation |
| registry | plan, platform, revision, shell |
| platform | alerts, maps, missions, plan, population, registry, revision, simulation |

For subsequent changes: use the module index, relevant README and direct class references first. Introduce further boundaries only with focused regression tests; do not widen legacy member visibility to force a package move. Historical PC/post labels remain solely where they describe old operational records or fixtures; they are not a login identity or assignment mechanism.

RAG-specific dependency: JDK `HttpClient` + existing Gson 2.11.0; no Maven dependency was added. Config and DTOs have no JavaFX or `dz.orsec.core` dependency. `AssistantPane` touches documentary DTOs, not `ClientService`/`ServerEngine` operational writes.
