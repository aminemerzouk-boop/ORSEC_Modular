package dz.orsec.core;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import dz.orsec.assistant.rag.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Deterministic tests of the real HTTP adapter against an isolated loopback API. */
public class RagClientIntegrationTest {
    static int checks;
    static void yes(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("RAG HTTP " + (++checks) + ": " + message);
    }
    public static String evidence() {
        return """
            {"answer":"Réponse documentaire العربية.","sources":[{
              "ref":"TICHY-B12-S0","score":0.875,"kind":"table",
              "section":"Fiche 09-07-س","excerpt":"Unité | Responsable | Téléphone",
              "review_status":"provisional","retrieval":"exact_fiche"}],
             "retrieval_method":"exact_fiche","requested_fiche":"09-07-س",
             "review_status":"provisional","answer_method":"extracted_table_headers",
             "citation_refs":["TICHY-B12-S0"],"citation_status":"indexed_table_header"}
            """;
    }
    public static String noEvidence() {
        return """
            {"answer":"Information non trouvée dans les passages consultés.","sources":[],
             "retrieval_method":"exact_fiche_not_found","requested_fiche":"09-99-س",
             "review_status":"provisional","answer_method":"no_retrieved_evidence",
             "citation_refs":[],"citation_status":"none"}
            """;
    }
    public static class Fixture implements AutoCloseable {
        final HttpServer server;
        final ExecutorService executor;
        public volatile String response = evidence();
        public volatile String health = "{\"services\":{\"ollama\":\"ok\",\"qdrant\":\"ok\"},\"ready\":true}";
        public volatile int status = 200;
        public volatile long delay;
        public final AtomicInteger asks = new AtomicInteger(), healths = new AtomicInteger();
        public final AtomicReference<JsonObject> lastQuestion = new AtomicReference<>();
        public final AtomicReference<String> contentType = new AtomicReference<>();
        Fixture() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            executor = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "rag-test-api"); t.setDaemon(true); return t; });
            server.setExecutor(executor);
            server.createContext("/health", exchange -> { healths.incrementAndGet(); reply(exchange, 200, health, 0); });
            server.createContext("/api/ask", exchange -> {
                asks.incrementAndGet(); contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                lastQuestion.set(JsonParser.parseString(body).getAsJsonObject());
                if (!exchange.getRequestMethod().equals("POST")) { reply(exchange, 405, "{}", 0); return; }
                if (status == 302) exchange.getResponseHeaders().set("Location", "http://192.0.2.1:8000/api/ask");
                reply(exchange, status, response, delay);
            });
            server.start();
        }
        public URI uri() { return URI.create("http://127.0.0.1:" + server.getAddress().getPort()); }
        public HttpRagClient client(Duration timeout) {
            return new HttpRagClient(new RagConfig(uri(), Duration.ofSeconds(1), timeout, Duration.ofSeconds(2), "tichy"));
        }
        static void reply(HttpExchange exchange, int status, String body, long delay) {
            try {
                if (delay > 0) Thread.sleep(delay);
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
                exchange.sendResponseHeaders(status, bytes.length);
                try (var out = exchange.getResponseBody()) { out.write(bytes); }
            } catch (IOException ignored) { /* Client cancellation/timeout is expected in these tests. */ }
              catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            finally { exchange.close(); }
        }
        @Override public void close() { server.stop(0); executor.shutdownNow(); }
    }

    static HttpRagClient.RagException failure(CompletableFuture<?> future) throws Exception {
        try { future.get(5, TimeUnit.SECONDS); throw new AssertionError("request unexpectedly succeeded"); }
        catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (!(cause instanceof HttpRagClient.RagException)) throw error;
            return (HttpRagClient.RagException) cause;
        }
    }

    public static void main(String[] args) throws Exception {
        URI closed;
        try (Fixture fixture = new Fixture()) {
            HttpRagClient client = fixture.client(Duration.ofSeconds(3));
            yes(client.health().get(5, TimeUnit.SECONDS).ready(), "GET /health parses ready services");
            String question = "Quelles responsabilités \"ORSEC\" ? العربية\n\\test";
            DocumentAnswer answer = client.ask(question, "tichy").get(5, TimeUnit.SECONDS);
            yes(fixture.lastQuestion.get().size() == 2 && fixture.lastQuestion.get().get("question").getAsString().equals(question)
                    && fixture.lastQuestion.get().get("region").getAsString().equals("tichy"), "POST /api/ask preserves UTF-8, escapes and exactly the two request fields");
            yes(fixture.contentType.get().equals("application/json; charset=UTF-8"), "request JSON content type includes UTF-8");
            yes(answer.answer().contains("العربية") && answer.reviewStatus().equals("provisional")
                    && answer.retrievalMethod().equals("exact_fiche") && answer.requestedFiche().equals("09-07-س")
                    && answer.answerMethod().equals("extracted_table_headers") && answer.citationStatus().equals("indexed_table_header")
                    && answer.citationRefs().equals(List.of("TICHY-B12-S0")), "all answer/provenance fields survive parsing");
            DocumentAnswer.Source source = answer.sources().get(0);
            yes(source.ref().equals("TICHY-B12-S0") && source.score() == 0.875 && source.kind().equals("table")
                    && source.section().equals("Fiche 09-07-س") && source.excerpt().contains("Téléphone")
                    && source.reviewStatus().equals("provisional") && source.retrieval().equals("exact_fiche"), "all seven source fields survive parsing");
            fixture.response = noEvidence();
            answer = client.ask("fiche absente", "tichy").get(5, TimeUnit.SECONDS);
            yes(answer.noEvidence() && answer.sources().isEmpty() && answer.citationRefs().isEmpty(), "no evidence remains an explicit non-generated answer");
            JsonObject optional = JsonParser.parseString(evidence()).getAsJsonObject();
            optional.add("requested_fiche", JsonNull.INSTANCE); optional.getAsJsonArray("sources").get(0).getAsJsonObject().add("score", JsonNull.INSTANCE);
            fixture.response = optional.toString();
            answer = client.ask("question", "tichy").get(5, TimeUnit.SECONDS);
            yes(answer.requestedFiche() == null && answer.sources().get(0).score() == null, "nullable fields remain null");

            for (int status : new int[]{400, 401, 403, 404, 422, 429, 500, 503, 302}) {
                fixture.status = status;
                HttpRagClient.RagException error = failure(client.ask("question", "tichy"));
                yes(error.failure() == HttpRagClient.Failure.HTTP && error.status() == status, "HTTP " + status + " becomes a helpful error without redirects/fallback");
            }
            fixture.status = 200;
            List<String> invalid = new ArrayList<>(List.of("not-json", "{}", "[]", "{\"response\":\"old backend\"}"));
            for (String key : List.of("answer", "sources", "review_status", "retrieval_method", "requested_fiche", "answer_method", "citation_refs", "citation_status")) {
                JsonObject body = JsonParser.parseString(evidence()).getAsJsonObject(); body.remove(key); invalid.add(body.toString());
            }
            JsonObject badScore = JsonParser.parseString(evidence()).getAsJsonObject();
            badScore.getAsJsonArray("sources").get(0).getAsJsonObject().addProperty("score", "0.9"); invalid.add(badScore.toString());
            JsonObject badRef = JsonParser.parseString(evidence()).getAsJsonObject();
            badRef.getAsJsonArray("citation_refs").set(0, new JsonPrimitive("INVENTED")); invalid.add(badRef.toString());
            JsonObject noSources = JsonParser.parseString(evidence()).getAsJsonObject(); noSources.add("sources", new JsonArray()); invalid.add(noSources.toString());
            for (String body : invalid) {
                fixture.response = body;
                yes(failure(client.ask("question", "tichy")).failure() == HttpRagClient.Failure.INVALID_RESPONSE, "invalid or inconsistent response rejected");
            }
            fixture.health = "{\"ready\":false,\"services\":{\"ollama\":\"error\",\"qdrant\":\"ok\"}}";
            yes(!client.health().get(5, TimeUnit.SECONDS).ready(), "backend service degradation is reported");
            fixture.health = "{\"ready\":\"true\",\"services\":{}}";
            yes(failure(client.health()).failure() == HttpRagClient.Failure.INVALID_RESPONSE, "malformed health response rejected");
            fixture.response = evidence(); fixture.delay = 850;
            long start = System.nanoTime(); CompletableFuture<DocumentAnswer> slow = client.ask("question lente", "tichy");
            yes(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 500 && !slow.isDone(), "slow request returns a future without blocking the caller");
            yes(slow.get(5, TimeUnit.SECONDS).sources().size() == 1, "slow successful reply completes normally");
            yes(failure(fixture.client(Duration.ofMillis(150)).ask("timeout", "tichy")).failure() == HttpRagClient.Failure.TIMEOUT, "request timeout is classified explicitly");
            CompletableFuture<?> canceled = client.ask("cancel", "tichy"); canceled.cancel(true);
            yes(canceled.isCancelled(), "caller cancellation is supported");
            int previous = fixture.asks.get();
            try { client.ask(" ", "tichy").get(); throw new AssertionError(); } catch (ExecutionException expected) { }
            try { client.ask("a".repeat(2001), "tichy").get(); throw new AssertionError(); } catch (ExecutionException expected) { }
            yes(fixture.asks.get() == previous, "blank/oversized questions never reach the API");
            closed = fixture.uri();
        }
        HttpRagClient offline = new HttpRagClient(new RagConfig(closed, Duration.ofMillis(200), Duration.ofSeconds(1), Duration.ofSeconds(1), "tichy"));
        yes(failure(offline.health()).failure() == HttpRagClient.Failure.UNAVAILABLE, "stopped backend becomes a recoverable connection failure");
        for (String url : List.of("http://192.168.1.7:8000", "https://pc07:8000", "http://localhost:8000/api/ask", "http://user:secret@localhost:8000")) {
            try { new RagConfig(URI.create(url), Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofSeconds(1), "tichy"); throw new AssertionError("unsafe URL accepted"); }
            catch (IllegalArgumentException expected) { yes(true, "remote/non-root/credential URL rejected"); }
        }
        Path config = Files.createTempFile("orsec-ai-config-", ".properties");
        try {
            Files.writeString(config, "api.url=http://127.0.0.1:8001\nrequest.timeout.seconds=12\n");
            Properties system = new Properties(); system.setProperty("orsec.ai.config", config.toString());
            yes(RagConfig.load(system, Map.of()).baseUri().getPort() == 8001, "file configuration is loaded");
            yes(RagConfig.load(system, Map.of("ORSEC_AI_RAG_URL", "http://127.0.0.1:8002")).baseUri().getPort() == 8002, "environment overrides file");
            system.setProperty("orsec.ai.rag.url", "http://127.0.0.1:8003");
            RagConfig loaded = RagConfig.load(system, Map.of("ORSEC_AI_RAG_URL", "http://127.0.0.1:8002"));
            yes(loaded.baseUri().getPort() == 8003 && loaded.requestTimeout().getSeconds() == 12, "system property overrides environment while preserving other configured values");
        } finally { Files.deleteIfExists(config); }
        System.out.println("ALL " + checks + " RAG HTTP CHECKS PASSED");
    }
}
