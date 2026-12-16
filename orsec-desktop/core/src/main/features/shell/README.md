# Application shell and shared editors

Navigation, lifecycle, role entry and shared record forms.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: DesktopApp, Portal, ClosurePane, RecordEditor.
First files: DesktopApp, Portal, RecordEditor, ClosurePane.
Direct compatibility source-set references: alerts, assistant, maps, missions, plan, platform, population, registry, revision, simulation.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py CoreSmokeTest`. Related: CoreSmokeTest, WorkspaceFlowTest, UxRegression, CompactLayoutTest, FireFormLayoutTest, FirePresentationTest, DemoChoiceTest. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
