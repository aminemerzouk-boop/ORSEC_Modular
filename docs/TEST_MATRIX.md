# Test matrix

Run from `orsec-desktop` with a JDK 21 installation (sources target Java 17), Maven, and the declared dependencies. The Maven reactor builds `orsec-core` plus all 14 standalone module launchers; Maven does not discover the historical main-method tests in `tests/`. Use the runner below for those tests. The report records actual checks, including baseline failures.

```sh
mvn package
python3 scripts/check-architecture.py
# Dependencies: use BUILD-MAVEN-LINUX.sh or windows/BUILD-MAVEN-WINDOWS.bat first.
python3 scripts/run-tests.py CoreSmokeTest InfrastructureCompatibilityTest HumanitarianModuleTest ModuleIdentityTest SimulationAccountSeedTest
python3 scripts/run-tests.py
# For a headless Linux host, supply a separately installed compatible Monocle JAR:
python3 scripts/run-tests.py --monocle /absolute/path/openjfx-monocle-21.0.2.jar
```

The runner compiles every test, executes each selected test in its own JVM/home, continues after failure and writes `build/validation/results.json` plus individual logs. `--classpath`, `--javac` and `--java` allow an external toolchain. Use a display for interactive rendering checks; Monocle exercises logic/layout but does not validate native Windows/Linux appearance. Timeouts are failures to complete, not passes.

| Feature / module area | Existing relevant tests / regression coverage |
|---|---|
| shell | CoreSmokeTest, WorkspaceFlowTest, UxRegression, CompactLayoutTest, FireFormLayoutTest, FirePresentationTest, DemoChoiceTest |
| plan | TichySprint6Test (including snapshot-bound deterministic review findings), TichySprint6UiTest, TichyUpgradeTest, RevisionWorkflowTest |
| revision | EditorialDraftStoreTest, EditorialWorkspaceStoreTest, RevisionWorkflowTest, Sprint7WorkshopTest, TichySprint6Test |
| missions | CoreSmokeTest, WorkspaceFlowTest, Sprint4IntegrationTest, TichySprint6Test |
| population | CoreSmokeTest, WorkspaceFlowTest, TichySprint6Test |
| alerts | CoreSmokeTest, Sprint4RulesTest, TichySprint6Test, Sprint4IntegrationTest |
| maps | MapIntegrationTest, TichySprint6Test, TichyUpgradeTest |
| simulation | SimulationFixTest, SimulationFixUiTest, Sprint4IntegrationTest, Sprint4RulesTest, Sprint4UiTest, TichySprint6Test |
| assistant | TichySprint6Test, RagClientIntegrationTest, RagAssistantUiTest, DatabaseIntegrationTest (disposable DB only) |
| registry | Sprint7WorkshopTest, RevisionWorkflowTest, ModuleIdentityTest |
| platform / authorization | InfrastructureCompatibilityTest, CoreSmokeTest, HumanitarianModuleTest, ModuleIdentityTest, SimulationAccountSeedTest, Sprint4IntegrationTest, DatabaseIntegrationTest (disposable DB only) |
| module launch matrix | `InfrastructureCompatibilityTest` and `scripts/check-architecture.py` verify launcher/backend registration; manually open all 14 module launchers against the shared service after preparing runtime dependencies. |
| RAG | `orsec-ai/backend/tests/test_contract.py` contains offline API/provenance/retrieval checks with service HTTP mocked. Existing app/fiche_test.py is a manual service utility, including write commands; not a safe unittest suite. |

PostgreSQL: `DatabaseIntegrationTest` contains database writes and connection assumptions; inspect it first, prepare a disposable compatible instance, then explicitly opt in with `--allow-database-tests`. Never point it at operational data. SQL smoke scripts are also operator-run, not automatic.

RAG independent environment:

```sh
cd orsec-ai
python -m venv .venv
. .venv/bin/activate
pip install -r backend/requirements.txt
PYTHONPATH=backend python -m unittest discover -s tests -v
python -m compileall -q backend/app tests
docker compose -f compose.yaml -f compose.rag.yaml config --quiet
```

PowerShell uses `$env:PYTHONPATH='backend'` before `python -m unittest discover -s tests -v`. Docker config/live tests require Docker; models, images, documents and volumes are separate dependencies. Offline tests do not prove retrieval quality or live generation. See `TEST_REPORT.md` for executed outcomes and exclusions.

## Current module migration

`HumanitarianModuleTest` verifies the 14-module catalog, Solidarity routing, module-based write checks, and migration of legacy post/measure account data into module-only account assignments. `ModuleIdentityTest` verifies the 13 plan-measure mappings, module-scoped measure and service-register authorization, canonical and historical plan audiences/field keys, module-owned inventory filtering, and numeric legacy-record compatibility. `RevisionWorkflowTest` covers canonical module identities through the revision workflow; `Sprint7WorkshopTest` retains legacy numeric decision fields as a compatibility case. `scripts/check-architecture.py` verifies each standalone module project, launcher, backend adapter, registration, and build/launch entry points. These structural checks do not replace Java compilation or interactive UI verification.

The older RAG integration tests and reports describe the earlier seven-workstation topology. Update those historical results only when a test is rerun; do not present the recorded PC01–PC07 baselines as verification of the current module launchers. The Sprint 4 guides and screenshots under `orsec-desktop/docs` are likewise archived scenario history; their PC labels and former launcher commands are not current account or launch instructions. The current AI API is loopback-only: `/api/ask` remains documentary RAG, `/api/scenario/generate` creates an unverified fictional draft without retrieval, and `/api/editorial/analyze` plus `/api/editorial/suggest` use only the client-supplied plan snapshot with local Ollama and never call Qdrant. Offline contract checks do not verify a live model response or actual editorial quality.
