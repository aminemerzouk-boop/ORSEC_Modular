package dz.orsec.core;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import dz.orsec.assistant.rag.*;
/** Public facade retained for callers; all requests now use the real document RAG API. */
public final class OrsecAiClient implements DocumentAssistant, ScenarioGenerator {
 private final HttpRagClient delegate;
 public OrsecAiClient() { this(RagConfig.load()); }
 public OrsecAiClient(RagConfig config) { delegate = new HttpRagClient(config); }
 @Override public CompletableFuture<DocumentAnswer> ask(String question, String region) { return delegate.ask(question, region); }
 @Override public CompletableFuture<String> generateScenario(String prompt, String templateJson, List<String> exampleJson) { return delegate.generateScenario(prompt, templateJson, exampleJson); }
 @Override public CompletableFuture<BackendHealth> health() { return delegate.health(); }
 @Override public String region() { return delegate.region(); }
 /** Source-compatible text accessor; the JavaFX interface uses the typed overload. */
 public CompletableFuture<String> ask(String question) { return ask(question, region()).thenApply(DocumentAnswer::answer); }
}
