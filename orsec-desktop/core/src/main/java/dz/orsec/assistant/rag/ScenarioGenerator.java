package dz.orsec.assistant.rag;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Local AI endpoint for drafting data-only scenarios from a starter template and optional validated examples. */
public interface ScenarioGenerator {
    CompletableFuture<String> generateScenario(String prompt, String templateJson, List<String> exampleJson);

    /** Compatibility overload for callers that do not prepare examples. */
    default CompletableFuture<String> generateScenario(String prompt, String templateJson) {
        return generateScenario(prompt, templateJson, List.of());
    }
}
