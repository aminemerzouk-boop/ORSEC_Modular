# Revision and redaction

Contribution correspondence, version workflow, review and document/map annex generation.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: PlanWorkshop, RevisionFlow, WorkshopPane, EditorialDraftStore, PlanMapAnnex, TrainingPlans, OrsecReview.
First files: PlanWorkshop, RevisionFlow, WorkshopPane, EditorialDraftStore, PlanMapAnnex.

`EditorialDraftStore` is an account/plan/module-scoped local recovery copy for the SG's unsent editorial text. It uses atomic replacement and private file permissions where supported. It never writes a plan record; the explicit `Enregistrer la section` action still uses the existing ClientService/version-validation/sync-queue path. Stale recovery drafts retain their original plan version so the UI can warn rather than silently rebase them.

User guidance: `orsec-desktop/docs/SG_AUTHORING.md`. Source assessment and known gaps: `docs/architecture/SG_WORKSPACE_ASSESSMENT_2026-12-16.md`.
Direct compatibility source-set references: alerts, maps, missions, plan, platform, registry, shell.

New revision correspondence, recipient lists, minutes/proof keys, and draft paths use canonical module slugs. Historical numeric measure codes, PC-role recipients/fields, PC-owned inventory rows, and role-folder drafts are compatibility reads; account identity and authorization come from the active module. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py RevisionWorkflowTest`. Related: RevisionWorkflowTest, Sprint7WorkshopTest, TichySprint6Test, ModuleIdentityTest. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
