# Revision and redaction

Contribution correspondence, version workflow, review and document/map annex generation.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: PlanWorkshop, RevisionFlow, WorkshopPane, PlanMapAnnex, TrainingPlans, OrsecReview.
First files: PlanWorkshop, RevisionFlow, WorkshopPane, PlanMapAnnex.
Direct compatibility source-set references: alerts, maps, missions, plan, platform, registry, shell.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py RevisionWorkflowTest`. Related: RevisionWorkflowTest, Sprint7WorkshopTest, TichySprint6Test. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
