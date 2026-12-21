# Secrétariat général workspace — source assessment

**Inspected:** `aminemerzouk-boop/ORSEC_Modular`, branch `arena/4cbe2288-orsec-modular`, commit `709093e` (the pushed master-prompt file). This is a source assessment, not an operational, legal, security, database, or UI certification.

## What exists and can be reused

- The desktop is a shared JavaFX platform with 14 module launchers. `DesktopApp` enforces module/page access and instantiates the Secrétariat général's `WorkshopPane` for **Rédaction du plan**.
- The existing rédaction bureau is a working multi-view workflow, not a blank placeholder: `WorkshopPane.Bureau` exposes revision setup, contributions, module rédaction, dependencies, meetings, evidence checks, export/visa, and exercise review. The selected plan and its 13 measure records are assembled through `TichyPlan` and `PlanWorkshop`.
- Module contributions and decisions are persisted as ordinary `Domain.Record` data and are validated by the existing `ClientService`/`ServerEngine` path. `TichyPlan.validate`, `PlanWorkshop.validate`, `RevisionFlow.validate`, and `TichyPlanReview.inspect` provide authoritative transition/completeness checks. `RevisionFlow.gaps` also has a narrow set of explicit consistency checks; this is not yet a general validation-rule framework.
- The service defaults to an atomic local state file. PostgreSQL is optional and enabled only when `PostgresStore.configured()` finds a configured JDBC URL. Desktop clients keep per-account/per-module SQLite snapshots and ordered pending operations; the queue exposes version conflicts. These existing persistence and authorization boundaries should be preserved.
- `TichyPlanReview` generates DOCX as OOXML and includes an explicit draft warning. The rédaction screen's current preview is a text view, not a page-faithful export preview. There is no PDF export in this path.
- `Assistant IA` is a separate documentary RAG integration. The Java RAG adapter cannot write plan records, and `/api/ask` is not a full-plan analysis endpoint. Scenario generation is a separate fictional-exercise path. No current source implements persisted full-plan semantic findings or the proposed testing laboratory.

## Material gaps found in source

1. SG editorial text is stored in the plan record's `fields` map using `editorial.<module-slug>`; it is not an independently versioned section entity. The text area in `WorkshopPane.Bureau` previously changed the plan only after **Enregistrer la section**. Navigating away or closing the bureau before that action could discard the current editor buffer.
2. The regular ClientService queue protects an explicitly submitted plan update offline, but it is not a recovery mechanism for text that has not yet been submitted.
3. The current completeness checks remain project-specific. The working tree now exposes their existing blockers as deterministic, snapshot-bound findings, but does not yet provide a configurable general rule engine, persisted finding/review lifecycle, evidence-grounded cross-plan AI analysis, analysis history/staleness, or precision/recall evaluation.
4. Current RAG/document provenance is intentionally bounded to documentary questions. Passing operational plan records into RAG or changing the model/index would violate the existing privacy and architecture boundaries; this assessment makes no such change.
5. Existing `editorialX` and compatibility fields flow through the existing record/codec/storage/export paths. Renaming them or introducing a new relational schema would create migration and compatibility risk without first testing all consumers.

## Implemented increments (desktop runtime still unverified)

The working tree adds an account-scoped, local-only recovery copy for the SG module rédaction text area. It is written atomically after a short debounce and checkpointed on bureau navigation, leaving the bureau, and window close. A recovered draft records the plan version it came from, warns if that version is stale, and shows the current saved text for comparison. A stale in-progress editor retains its original optimistic version; reopening an older recovery copy requires explicit confirmation before applying it to the current version, and no automatic merge is performed. Existing version checks still reject concurrent changes that race with an explicit save. The recovery file is local and **not encrypted**; it is not a plan update, approval, or synchronization. Only **Enregistrer la section** submits the text through the existing version-checked ClientService queue. No database schema, plan fields, model, vector index, operational record, or network contract changed.

The SG **Documents & diffusion** view now presents the existing readiness checks as structured, actionable findings: stable rule IDs, categories, blocking status, detector, target section/module, and plan ID/version/content digest. The detector identifies the code path that raised a blocker, not an authoritative document citation. Findings navigate to the relevant existing workflow and are recomputed from current data; they are not persisted as an analysis history. This is deterministic review only—not AI analysis, risk-severity scoring, or a new set of ORSEC requirements. `TichySprint6Test` now asserts snapshot binding, deterministic IDs, canonical module targets, and the no-findings result after the existing checks pass.

`EditorialDraftStoreTest` covers round-trip recovery, account/plan/module isolation, clearing, canonical module paths, size limits, malformed recovery data, and symlink-directory rejection where the file system permits. Both Java test classes are registered in the repository test runner but could not be compiled or executed here because `javac` is unavailable. Source parsing and the architecture check pass; neither replaces a Maven or Java test run.

## Baseline available in this environment

- `python3 scripts/check-architecture.py`: **PASS** at the inspected baseline (76 compatibility classes, 11 source roots, 14 module launchers, 4 registered infrastructure boundaries).
- `orsec-ai` offline contract suite: **21 tests PASS**; these tests do not establish live Ollama or RAG quality.
- The desktop test runner was invoked for `CoreSmokeTest` and `InfrastructureCompatibilityTest`, but could not start compilation because `javac` is absent. `java`, Maven, and `javac` are not installed in this environment. No current-commit desktop build/test result is claimed. `orsec-desktop/docs/TEST_RESULTS.md` and `docs/TEST_REPORT.md` record older runs and must not be treated as a run of this commit.

## Remaining work in the master prompt

These increments do not implement the requested full redesign. A structured section/revision model and migrations, broader contextual panel, configurable rule engine and full validation dashboard, persisted full-plan AI analyses, evidence-based correction workflow, reproducible testing lab/metrics, and document preview/PDF remain unimplemented or unverified. They require separate safe increments, desktop JDK/Maven execution, and—in the case of any operational-data AI analysis—a reviewed privacy and authorization design first.
