# Validation report

Validated on 14 December 2026. This is an architectural source refactoring; RAG integration is not enabled.

## Actual outcomes

| Check | Outcome |
|---|---|
| Original Maven reactor package | PASS: core and pc01–pc07 compiled/packaged |
| Refactored Maven reactor package | PASS: core and pc01–pc07 compiled/packaged with feature roots |
| BUILD-MAVEN-LINUX.sh | PASS: fetched declared dependencies and prepared existing launch paths |
| Architecture policy check | PASS: 60 compatibility classes, 11 roots, 4 extracted package boundaries |
| Original core public API | PASS: javap -public output matches for all 128 original core class files, including nested classes |
| Original Java tests | 16 PASS; 3 FAIL; 1 NOT_RUN after focused reruns |
| Refactored Java tests | 19 PASS; 2 FAIL; 1 NOT_RUN across 22 executable test classes |
| Added infrastructure regression | PASS: cache snapshot bytes, ordered queue, transaction rollback, queue clearing, profile precedence and launcher/public API checks |
| Added legacy chat regression | PASS: isolated loopback /chat fixture checks unchanged request JSON/address, UTF-8/escapes, HTTP errors and invalid response handling |
| RAG offline contract suite | PASS: 15 unittest cases with Ollama/Qdrant HTTP mocked |
| RAG Python source syntax / fiche utility help | PASS: compileall for active/backup files and tests; fiche_test --help only |
| Linux shell syntax | PASS: launch/build/initialization/volume-tool scripts parsed with bash -n |
| Linux PC01–PC07 entry points | PASS for limited smoke scope: each actual RUN-LINUX.sh invocation stayed alive for seven seconds headlessly without startup exceptions, then was deliberately terminated |
| Original files | All 302 mapped; 295 byte-identical; 7 desktop content changes; all 36 RAG originals byte-identical |

## Executable Java suite

| Java executable test | Baseline | Refactored |
|---|---|---|
| CompactLayoutTest | PASS | PASS |
| CoreSmokeTest | PASS | PASS |
| dz.orsec.core.DatabaseIntegrationTest | NOT_RUN | NOT_RUN |
| DemoChoiceTest | FAIL | FAIL |
| FireFormLayoutTest | PASS | PASS |
| FirePresentationTest | FAIL | FAIL |
| InfrastructureCompatibilityTest | Added test | PASS |
| MapIntegrationTest | PASS | PASS |
| dz.orsec.core.RevisionWorkflowTest | PASS | PASS |
| SimulationFixTest | PASS | PASS |
| SimulationFixUiTest | PASS | PASS |
| Sprint4IntegrationTest | PASS | PASS |
| Sprint4RulesTest | PASS | PASS |
| Sprint4UiTest | PASS | PASS |
| dz.orsec.core.Sprint7WorkshopTest | PASS | PASS |
| dz.orsec.core.TichySprint6Test | PASS | PASS |
| dz.orsec.core.TichySprint6UiTest | PASS | PASS |
| dz.orsec.core.TichyUpgradeTest | PASS | PASS |
| UiRegression | PASS | PASS |
| UxRegression | FAIL | PASS |
| WorkspaceFlowTest | PASS | PASS |
| LegacyChatCompatibilityTest | Added test | PASS |

## Failures, retries and interpretation

- DemoChoiceTest fails on both versions at `mode control present on landing`.
- FirePresentationTest fails on both versions at `complete record in one tab`.
- Baseline UxRegression fails at `editing enables Save`, including a focused recheck; final UxRegression passes. The UiRegression entry point, which delegates to UX tests, also passes in the final run. No UI implementation was changed; the reason for this outcome difference has not been established. It is not claimed as a bug fix.
- Sprint4IntegrationTest initially exceeded the runner's 120-second limit on both versions while making progress. A focused rerun with a 360-second limit passed: baseline 121.43 s, refactored 116.99 s. The delivered runner now defaults to 300 s. These timings are not a performance benchmark.
- An initial UI probe with the default headless screen size produced renderer buffer warnings. The recorded complete runs used a 1920×1200 headless screen. This was a test environment adjustment, not a source change.

The two remaining final failures reproduce baseline assertions and are retained for visibility. No final test is claimed successful solely because the Maven reactor succeeded.

## Unavailable / not executed

- DatabaseIntegrationTest compiled but was not run: it writes to PostgreSQL and assumes a compatible instance. No disposable PostgreSQL service was supplied. Its SQL/data mutation paths require a separate controlled run.
- Docker is unavailable here. Compose config validation, image builds, live Qdrant/Ollama readiness/generation, volume import/backup/restore and any document ingestion were not executed. No models/images/documents/vector volumes were provided.
- Native Windows cmd/PowerShell launch/build execution and native Linux desktop visual/manual role-navigation checks were not available. Headless startup/layout tests do not replace them.
- OCR execution was not run: original Setif PDF and the full OCR toolchain were absent. Syntax validation does not establish OCR quality.
- Future desktop→RAG integration, LAN authentication/TLS/authorization, document approval and retrieval-accuracy evaluation remain next-milestone work.

## Toolchain and reproducibility

Used OpenJDK/Javac 21.0.13.1 targeting --release 17, Maven 3.9.9, original declared Maven dependencies, and OpenJFX Monocle 21.0.2 for headless checks. The host initially lacked javac/ct.sym; a matching Debian JDK package was staged locally before successful baseline/final Javac and Maven builds. Initial Maven attempts failed on toolchain/proxy setup; the successful runs used environment proxy settings. No proxy credentials/settings or staged toolchain are included in the deliverable.

RAG tests used an isolated virtual environment installed from the unchanged backend/requirements.txt (FastAPI 0.115.12, Uvicorn 0.34.2, httpx 0.28.1, python-docx 1.2.0) on Python 3.12.16. The Docker application's declared base remains Python 3.12; that image was not run here.

See TEST_MATRIX.md for build, dependency preparation, test selection, headless flags and database opt-in. The runner compiles all tests, executes them in isolated JVM/home directories, retains focused logs locally and writes JSON results. Compact saved evidence is in validation/: final merged results, original first-run outcomes, public-API equality, launcher observations and migration checks. Large raw logs and generated screenshots are not bundled.
