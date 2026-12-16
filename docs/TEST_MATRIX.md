# Test matrix

Run from orsec-desktop with a JDK 21 installation (sources target Java 17), Maven and the declared dependencies. `mvn package` compiles all eight child modules but does not discover the historical main-method tests in tests/. Use the runner below for those tests. The report records actual checks, including baseline failures.

```sh
mvn package
python3 scripts/check-architecture.py
# Dependencies: use BUILD-MAVEN-LINUX.sh or BUILD-MAVEN-WINDOWS.bat first.
python3 scripts/run-tests.py CoreSmokeTest InfrastructureCompatibilityTest
python3 scripts/run-tests.py
# For a headless Linux host, supply a separately installed compatible Monocle JAR:
python3 scripts/run-tests.py --monocle /absolute/path/openjfx-monocle-21.0.2.jar
```

The runner compiles every test, executes each selected test in its own JVM/home, continues after failure and writes build/validation/results.json plus individual logs. --classpath, --javac and --java allow an external toolchain. Use a display for interactive rendering checks; Monocle exercises logic/layout but does not validate native Windows/Linux appearance. Timeouts are failures to complete, not passes.

| Module | Existing relevant tests / added regression |
|---|---|
| shell | CoreSmokeTest, WorkspaceFlowTest, UxRegression, CompactLayoutTest, FireFormLayoutTest, FirePresentationTest, DemoChoiceTest |
| plan | TichySprint6Test, TichySprint6UiTest, TichyUpgradeTest, RevisionWorkflowTest |
| revision | RevisionWorkflowTest, Sprint7WorkshopTest, TichySprint6Test |
| missions | CoreSmokeTest, WorkspaceFlowTest, Sprint4IntegrationTest, TichySprint6Test |
| population | CoreSmokeTest, WorkspaceFlowTest, TichySprint6Test |
| alerts | CoreSmokeTest, Sprint4RulesTest, TichySprint6Test, Sprint4IntegrationTest |
| maps | MapIntegrationTest, TichySprint6Test, TichyUpgradeTest |
| simulation | SimulationFixTest, SimulationFixUiTest, Sprint4IntegrationTest, Sprint4RulesTest, Sprint4UiTest, TichySprint6Test |
| assistant | TichySprint6Test, RagClientIntegrationTest, RagAssistantUiTest, DatabaseIntegrationTest (disposable DB only) |
| registry | Sprint7WorkshopTest, RevisionWorkflowTest |
| platform | InfrastructureCompatibilityTest, CoreSmokeTest, Sprint4IntegrationTest, DatabaseIntegrationTest (disposable DB only) |
| workstations | InfrastructureCompatibilityTest loads all seven launcher classes; manually open PC01–PC07 and verify role navigation after preparing runtime dependencies. |
| RAG | Added tests/test_contract.py: 15 offline API/provenance/retrieval checks with all service HTTP mocked. Existing app/fiche_test.py is a manual service utility, including write commands; not a safe unittest suite. |

PostgreSQL: DatabaseIntegrationTest contains database writes and connection assumptions; inspect it first, prepare a disposable compatible instance, then explicitly opt in with --allow-database-tests. Never point it at operational data. SQL smoke scripts are also operator-run, not automatic.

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

PowerShell uses `$env:PYTHONPATH='backend'` before `python -m unittest discover -s tests -v`. Docker config/live tests require Docker; models, images, documents and volumes are separate dependencies. Offline tests do not prove retrieval quality or live generation. See TEST_REPORT.md for executed outcomes and exclusions.

## Jalon courant : intégration RAG

Les tests Java RagClientIntegrationTest et RagAssistantUiTest utilisent un serveur HTTP local simulé et le véritable adaptateur Java. Le second vérifie les contrôles JavaFX, les références/extraits, la conservation de l'historique, l'absence de blocage du thread JavaFX et la navigation Assistant IA pour les sept rôles. L'ancien test de transport expérimental a été remplacé.

Commande ciblée : `python scripts/run-tests.py RagClientIntegrationTest RagAssistantUiTest`. Sans affichage, ajouter `--monocle /chemin/openjfx-monocle-21.0.2.jar`. Le rapport courant est RAG_INTEGRATION_TEST_REPORT.md; TEST_REPORT.md est le résultat historique du refactoring précédent.
