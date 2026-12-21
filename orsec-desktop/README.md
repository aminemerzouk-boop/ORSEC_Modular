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

Use JDK 21 (Java 17 minimum) and Maven. Feature code remains organized in `core/src/main/features/<feature>/java/dz/orsec/core`; Maven registers those roots into the shared core artifact.

### Linux

```sh
cd orsec-desktop
./BUILD-MAVEN-LINUX.sh
./START-ORSEC-SERVICE-LINUX.sh --demo   # terminal on the service machine
./RUN-LINUX.sh expertise-bilan --demo   # another terminal; launch participants the same way
```

The service prints its TLS SHA-256 fingerprint. Compare that value with the client’s first-use prompt through a separate trusted channel before pinning it. For a JSON exercise, start both service and clients with `--demo`; the service stores it under an isolated demo profile. For the separate presentation dataset, start both processes with `--presentation`. Do not mix the two modes.

### Windows

Run `BUILD-MAVEN-WINDOWS.bat` once. For the scenario exercise, double-click `START-ORSEC-SIMULATION.bat`; it starts an isolated DEMO service and opens the Expertise et bilan instructor module. Alternatively, use `START-ORSEC-DEMO-SERVICE.bat` for the service only, then launch `RUN-EXPERTISE-BILAN.bat -Demo`. Launch participant windows with their `RUN-<MODULE>.bat -Demo` scripts. The 14 launchers use the module names listed above. In the instructor app, open **Simulation → Créer un scénario…** to author a validated starter and save it as JSON. See [`docs/SCENARIO-JSON.md`](docs/SCENARIO-JSON.md) for the authoring, import, and safety guide. `START-TEACHER-DEMO.bat` is a separate presentation-data mode, not the JSON simulation.

The first administrator is bootstrapped locally against the service. Account management is in the Secrétariat général module. Assignments are stored as module codes; there is no PC/post field in the current account schema. Existing accounts are migrated when the service loads the account directory: legacy PC posts and `Mxx`/Tichy-measure assignments map to the new module codes, sessions are invalidated when a migration changes an account, and the next account-file write omits the old post field. The former PC workspaces split across modules, so migrated users may have access to multiple new module launchers.

Build scripts regenerate `build/classes` from the Maven project outputs. Do not reuse stale compiled classes after source changes. Maven packaging does not run the repository’s historical main-method test suites.

## Teacher presentation

Run `START-TEACHER-DEMO.bat` to use a separate, fictional Tichy presentation dataset. Its menu keeps the last presentation state or resets only that isolated profile. The normal ORSEC profile is not changed. There is no preset username or password; create the first administrator during the local bootstrap, then use the Secrétariat général launcher to administer accounts and the desired module launchers to show workflows. See [`TEACHER-DEMO-GUIDE.md`](TEACHER-DEMO-GUIDE.md) for setup and a talk track.

## Development and tests

Start at [`AGENTS.md`](AGENTS.md), [`../AGENTS.md`](../AGENTS.md), [`../docs/MODULE_INDEX.md`](../docs/MODULE_INDEX.md), and the affected feature README. `architecture.json` is the feature/module ownership manifest; check it with:

```sh
python3 scripts/check-architecture.py
python3 scripts/run-tests.py CoreSmokeTest InfrastructureCompatibilityTest
python3 scripts/run-tests.py
```

Maven alone does not execute historical main-method tests. Test matrix and recorded baseline results are in [`../docs/TEST_MATRIX.md`](../docs/TEST_MATRIX.md), [`TEST_REPORT.md`](TEST_REPORT.md), and the feature-specific reports. PostgreSQL integration is optional and requires the explicit configuration documented in [`docs/DATABASE_INTEGRATION.md`](docs/DATABASE_INTEGRATION.md). The default service state is a binary state file; clients keep per-account, per-module SQLite caches and operation queues.

## Assistant documentaire intégré

The former standalone Python backend was removed intentionally. The optional local AI service is under `../orsec-ai`; it uses FastAPI, Llama, Ollama, and Qdrant. Open **Assistant IA → RAG documentaire** for document questions or **Assistant IA → Simulation** to draft a fictional scenario JSON. Scenario generation calls a separate local model endpoint without retrieval or operational records; the desktop validates it with `SimulationScenario.parse` before enabling the JSON save action. Review the file and then use **Simulation → Importer un scénario JSON** to load it into a DEMO exercise.

Copy `ai.properties.example` to `ai.properties` to customize the local URL and timeouts. The default is `http://127.0.0.1:8001`, matching the Compose host port (container port 8000). Settings are read when the panel opens; connection errors remain visible in that panel and do not prevent ORSEC from starting. No Python or Docker process starts automatically.

See [`../docs/RAG_INTEGRATION_GUIDE.md`](../docs/RAG_INTEGRATION_GUIDE.md) and [`../docs/RAG_INTEGRATION_TEST_REPORT.md`](../docs/RAG_INTEGRATION_TEST_REPORT.md). Older refactoring and Sprint 4 reports describe earlier layouts; their PC labels and archived launch commands are not current account or launcher instructions.
