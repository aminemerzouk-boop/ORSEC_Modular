package dz.orsec.assistant.rag;

import java.util.concurrent.CompletableFuture;

/** Read-only documentary API; deliberately has no operational record dependency. */
public interface DocumentAssistant {
    CompletableFuture<DocumentAnswer> ask(String question, String region);
    CompletableFuture<BackendHealth> health();
    default String region() { return "tichy"; }
}
