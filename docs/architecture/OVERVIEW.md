# Implemented architecture

```text
ORSEC_Modular/
  docs/                         shared navigation, architecture and test evidence
  orsec-desktop/
    pom.xml                     core + 14 standalone module projects
    architecture.json           feature roots, module launchers and shared backend ownership
    core/src/main/features/     11 compatibility feature roots; dz.orsec.core retained
    core/src/main/java/dz/orsec/ shared service entrypoint, module API and extracted infrastructure
    module-*/                   one thin Launcher.java per authoritative module slug
    scripts/                    module-aware build, launch and architecture checks
    tests/                      regression tests and test runner
  orsec-ai/
    backend/app/                optional independent documentary RAG service
    tests/                      offline contract tests
    compose*.yaml               optional local services
```

```mermaid
flowchart TB
 subgraph Desktop["Shared ORSEC desktop platform"]
  Modules["14 account-assigned module launchers"] --> Shell["Authenticated DesktopApp shell"]
  Shell --> Backend["Shared module backend registry/API"]
  Shell --> Features["Plan, revision, missions, population, alerts, registry, simulation, GIS"]
  Backend --> Client["ClientService · account + module context"]
  Features --> Client
  Client --> Service["HTTPS service · TLS pin · module authorization"]
  Service --> Policy["PermissionPolicy · profile × module × record"]
  Policy --> Engine["ServerEngine · authoritative business validation"]
  Engine --> Store["PostgreSQL or atomic binary state"]
  Client --> Cache["Per-account/per-module SQLite cache and queue"]
 end
 subgraph RAG["Optional documentary RAG application"]
  API["FastAPI /api/ask"] --> Retrieval["Exact fiche and hybrid retrieval"]
  Retrieval --> Qdrant["Qdrant"]
  Retrieval --> Ollama["Ollama embeddings / generation"]
 end
 Shell -->|"HTTP asynchrone local"| API
```

The 14 standalone launchers share one JavaFX shell, service, account model, `ModuleCatalog`, authorization policy, module backend API, cache/sync, media, audit, and persistence layer. Account assignments are canonical module slugs; compatibility migration maps historical PC/post assignments to modules and drops the old post field. Historical operation records and exercise fixtures can still contain PC labels as domain values; those labels are not account identity. Feature source roots remain in the compatibility package and are ownership/navigation boundaries, not isolated Java packages.

The extracted SQLite adapter has the explicit `Domain`/`Codec` contract; pure profile/network packages use JDK APIs. The shared module API intentionally depends on the shared core. The RAG adapter uses JDK `HttpClient` and existing Gson. Neither the RAG service nor its UI writes operational records. The local rules/excerpts assistant remains intact; `OrsecAiClient` delegates to the typed `HttpRagClient`. See the current module manifest and test reports for what has been checked; the initial assessment and older PC-based validation records remain historical evidence only.
