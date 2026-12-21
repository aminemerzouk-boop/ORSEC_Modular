# Service registry

Module-owned service inventory/register for the 13 ORSEC plan work areas. Each entry is associated with a canonical module slug; historical numeric measure and PC/post values are read only as compatibility data during migration.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: `ServiceRegister`.
Direct compatibility source-set references: plan, platform, revision, shell.

Interface: existing public/package-private Java methods and `Domain` records. All writes still pass through `ClientService`/`ServerEngine` and the module-aware policy. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py Sprint7WorkshopTest RevisionWorkflowTest ModuleIdentityTest`. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
