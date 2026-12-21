# Plan ORSEC

Plan/measure records, activation decisions, validation and export. `TichyPlanReview` exposes the existing deterministic readiness checks as snapshot-bound findings (rule ID, category, detector, location and navigation target); the SG review view presents them without adding AI or persistence semantics.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: TichyPlan, TichyPlanPane, TichyPlanReview.
First files: TichyPlan, TichyPlanPane, TichyPlanReview.
Direct compatibility source-set references: alerts, platform, revision, shell, simulation.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py TichySprint6Test RevisionWorkflowTest ModuleIdentityTest`. Related: TichySprint6Test, TichySprint6UiTest, TichyUpgradeTest, RevisionWorkflowTest, ModuleIdentityTest. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
