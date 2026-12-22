# Simulation and fixtures

Historical/guided exercises, injections, scoring state, demo fixtures, and strict scenario JSON validation. `ScenarioExampleLibrary` reads additional fictional generation examples from `orsec-desktop/scenario-examples` only after `SimulationScenario` accepts them.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: Exercise, ExercisePane, SimulationScenario, ScenarioExampleLibrary, FireDemo, TichyExercise, DemoDataset, DemoMode.
First files: Exercise, ExercisePane, SimulationScenario, ScenarioExampleLibrary, TichyExercise, FireDemo, DemoDataset, DemoMode.
Direct compatibility source-set references: alerts, maps, missions, plan, platform, population, registry, revision, shell.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py ScenarioExampleLibraryTest ScenarioImportTest`. Related simulation flows: SimulationFixTest, SimulationFixUiTest, Sprint4IntegrationTest, Sprint4RulesTest, Sprint4UiTest, TichySprint6Test. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
