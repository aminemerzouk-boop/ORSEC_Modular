# Dependencies and communication paths

The Maven graph is unchanged: parent aggregator → core + pc01–pc07; each PC depends only on core. build-helper-maven-plugin 3.6.0 registers eleven feature source roots within core. Java release remains 17; OpenJFX 21.0.2 and all original library versions remain unchanged. The new plugin requires an initial Maven download or a populated offline cache.

| Boundary | Implemented communication | Rule |
|---|---|---|
| Workstations → shell | DesktopApp.launchWorkstation | Keep seven public entry points. |
| UI → client → server | Domain.Operation via ClientService and HTTP ServerHost | ServerEngine validation remains authoritative. |
| Client → SQLite | SqliteCache.load/save; unchanged Codec | Caller retains synchronization/replay; store handles SQL only. |
| Server → persistence | PostgresStore + PostgresProjection; file fallback | Preserve relational schema and binary state together. |
| Compatibility facades → packages | AppPaths → ProfilePaths; Discovery → UdpDiscovery; OrsecAiClient → HttpRagClient | Preserve public entry points; the AI transport is intentionally migrated to documentary RAG. |
| RAG API → retrieval/answering | main.py → hybrid.py/answering.py → common.py/keyword_rank.py | No operational writes. |
| Ingestion → storage | ingest.py → DOCX + embeddings + Qdrant upserts | Separate explicit operator action; never run during desktop startup. |
| Desktop → RAG | AssistantPane → DocumentAssistant/OrsecAiClient → HttpRagClient → /api/ask and /health | Asynchronous, JSON via existing Gson; loopback URLs only, redirects disabled, no operational write API. |

Domain.Record/State/Operation/Result, Codec v1/v2 readers and v2 writer, IDs, schema and class-relative resources remain shared compatibility contracts. TCP 4178/UDP 4179, X-ORSEC-DEMO-KEY/ROLE/RUN headers and user profile directories are unchanged. Offline queues store Codec blobs and preserve position; reconnect replays ordered operations and retains rejected conflicts. PostgreSQL is used when configured; otherwise the server persists an atomic binary snapshot.

## Existing source-set coupling

The table below is generated from conservative identifier references after stripping comments/strings. It is not a method call graph. Reciprocal references and package-private access remain: in particular platform ↔ features, plan ↔ revision and maps ↔ simulation. These are known retained dependencies, not an acyclic architecture claim. Public facade extraction alone does not remove them. New packages may not depend on legacy features, except SqliteCache's explicit Domain/Codec contracts; scripts/check-architecture.py enforces that policy.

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

For subsequent changes: use the module index, relevant README and direct class references first. Introduce further boundaries only with focused regression tests; do not widen legacy member visibility to force a package move.

RAG-specific dependency: JDK HttpClient + existing Gson 2.11.0; no Maven dependency was added. Config and DTOs have no JavaFX or dz.orsec.core dependency. AssistantPane touches only documentary DTOs, not ClientService/ServerEngine operational writes.
