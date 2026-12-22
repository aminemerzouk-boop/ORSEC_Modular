# Shared platform and retained orchestration

Records, wire formats, synchronization, authoritative validation, PostgreSQL and reusable UI helpers. This source set still coordinates feature rules.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: AccountService, AccountSession, AppPaths, Appearance, Catalog, ClientService, Codec, Domain, Discovery, OrsecBootstrapMain, PostgresProjection, PostgresStore, ServerEngine, ServerHost, TichyUi, UiKit.
First files: Domain, Codec, ClientService, ServerEngine, ServerHost, PostgresStore, PostgresProjection.
Direct compatibility source-set references: alerts, maps, missions, plan, population, registry, revision, simulation.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. `OrsecBootstrapMain` is the interactive, fingerprint-confirming first-admin tool for Docker service containers; it sends credentials only to the pinned loopback endpoint and never accepts them as command-line arguments. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py InfrastructureCompatibilityTest HumanitarianModuleTest ModuleIdentityTest`. Related: InfrastructureCompatibilityTest, CoreSmokeTest, HumanitarianModuleTest, ModuleIdentityTest, Sprint4IntegrationTest, DatabaseIntegrationTest (disposable DB only). Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
