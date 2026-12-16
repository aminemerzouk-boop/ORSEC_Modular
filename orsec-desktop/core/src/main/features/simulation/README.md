# Simulation and fixtures

Historical/guided exercises, injections, scoring state and demo fixtures.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: Exercise, ExercisePane, FireDemo, TichyExercise, DemoDataset, DemoMode.
First files: Exercise, ExercisePane, TichyExercise, FireDemo, DemoDataset, DemoMode.
Direct compatibility source-set references: alerts, maps, missions, plan, platform, population, registry, revision, shell.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py SimulationFixTest`. Related: SimulationFixTest, SimulationFixUiTest, Sprint4IntegrationTest, Sprint4RulesTest, Sprint4UiTest, TichySprint6Test. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
