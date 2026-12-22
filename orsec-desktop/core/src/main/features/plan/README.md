# Plan ORSEC

Plan/measure records, activation decisions, validation and DOCX export. `TichyPlanReview` retains the existing deterministic readiness checks and exposes snapshot-bound findings (rule ID, category, detector, location and navigation target). The SG review view can complement those checks with local whole-plan editorial AI results, but AI findings are not readiness rules or administrative approval.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: TichyPlan, TichyPlanPane, TichyPlanReview.
First files: TichyPlan, TichyPlanPane, TichyPlanReview.
Direct compatibility source-set references: alerts, platform, revision, shell, simulation.

The DOCX export includes the selected plan/version/status, administrative circuit wording, service measures and responsibilities, editorial sections, and available meeting/proof content. Word styles, header, footer, version identity and optional map image are packaged with explicit OOXML relationships. Draft exports are marked non-approved; AI analysis is not represented as an administrative visa. PDF is not implemented in this path.

Interface: existing public/package-private Java methods and `Domain.Record` fields. All writes still pass through `ClientService`/`ServerEngine`. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py TichySprint6Test RevisionWorkflowTest ModuleIdentityTest`. `TichySprint6Test` checks the DOCX XML and styles/header/footer relationships. Related: TichySprint6UiTest, TichyUpgradeTest, RevisionWorkflowTest, ModuleIdentityTest. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
