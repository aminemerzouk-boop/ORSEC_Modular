package dz.orsec.core;

import java.nio.file.Files;
import java.nio.file.Path;

/** Regression checks for the strict, additive scenario-example folder reader. */
public final class ScenarioExampleLibraryTest {
    private static int checks;

    private static void yes(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("SCENARIO EXAMPLES " + (++checks) + ": " + message);
    }

    public static void main(String[] args) throws Exception {
        ScenarioExampleLibrary.Preparation bundled = ScenarioExampleLibrary.prepareDefault();
        yes(bundled.ready() && bundled.validFiles() == 10 && bundled.discoveredFiles() == 10,
            "the ten fictional JSON files are discovered and strictly validated");
        yes(bundled.rejectedFiles() == 0 && bundled.omittedFiles() == 0,
            "the bundled examples contain no invalid or over-limit files");
        for (String json : bundled.examples()) {
            SimulationScenario scenario = SimulationScenario.parse(json);
            yes(scenario.exerciseOnly && scenario.schemaVersion == SimulationScenario.SCHEMA_VERSION,
                "prepared examples remain versioned and exercise-only: " + scenario.id);
        }

        Path directory = Files.createTempDirectory("orsec-scenario-examples-");
        try {
            SimulationScenario extra = SimulationScenario.authoringTemplate();
            extra.title = "Exemple ajouté par l’utilisateur";
            Files.writeString(directory.resolve("ajout.JSON"), extra.toJson());
            Files.writeString(directory.resolve("invalide.json"), "{\"schemaVersion\":1,\"id\":\"sans-schema\"}");
            ScenarioExampleLibrary.Preparation prepared = ScenarioExampleLibrary.prepare(directory);
            yes(prepared.validFiles() == 1 && prepared.discoveredFiles() == 2,
                "additional JSON files are discovered while invalid files are skipped");
            yes(prepared.rejectedFiles() == 1 && prepared.omittedFiles() == 0,
                "invalid example files are counted and reported instead of being sent");
            yes(SimulationScenario.parse(prepared.examples().get(0)).title.equals(extra.title),
                "additional validated examples are normalized through the import parser");
        } finally {
            try (var files = Files.list(directory)) {
                for (Path file : files.toList()) Files.deleteIfExists(file);
            }
            Files.deleteIfExists(directory);
        }
        System.out.println("ALL " + checks + " SCENARIO EXAMPLE CHECKS PASSED");
    }
}
