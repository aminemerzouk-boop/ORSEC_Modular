# Revision and redaction

Contribution correspondence, version workflow, SG authoring, review and document/map annex generation.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: PlanWorkshop, RevisionFlow, EditorialDraftStore, EditorialPlanContext, EditorialRuleChecks, EditorialWorkspaceStore, EditorialEvaluation, WorkshopPane, PlanMapAnnex, TrainingPlans, OrsecReview.
First files: PlanWorkshop, RevisionFlow, WorkshopPane, EditorialDraftStore, EditorialPlanContext.

`WorkshopPane` reuses the selected ORSEC plan, its 13 service measures, received contributions, declared contacts/procedures/resources, and existing version workflow. The SG text area is sectioned into overview, context, responsibilities, resources, procedures, and follow-up. Existing `editorial.<module>` and numeric overview fields remain readable; the other sections are compacted into one bounded JSON field per module so the existing record field-count/size limits and persistence contracts remain unchanged. Writes occur only after explicit save through `ClientService` and the existing `ServerEngine` checks; no database schema, `Domain.Record`, Codec wire format, or permission rule was changed.

`EditorialDraftStore` is a local, account/plan/module-scoped recovery copy for unsent text. It uses atomic replacement and private file permissions where supported. A stale draft retains its original plan version and requires explicit comparison/confirmation; there is no automatic merge. The local recovery copy is not encrypted and is not a plan update or sync operation.

`EditorialRuleChecks` adds reproducible checks for literal placeholders and duplicate titular/suppléant text; it does not infer an official rule. `EditorialWorkspaceStore` persists AI review annotations and isolated evaluation cases in a separate private local JSON store, never the plan, SQLite sync queue, PostgreSQL projection, or RAG index. `EditorialEvaluation` injects controlled faults into a test-copy snapshot and measures actual model observations; copy creation requires `template=Oui` or `trainingOrigin=Oui`. Regression comparisons are only displayed for identical snapshot and expected-label fingerprints. The AI request itself is implemented by the assistant feature's `EditorialAiClient`; it calls the loopback-only local model endpoint directly, not documentary RAG.

User guidance: `orsec-desktop/docs/SG_AUTHORING.md`. Source assessment: `docs/architecture/SG_WORKSPACE_ASSESSMENT_2026-12-16.md`.
Direct compatibility source-set references: alerts, assistant, maps, missions, plan, platform, registry, shell.

New revision correspondence, recipient lists, minutes/proof keys, and draft paths use canonical module slugs. Historical numeric measure codes, PC-role recipients/fields, PC-owned inventory rows, and role-folder drafts are compatibility reads; account identity and authorization come from the active module. All authoritative writes still pass through `ClientService`/`ServerEngine`. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New shared infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py EditorialDraftStoreTest EditorialWorkspaceStoreTest RevisionWorkflowTest TichySprint6Test`. Related: Sprint7WorkshopTest, TichySprint6UiTest, TichyUpgradeTest, ModuleIdentityTest. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
