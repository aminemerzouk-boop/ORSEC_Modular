# ORSEC desktop

ORSEC desktop is a shared JavaFX platform with **14 standalone module interfaces** and one shared HTTPS service. The modules use the common account, authorization, cache/synchronization, audit, media, and storage APIs in `core`; they do not embed their own server or duplicate platform services.

## Authoritative modules

- `secours-evacuation` — Secours et évacuation
- `securite-publique` — Sécurité publique
- `sante-salubrite` — Santé et salubrité
- `information-public` — Information du public
- `solidarite-ravitaillement` — Solidarité et ravitaillement
- `energie` — Énergie
- `hebergement-provisoire` — Hébergement provisoire
- `travaux-publics` — Travaux publics
- `eau-potable` — Eau potable
- `equipements-materiels` — Équipements et matériels
- `liaison-telecommunications` — Liaison et télécommunications
- `transport` — Transport
- `expertise-bilan` — Expertise et bilan
- `secretariat-general` — Secrétariat général

Each `module-*` Maven project contains a small launcher and depends on `orsec-core`. `core/src/main/java/dz/orsec/core/OrsecServerMain.java` starts the shared headless service on HTTPS port 4178. Run the service once on the designated machine, then launch one or more module clients.

## Build and launch

Use JDK 21 (Java 17 minimum) and Maven. Feature code remains organized in `core/src/main/features/<feature>/java/dz/orsec/core`; Maven registers those roots into the shared core artifact. For the University of Béjaïa server/client deployment, network boundaries, AI limitations, and Dockerization status, see the [French deployment runbook](docs/DEPLOIEMENT_UNIVERSITE_BEJAIA.md).

### Docker (shared service)

From this directory, Docker Compose builds the headless Java service and stores its profile, media, accounts, audit, and TLS identity in a project-scoped named volume:

```sh
docker compose -p orsec-bejaia config --quiet
docker compose -p orsec-bejaia up --build -d
docker compose -p orsec-bejaia ps
docker compose -p orsec-bejaia logs -f orsec-service
```

The default published address is loopback-only (`127.0.0.1:4178`). For approved campus access, set `ORSEC_BIND_ADDRESS` to the infrastructure-assigned interface IP and add `compose.campus.yaml`; it adds a campus binding while keeping loopback available for a local/SSH-tunnel bootstrap. Do not bind all interfaces without an approved firewall rule. Keep the same `-p orsec-bejaia` project name and the same Compose files for restarts/upgrades so the data volume and port bindings remain the same. For campus operations, include `-f compose.yaml -f compose.campus.yaml` and export the approved `ORSEC_BIND_ADDRESS` with each command. `docker compose -p orsec-bejaia down` preserves the volume; **never add `-v` for a routine stop or update**. The service port remains fixed at TCP 4178.

```sh
export ORSEC_BIND_ADDRESS="<IP attribuée au serveur>"
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml config --quiet
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml up --build -d
```

A Linux JavaFX client image with X11/XWayland forwarding is available separately in `compose.client.yaml` for a local Linux desktop; Windows/macOS clients should use their native launchers. The optional AI stack is separately defined under `../orsec-ai/` and remains loopback-only. See [`docs/DEPLOIEMENT_UNIVERSITE_BEJAIA.md`](docs/DEPLOIEMENT_UNIVERSITE_BEJAIA.md) for client-container requirements, persistent-data handling, bootstrap, firewall, and AI limitations.

### Linux

```sh
cd orsec-desktop
./BUILD-MAVEN-LINUX.sh
./START-ORSEC-SERVICE-LINUX.sh --demo   # terminal on the service machine
./RUN-LINUX.sh expertise-bilan --demo   # another terminal; launch participants the same way
```

The service prints its TLS SHA-256 fingerprint. Compare that value with the client’s first-use prompt through a separate trusted channel before pinning it. For a JSON exercise, start both service and clients with `--demo`; the service stores it under an isolated demo profile. For the separate presentation dataset, start both processes with `--presentation`. Do not mix the two modes. The preset module logins described below are provisioned by the Windows simulation launcher; Linux DEMO launch keeps the existing local administrator bootstrap.

### Windows

There are exactly two top-level Windows launchers. Run `windows\BUILD-MAVEN-WINDOWS.bat` once to prepare the application, then choose:

- **Normal ORSEC:** double-click `START-ORSEC.bat`. It starts the shared service in a separate window and opens the Secrétariat général client. A clean normal profile has no preset accounts or passwords; create the first administrator locally during bootstrap with credentials you choose.
- **Isolated simulation:** double-click `START-ORSEC-SIMULATION.bat`. It starts the separate DEMO profile and opens Expertise et bilan. The simulation provisions any missing module accounts in that isolated profile; the usernames (the first word of each canonical module slug) and `123456789123` password are listed in [`SIMULATION-LOGINS.txt`](SIMULATION-LOGINS.txt). Each account is assigned only to its matching module; `secretariat` (module `secretariat-general`) has the `ADMINISTRATEUR` profile for demo account management, and the other module accounts use `RESPONSABLE_CRISE`. Existing same-name simulation accounts are never overwritten. This fixed password is for classroom simulation only—never use it with normal ORSEC data.

Open participant windows with `windows\RUN-<MODULE>.bat -Demo`; the 14 launcher scripts use the canonical module slugs listed above, while usernames use the shorter first words in `SIMULATION-LOGINS.txt`. In the instructor app, open **Simulation → Créer un scénario…** to author a validated starter and save it as JSON. See [`docs/SCENARIO-JSON.md`](docs/SCENARIO-JSON.md) for authoring, import, and safety guidance. `windows\START-ORSEC-DEMO-SERVICE.bat` starts only the seeded simulation service. The presentation-data launcher `windows\START-TEACHER-DEMO.bat` is a separate mode and does not use these simulation credentials. Build, test, PostgreSQL, and module batch utilities are grouped under [`windows/`](windows/README.md).

**Server vs. administrator:** the server is the headless shared HTTPS process on port 4178 that owns shared state and authentication. The administrator is an account with the `ADMINISTRATEUR` security profile, not a separate server or process; account management is inside the Secrétariat général module. Starting a server by itself does not create a normal-mode administrator. The `START-ORSEC.bat` launcher starts both the service and the client used for native local bootstrap; for a Docker service, run `OrsecBootstrapMain` inside the service container as documented in the deployment runbook (not through its published host port). Account assignments are module codes; there is no PC/post field in the current schema. Existing accounts are migrated when the service loads the account directory: legacy PC posts and `Mxx`/Tichy-measure assignments map to module codes, sessions are invalidated when a migration changes an account, and the next account-file write omits the old post field. The former PC workspaces split across modules, so migrated users may have access to multiple module launchers.

Build scripts regenerate `build/classes` from the Maven project outputs. Do not reuse stale compiled classes after source changes. Maven packaging does not run the repository’s historical main-method test suites.

## Teacher presentation

Run `windows/START-TEACHER-DEMO.bat` to use a separate, fictional Tichy presentation dataset. Its menu keeps the last presentation state or resets only that isolated profile. The normal ORSEC profile is not changed. There is no preset username or password; create the first administrator during the local bootstrap, then use the Secrétariat général launcher to administer accounts and the desired module launchers to show workflows. See [`TEACHER-DEMO-GUIDE.md`](TEACHER-DEMO-GUIDE.md) for setup and a talk track.

## Development and tests

The current Secrétariat général drafting flow and the local recovery behavior for editorial text are described in [`docs/SG_AUTHORING.md`](docs/SG_AUTHORING.md). The source-grounded assessment and current desktop-toolchain limitations are recorded in [`../docs/architecture/SG_WORKSPACE_ASSESSMENT_2026-12-16.md`](../docs/architecture/SG_WORKSPACE_ASSESSMENT_2026-12-16.md).

Start at [`AGENTS.md`](AGENTS.md), [`../AGENTS.md`](../AGENTS.md), [`../docs/MODULE_INDEX.md`](../docs/MODULE_INDEX.md), and the affected feature README. `architecture.json` is the feature/module ownership manifest; check it with:

```sh
python3 scripts/check-architecture.py
python3 scripts/run-tests.py CoreSmokeTest InfrastructureCompatibilityTest
python3 scripts/run-tests.py
```

Maven alone does not execute historical main-method tests. Test matrix and recorded baseline results are in [`../docs/TEST_MATRIX.md`](../docs/TEST_MATRIX.md), [`docs/TEST_RESULTS.md`](docs/TEST_RESULTS.md), and the feature-specific reports. PostgreSQL integration is optional and requires the explicit configuration documented in [`docs/DATABASE_INTEGRATION.md`](docs/DATABASE_INTEGRATION.md). The default service state is a binary state file; clients keep per-account, per-module SQLite caches and operation queues.

## Assistant documentaire intégré

The former standalone Python backend was removed intentionally. The optional local AI service is under `../orsec-ai`; it uses FastAPI, Llama, Ollama, and Qdrant. Every module now includes **Assistant IA** in its navigation: open **RAG documentaire** for document questions or **Simulation** to draft a fictional scenario JSON. Local assistant tools use the active module context and permissions. Before generation, **Préparer l’IA avec des exemples** validates the JSON files in [`scenario-examples/`](scenario-examples/), including additional valid files added there. Scenario generation calls a separate local model endpoint without retrieval or operational records; validated examples are supplied as in-context guidance, not model fine-tuning. The desktop validates model output with `SimulationScenario.parse` before enabling the JSON save action. Review the file and then use **Simulation → Importer un scénario JSON** to load it into a DEMO exercise.

Copy `ai.properties.example` to `ai.properties` to customize the local URL and timeouts. The default is `http://127.0.0.1:8001`, matching the Compose host port (container port 8000). Settings are read when the panel opens; connection errors remain visible in that panel and do not prevent ORSEC from starting. No Python or Docker process starts automatically.

See [`../docs/RAG_INTEGRATION_GUIDE.md`](../docs/RAG_INTEGRATION_GUIDE.md) and [`../docs/RAG_INTEGRATION_TEST_REPORT.md`](../docs/RAG_INTEGRATION_TEST_REPORT.md). Older refactoring and Sprint 4 reports describe earlier layouts; their PC labels and archived launch commands are not current account or launcher instructions.
