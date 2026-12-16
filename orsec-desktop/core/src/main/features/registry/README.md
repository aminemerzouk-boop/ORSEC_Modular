# Service registry

Thirteen-service contribution register; these services are distinct from the seven PC roles.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: ServiceRegister.
First files: ServiceRegister.
Direct compatibility source-set references: plan, platform, revision, shell.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py Sprint7WorkshopTest`. Related: Sprint7WorkshopTest, RevisionWorkflowTest. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
