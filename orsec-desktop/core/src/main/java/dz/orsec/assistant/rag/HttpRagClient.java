package dz.orsec.assistant.rag;

import com.google.gson.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/** Asynchronous HTTP/JSON adapter; no JavaFX, database access, redirects or question logging. */
public final class HttpRagClient implements DocumentAssistant {
    public enum Failure { UNAVAILABLE, TIMEOUT, HTTP, INVALID_RESPONSE }

    public static final class RagException extends RuntimeException {
        private final Failure failure;
        private final int status;
        public RagException(Failure failure, String message, int status) {
            super(message); this.failure = failure; this.status = status;
        }
        public Failure failure() { return failure; }
        public int status() { return status; }
    }

    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private final RagConfig config;
    private final HttpClient http;

    public HttpRagClient(RagConfig config) {
        this.config = Objects.requireNonNull(config);
        http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(config.connectTimeout()).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Override public String region() { return config.region(); }

    @Override public CompletableFuture<DocumentAnswer> ask(String question, String region) {
        if (question == null || question.isBlank() || question.codePointCount(0, question.length()) > 2000)
            return CompletableFuture.failedFuture(new IllegalArgumentException("Saisissez une question de 1 à 2000 caractères."));
        if (region == null || region.isBlank())
            return CompletableFuture.failedFuture(new IllegalArgumentException("Région documentaire manquante."));
        String body = JSON.toJson(Map.of("question", question.strip(), "region", region.strip()));
        HttpRequest request = HttpRequest.newBuilder(config.baseUri().resolve("/api/ask"))
                .timeout(config.requestTimeout()).header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        return exchange(request, HttpRagClient::answer);
    }

    @Override public CompletableFuture<BackendHealth> health() {
        HttpRequest request = HttpRequest.newBuilder(config.baseUri().resolve("/health"))
                .timeout(config.healthTimeout()).header("Accept", "application/json").GET().build();
        return exchange(request, HttpRagClient::readHealth);
    }

    private <T> CompletableFuture<T> exchange(HttpRequest request, Function<JsonObject, T> parser) {
        CompletableFuture<HttpResponse<String>> transport = http.sendAsync(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        CompletableFuture<T> result = transport.handleAsync((response, failure) -> {
            if (failure != null) throw networkFailure(failure);
            if (response.statusCode() != 200) throw httpFailure(response.statusCode());
            try {
                if (response.body().length() > 1_048_576) throw new IllegalArgumentException();
                JsonElement element = JSON.fromJson(response.body(), JsonElement.class);
                if (element == null || !element.isJsonObject()) throw new IllegalArgumentException();
                return parser.apply(element.getAsJsonObject());
            } catch (RuntimeException error) {
                throw new RagException(Failure.INVALID_RESPONSE,
                        "Réponse IA invalide ou incomplète. Vérifiez que l'URL correspond au backend RAG ORSEC.", 200);
            }
        });
        result.whenComplete((value, error) -> { if (result.isCancelled()) transport.cancel(true); });
        return result;
    }

    private static RuntimeException networkFailure(Throwable error) {
        while ((error instanceof CompletionException || error instanceof ExecutionException) && error.getCause() != null)
            error = error.getCause();
        if (error instanceof CancellationException) return new CancellationException("Requête IA annulée.");
        if (error instanceof HttpTimeoutException)
            return new RagException(Failure.TIMEOUT, "Délai de réponse IA dépassé. Le calcul peut encore continuer côté serveur ; réessayez après vérification.", 0);
        return new RagException(Failure.UNAVAILABLE,
                "API IA inaccessible. Vérifiez FastAPI, Docker et l'adresse locale configurée. Les autres fonctions ORSEC restent disponibles.", 0);
    }

    private static RagException httpFailure(int status) {
        String message = switch (status) {
            case 400, 422 -> "Question ou région refusée par l'API IA. Vérifiez la saisie et la région configurée.";
            case 401, 403 -> "Accès à l'API IA refusé. Vérifiez la configuration du service.";
            case 404 -> "Endpoint RAG absent. L'API attendue expose POST /api/ask.";
            case 429 -> "Le service IA est occupé. Réessayez plus tard.";
            case 503 -> "RAG indisponible : vérifiez Ollama, le modèle installé et Qdrant. Aucune réponse de remplacement n'a été générée.";
            default -> "Erreur du service IA. Vérifiez le backend avant de réessayer.";
        };
        return new RagException(Failure.HTTP, message + " (HTTP " + status + ")", status);
    }

    private static DocumentAnswer answer(JsonObject root) {
        String answer = string(root, "answer", true);
        String method = string(root, "retrieval_method", true);
        if (!root.has("requested_fiche")) throw new IllegalArgumentException();
        String fiche = optionalString(root, "requested_fiche");
        String review = string(root, "review_status", true);
        String answerMethod = string(root, "answer_method", true);
        String citationStatus = string(root, "citation_status", true);
        List<DocumentAnswer.Source> sources = new ArrayList<>();
        for (JsonElement value : array(root, "sources")) {
            JsonObject source = value.getAsJsonObject();
            Double score = null;
            if (source.has("score") && !source.get("score").isJsonNull()) {
                JsonPrimitive primitive = source.getAsJsonPrimitive("score");
                if (!primitive.isNumber()) throw new IllegalArgumentException();
                score = primitive.getAsDouble();
                if (!Double.isFinite(score)) throw new IllegalArgumentException();
            }
            sources.add(new DocumentAnswer.Source(optionalString(source, "ref"), score,
                    optionalString(source, "kind"), optionalString(source, "section"),
                    optionalString(source, "excerpt"), optionalString(source, "review_status"), optionalString(source, "retrieval")));
        }
        List<String> references = new ArrayList<>();
        for (JsonElement value : array(root, "citation_refs")) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException();
            String ref = value.getAsString();
            if (sources.stream().noneMatch(s -> ref.equals(s.ref()))) throw new IllegalArgumentException();
            references.add(ref);
        }
        if (sources.isEmpty() && !(answerMethod.equals("no_retrieved_evidence") && citationStatus.equals("none") && references.isEmpty()))
            throw new IllegalArgumentException("Answer without evidence");
        if (answerMethod.equals("no_retrieved_evidence") && !sources.isEmpty()) throw new IllegalArgumentException();
        return new DocumentAnswer(answer, sources, method, fiche, review, answerMethod, references, citationStatus);
    }

    private static BackendHealth readHealth(JsonObject root) {
        JsonPrimitive ready = root.getAsJsonPrimitive("ready");
        if (ready == null || !ready.isBoolean()) throw new IllegalArgumentException();
        JsonObject services = root.getAsJsonObject("services");
        Map<String, String> values = new LinkedHashMap<>();
        values.put("ollama", string(services, "ollama", true));
        values.put("qdrant", string(services, "qdrant", true));
        return new BackendHealth(ready.getAsBoolean() && values.values().stream().allMatch("ok"::equals), values);
    }

    private static JsonArray array(JsonObject object, String key) {
        if (object == null || !object.has(key) || !object.get(key).isJsonArray()) throw new IllegalArgumentException();
        return object.getAsJsonArray(key);
    }

    private static String optionalString(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) return null;
        return string(object, key, false);
    }

    private static String string(JsonObject object, String key, boolean nonblank) {
        if (object == null || !object.has(key) || !object.get(key).isJsonPrimitive()) throw new IllegalArgumentException();
        JsonPrimitive value = object.getAsJsonPrimitive(key);
        if (!value.isString() || nonblank && value.getAsString().isBlank()) throw new IllegalArgumentException();
        return value.getAsString();
    }
}
