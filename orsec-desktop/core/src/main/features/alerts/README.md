# Alerts and communications

Messages, receipts, escalation/contact tracking and historical encrypted communication helpers.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: CommunicationPane, Communications, TichyAlerts, TichyAlertPane, RgbTimeCrypt.
First files: Communications, CommunicationPane, TichyAlerts, TichyAlertPane, RgbTimeCrypt.
Direct compatibility source-set references: plan, platform, shell, simulation.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py CoreSmokeTest`. Related: CoreSmokeTest, Sprint4RulesTest, TichySprint6Test, Sprint4IntegrationTest. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
