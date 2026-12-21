package dz.orsec.assistant.rag;

import java.util.concurrent.CompletableFuture;

/** Local AI endpoint for generating data-only SimulationScenario JSON from a validated starter template. */
public interface ScenarioGenerator {
    CompletableFuture<String> generateScenario(String prompt, String templateJson);
}
