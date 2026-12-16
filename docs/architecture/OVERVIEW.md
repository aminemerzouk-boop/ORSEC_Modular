# Implemented architecture

```text
ORSEC_Modular/
  AGENTS.md
  docs/                         shared navigation, architecture and evidence
  orsec-desktop/
    pom.xml                     existing core + pc01–pc07 reactor
    architecture.json           compatibility source ownership
    core/src/main/features/     11 feature source roots, dz.orsec.core retained
    core/src/main/java/dz/orsec/ extracted platform and documentary RAG packages
    core/src/main/resources/    unchanged classpath assets
    pc01/ ... pc07/             unchanged public launchers
    ai.properties.example       local RAG URL and deadline configuration
    tests/ scripts/ database/   regression checks and operational tooling
  orsec-ai/
    backend/app/                independent RAG implementation and backups
    tests/                      offline contract tests
    data/ocr/setif/              three preserved OCR samples
    compose*.yaml               original localhost services
```

```mermaid
flowchart TB
 subgraph Desktop["JavaFX desktop: existing core Maven module"]
  PCs["PC01–PC07"] --> Shell["Shell and editors"]
  Shell --> Business["Plan, revision, missions, population, alerts, registry, simulation"]
  Shell --> Maps["GIS and local rules assistant"]
  Business --> Platform["Domain, client, server, persistence"]
  Maps --> Platform
  Platform --> Business
  Platform --> Maps
  Platform --> Extracted["Profile, UDP, SQLite packages"]
 end
 subgraph RAG["Independent RAG application"]
  API["FastAPI /api/ask"] --> Retrieval["Exact fiche and hybrid retrieval"]
  Retrieval --> Qdrant["Qdrant"]
  Retrieval --> Ollama["Ollama embeddings"]
  API --> Ollama
 end
 Shell -->|"HTTP asynchrone local"| API
```

Solid reciprocal arrows reflect existing coupling; feature source roots are not package isolation. Extracted SQLite depends on Domain/Codec; pure profile/network packages use JDK APIs; the RAG adapter uses JDK HttpClient and the existing Gson dependency. No new Maven feature artifacts or operational protocols were introduced.

The desktop local rules/excerpts assistant remains intact. Its Assistant IA workspace now also hosts the independent documentary RAG pane. OrsecAiClient delegates to the typed HttpRagClient; the deleted Python backend is not restored. All Java/Python API communication is local and asynchronous; neither RAG nor its UI can write operational records. See the current integration report for verified scope and remaining PC07/LAN protections.
