# ORSEC desktop

JavaFX modular monolith with the existing core and pc01–pc07 Maven modules. The archive was supplied as Sprint8; original Sprint7 folder/build names and Maven 6.0.0-SNAPSHOT coordinates are retained where contractual/historical.

## Build and launch

Install JDK 21 and Maven. Sources target Java 17. The uploaded ZIP did not contain its advertised lib/, build/ or maps/ directories; use the new Maven preparation script once to obtain the declared dependencies and populate build/classes.

```sh
bash BUILD-MAVEN-LINUX.sh
bash RUN-LINUX.sh PC07
bash RUN-LINUX.sh PC01 --presentation
```

Windows: run BUILD-MAVEN-WINDOWS.bat, then RUN-PC07-LOCAL.bat and RUN-PC01-LOCAL.bat. Existing launchers, role IDs, profiles and options remain available. After dependencies are installed, existing BUILD-OFFLINE-WINDOWS.bat can rebuild recursively across the feature roots. Do not reuse stale compiled classes after code changes; rebuild first. Native Windows execution was not available in the refactoring environment.

## Teacher presentation

Run `START-TEACHER-DEMO.bat` to launch PC07 with the isolated, pre-seeded fictitious presentation dataset. Its menu keeps the prior presentation profile or resets only that profile before reseeding; the regular profile is untouched. On a clean profile, create your own PC07 presentation admin. See [`TEACHER-DEMO-GUIDE.md`](TEACHER-DEMO-GUIDE.md) for the optional PC01 account, two-window setup, and short talk track. Rebuild first after pulling source changes.

`mvn package` remains the standard reactor build. The build-helper plugin registers eleven source roots within core; feature packages are not separate Maven modules. Maps/resources remain under core/src/main/resources/dz/orsec/core. Historical README: README-before-refactoring.md; older docs describe several assets absent from the provided archive.

## Development and tests

Start at ../AGENTS.md, ../docs/MODULE_INDEX.md and the affected feature README. Classes retained in dz.orsec.core are grouped under core/src/main/features/<name>/java/dz/orsec/core; new infrastructure uses core/src/main/java/dz/orsec. See ../docs/DEPENDENCIES.md for dependencies and coupling limitations.

```sh
python3 scripts/check-architecture.py
python3 scripts/run-tests.py CoreSmokeTest InfrastructureCompatibilityTest
python3 scripts/run-tests.py
```

Maven alone does not execute historical main-method tests. Test matrix and actual baseline/final results are in ../docs/TEST_MATRIX.md and TEST_REPORT.md. PostgreSQL integration is optional and requires the existing explicit configuration; inspect database/ and docs/DATABASE_INTEGRATION.md. The default server fallback is a binary state file; clients retain SQLite caches/queues.

## Assistant documentaire intégré

L'ancien backend Python a été supprimé intentionnellement et n'est pas restauré. Le seul backend IA est ../orsec-ai, avec FastAPI, Llama, Ollama et Qdrant. Ouvrir **Assistant IA → RAG documentaire**; les questions locales, calculs, consultations de plan et simulations restent dans leurs onglets existants.

Copier ai.properties.example vers ai.properties pour personnaliser l'URL locale et les délais. La valeur par défaut est http://127.0.0.1:8000. La configuration n'est lue qu'à l'ouverture du panneau; une erreur reste visible dans ce panneau et n'empêche pas le démarrage d'ORSEC. Aucun processus Python/Docker ne démarre automatiquement.

Guide de lancement : ../docs/RAG_INTEGRATION_GUIDE.md. Résultats de ce jalon : ../docs/RAG_INTEGRATION_TEST_REPORT.md. Les rapports de refactoring précédents décrivent l'état antérieur et ne constituent pas les résultats de cette intégration.
