# Secrétariat général workspace — source assessment

**Baseline inspected:** `aminemerzouk-boop/ORSEC_Modular`, branch `arena/4cbe2288-orsec-modular`, source commit `709093e` recorded during the initial audit. This note is a code assessment, not an operational, legal, security, database, model-quality, or UI certification. Current branch changes and verification limits are recorded below.

## Existing architecture reused

- The desktop is a shared JavaFX platform with 14 module launchers. `DesktopApp` enforces module/page access and instantiates the Secrétariat général's `WorkshopPane` for **Rédaction du plan**.
- The existing rédaction bureau already contains revision setup, contributions, module rédaction, dependencies, meetings, evidence checks, export/visa, and exercise review. The selected plan and its 13 measure records are assembled through `TichyPlan` and `PlanWorkshop`.
- Module contributions and decisions are ordinary `Domain.Record` data and are validated by the existing `ClientService`/`ServerEngine` path. `TichyPlan.validate`, `PlanWorkshop.validate`, `RevisionFlow.validate`, and `TichyPlanReview.inspect` remain authoritative for their existing transitions and completeness rules.
- Local clients retain per-account/per-module SQLite snapshots and ordered pending operations. The optional PostgreSQL path stores a complete `Codec` snapshot plus JSONB desktop records/projections. Editorial plan content continues to use existing `Record.fields`; no PostgreSQL schema, Codec wire format, authorization rule, or RAG index was changed by this feature.
- `TichyPlanReview` produces OOXML DOCX. The editor's in-app preview remains text-oriented; it is not a page-faithful rendering of Word. No PDF export is provided here.
- The documentary RAG integration remains separate from plan analysis and editing. Editorial endpoints use local Ollama directly and do not call `/api/ask` or Qdrant.

## Current implementation in the working tree

### Structured SG authoring and recovery

`WorkshopPane` now presents six editorial sections for the selected measure/module and uses the current plan, module measure, received contribution, declared responsibilities/procedures/resources, and reference strings. It exposes section progress, a text preview, the known local Tichy DOCX when available, and async local-model writing help. The text still belongs to the SG-authored plan record; service-owned responsibility/contribution fields are read for context but are not writable through the SG editor.

The editor autosaves a separate local recovery file after a short debounce and before navigation/closure. Recovery remains account/plan/module scoped, atomic, and unencrypted. It preserves its base version; stale recovery requires comparison/confirmation and is never automatically merged. Explicit save still creates the existing versioned `ClientService` operation and goes through `ServerEngine`/sync-conflict handling.

The plan's existing 100-field / 16,000-character field limits are preserved. The overview keeps its legacy `editorial.<module>` representation and is capped at 16,000 characters; additional sections are compacted into one JSON field per module capped at 15,000 serialized characters. Old section-specific fields remain readable as a compatibility fallback and are removed only on explicit save. This avoids adding a new record schema or exceeding the existing field-count limit under the normal 13-module authoring workflow. Per-field editor limits are visible. There is no independent persisted revision entity for each section.

### Deterministic review, AI review, and writing assistance

Existing readiness checks are exposed as structured, navigable deterministic findings. Additional reproducible checks report literal placeholder markers and textual equality of titular/suppléant; they do not invent an ORSEC rule or a legal conclusion.

`POST /api/editorial/analyze` and `/api/editorial/suggest` accept bounded, structured snapshots from the desktop. The backend prompt treats plan text as untrusted data, restricts evidence and finding locations to supplied facts/locations, and does not consult or write documentary RAG. `EditorialAiClient` enforces the response contract and local `RagConfig`; it does not accept unknown location/evidence references. Model output remains `unverified` and is not an approval. Results are stored separately in the account-scoped local `EditorialWorkspaceStore`; human review supports accept/reject/edit/resolve without changing the plan. Insertion is an explicit action limited to editable SG editorial sections; a subsequent explicit save is still required.

The API request snapshot is capped at 160 KiB. Larger but per-field-valid plan data remains available to the editor and local review UI; analyze/suggest requests fail closed at the request boundary, without affecting explicit plan saves. The endpoint is local-model only; no fallback/simulated result is generated on service failure. No live Ollama response has been certified by offline contract tests.

### Isolated AI evaluation and DOCX

The lab permits copy creation only for records explicitly marked `template=Oui` or `trainingOrigin=Oui`; both the UI and the copy-creation method check this. A copy is a local JSON snapshot. Controlled faults alter only that snapshot, never a plan operation, sync queue, operational record, or RAG document. Observations must come from the real local editorial analysis endpoint; service failure creates no synthetic findings. Each run stores the exact expected labels, snapshot and expected-set fingerprints, observed findings, TP/FP/FN, precision/recall, localization/classification and correction-coverage indicators. Results are marked stale when either current fingerprint differs; regression deltas are withheld unless both fingerprints match across the two runs. Lexical correction coverage is explicitly only a proxy. The local store retains at most 16 cases and 10 runs per case.

DOCX export now includes the recorded editorial sections and version/admin-state context, with explicit draft/non-approval wording, document styles, header/footer, and package relationships (plus the existing optional map image). AI review is not exported as a visa. The source DOCX can be opened locally if the known file is present; its content is not extracted into the AI context.

## Persistence and security boundaries

- The recovery copy and review/lab history are local-only files under the user's data path; they are separate from the plan record and sync queue. POSIX owner permissions are attempted, with OS-profile ACLs otherwise. These files are not encrypted.
- Explicit plan saves continue through `ClientService` and the existing optimistic version checks/permission policy. The bureau shows the existing sync state and queued-operation count and warns that local save does not confirm server receipt.
- Editorial AI calls use the existing loopback-only API configuration and do not redirect; the Python endpoint does not call `retrieve` or `qdrant`. Documentary RAG remains documentary-only.
- The local Tichy DOCX action resolves a fixed repository-relative filename, rejects symlink path components, and asks the operating system to open it. This is not document-text indexing or source verification.

## Verification status and exclusions

- The Python contract suite was rerun offline with model/vector clients mocked: **26/26 passed**. It verifies request/response and boundary contracts, not real model quality.
- `git diff --check` and `python3 orsec-desktop/scripts/check-architecture.py` passed; the architecture checker reported 82 compatibility classes, 11 feature roots, 14 standalone modules, and 4 infrastructure boundaries. A Java syntax-parser pass accepted the nine changed Java source/test files. Static extraction/parsing of the generated OOXML source literals and relationship targets also passed; this is not a generated-file test.
- Java compilation, `EditorialWorkspaceStoreTest`, `TichySprint6Test` (including its new package-integrity assertions), existing Java suites, generated-DOCX opening, JavaFX workflows, PostgreSQL integration, multi-client sync/conflicts, and live Ollama/Qdrant remain unverified. The current environment has no `java`, `javac`, or Maven executable. A Java syntax-parser pass is not a substitute for compilation or execution.
- The separate DOCX source is present in the workspace under `orsec-desktop/docs/Documents_DOCX/Sprint 5/Les plans ORSEC obtenus/ORSEC TICHY 2026.docx`; its local open action has not been exercised through a desktop UI in a headless session.

## Remaining limitations

This increment deliberately does not restructure the application, create a new authoritative database schema, add a general ORSEC rules engine, write AI findings to operational records, send plans to RAG, or create PDF export. Human judgment and the existing APC/daïra circuit remain authoritative. Sections do not have independent server-side revision history; recovery/review/lab files are local and unencrypted; high-volume plans may exceed the explicit 160 KiB AI context cap; and successful handling of those flows on an actual desktop, model service, and PostgreSQL installation remains to be demonstrated.
