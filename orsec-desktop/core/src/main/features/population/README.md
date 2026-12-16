# Population and evacuation

Individual case/team links and the population workflow. Shared forms and authoritative capacity rules remain in shell/platform.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: CaseAssignments, CaseAssignmentPane, TichyPopulationPane.
First files: CaseAssignments, CaseAssignmentPane, TichyPopulationPane.
Direct compatibility source-set references: missions, plan, platform, simulation.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py CoreSmokeTest`. Related: CoreSmokeTest, WorkspaceFlowTest, TichySprint6Test. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
