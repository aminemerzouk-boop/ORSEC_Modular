package dz.orsec.assistant.rag;

import com.google.gson.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/** Asynchronous HTTP/JSON adapter; no JavaFX, database access, redirects or question logging. */
public final class HttpRagClient implements DocumentAssistant, ScenarioGenerator {
    private static final int MAX_SCENARIO_BYTES = 48 * 1024;
    private static final int MAX_EXAMPLES = 24;
    private static final long MAX_EXAMPLE_BYTES = 512L * 1024;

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

    @Override public CompletableFuture<String> generateScenario(String prompt, String templateJson, List<String> exampleJson) {
        if (prompt == null || prompt.isBlank() || prompt.codePointCount(0, prompt.length()) > 2000)
            return CompletableFuture.failedFuture(new IllegalArgumentException("Décrivez le scénario en 1 à 2000 caractères."));
        if (templateJson == null || templateJson.isBlank()
                || templateJson.getBytes(StandardCharsets.UTF_8).length > MAX_SCENARIO_BYTES)
            return CompletableFuture.failedFuture(new IllegalArgumentException("Le modèle de scénario est vide ou dépasse 48 Kio."));
        JsonObject template;
        try {
            JsonElement parsed = JsonParser.parseString(templateJson);
            if (!parsed.isJsonObject()) throw new IllegalArgumentException();
            template = parsed.getAsJsonObject();
            if (!template.has("schemaVersion") || !template.get("schemaVersion").getAsJsonPrimitive().isNumber()
                    || template.get("schemaVersion").getAsInt() != 1
                    || !template.has("exerciseOnly") || !template.get("exerciseOnly").getAsJsonPrimitive().isBoolean()
                    || !template.get("exerciseOnly").getAsBoolean()) throw new IllegalArgumentException();
        } catch (RuntimeException error) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Le modèle doit être un objet JSON de scénario DEMO version 1.", error));
        }
        if (exampleJson == null || exampleJson.size() > MAX_EXAMPLES)
            return CompletableFuture.failedFuture(new IllegalArgumentException("La bibliothèque doit contenir au plus 24 exemples validés."));
        JsonArray examples = new JsonArray();
        long exampleBytes = 0;
        try {
            for (String example : exampleJson) {
                if (example == null || example.isBlank()
                        || example.getBytes(StandardCharsets.UTF_8).length > MAX_SCENARIO_BYTES)
                    throw new IllegalArgumentException("Un exemple est vide ou dépasse 48 Kio.");
                JsonElement parsed = JsonParser.parseString(example);
                if (!parsed.isJsonObject()) throw new IllegalArgumentException("Un exemple doit être un objet JSON.");
                JsonObject scenario = parsed.getAsJsonObject();
                if (!scenario.has("schemaVersion") || !scenario.get("schemaVersion").getAsJsonPrimitive().isNumber()
                        || scenario.get("schemaVersion").getAsInt() != 1
                        || !scenario.has("exerciseOnly") || !scenario.get("exerciseOnly").getAsJsonPrimitive().isBoolean()
                        || !scenario.get("exerciseOnly").getAsBoolean())
                    throw new IllegalArgumentException("Chaque exemple doit être un scénario DEMO version 1.");
                exampleBytes += example.getBytes(StandardCharsets.UTF_8).length;
                if (exampleBytes > MAX_EXAMPLE_BYTES)
                    throw new IllegalArgumentException("Les exemples dépassent la limite cumulée de 512 Kio.");
                examples.add(scenario);
            }
        } catch (RuntimeException error) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("La bibliothèque d’exemples n’est pas valide : " + error.getMessage(), error));
        }
        JsonObject body = new JsonObject();
        body.addProperty("prompt", prompt.strip());
        body.add("template", template);
        body.add("examples", examples);
        HttpRequest request = HttpRequest.newBuilder(config.baseUri().resolve("/api/scenario/generate"))
                .timeout(config.requestTimeout()).header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        return exchange(request, HttpRagClient::scenarioJson);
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
            if (response.statusCode() != 200)
                throw httpFailure(response.statusCode(), request.uri().getPath(), response.body());
            try {
                if (response.body().length() > 1_048_576) throw new IllegalArgumentException();
                JsonElement element = JSON.fromJson(response.body(), JsonElement.class);
                if (element == null || !element.isJsonObject()) throw new IllegalArgumentException();
                return parser.apply(element.getAsJsonObject());
            } catch (RuntimeException error) {
                throw new RagException(Failure.INVALID_RESPONSE,
                        "Réponse IA invalide ou incomplète. Vérifiez que l'URL correspond au backend local ORSEC.", 200);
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

    private static RagException httpFailure(int status, String path, String responseBody) {
        boolean scenario = path.equals("/api/scenario/generate");
        String message = switch (status) {
            case 400, 422 -> scenario
                    ? "L'API locale a refusé la demande. Vérifiez la description, le modèle de départ et les exemples."
                    : "Question ou région refusée par l'API IA. Vérifiez la saisie et la région configurée.";
            case 401, 403 -> "Accès à l'API IA refusé. Vérifiez la configuration du service.";
            case 404 -> "Endpoint IA absent. Vérifiez que le backend expose /api/ask et /api/scenario/generate.";
            case 429 -> "Le service IA est occupé. Réessayez plus tard.";
            case 502 -> scenario
                    ? "Le modèle local n'a pas renvoyé un scénario JSON utilisable."
                    : "Le service documentaire n'a pas pu produire une réponse exploitable.";
            case 503 -> scenario
                    ? "Génération IA locale indisponible : vérifiez Ollama et le modèle installé. Aucun scénario de remplacement n'a été créé."
                    : "RAG indisponible : vérifiez Ollama, le modèle installé et Qdrant. Aucune réponse de remplacement n'a été générée.";
            default -> "Erreur du service IA. Vérifiez le backend avant de réessayer.";
        };
        String detail = (scenario && (status == 422 || status == 502 || status == 503)) ? apiDetail(responseBody) : "";
        if (!detail.isBlank()) message += " Détail du backend : " + detail;
        return new RagException(Failure.HTTP, message + " (HTTP " + status + ")", status);
    }

    /** Extracts only FastAPI's `detail` field; never echoes the complete response or submitted example data. */
    private static String apiDetail(String responseBody) {
        if (responseBody == null || responseBody.isBlank() || responseBody.length() > 65536) return "";
        try {
            JsonElement parsed = JSON.fromJson(responseBody, JsonElement.class);
            if (parsed == null || !parsed.isJsonObject()) return "";
            JsonElement detail = parsed.getAsJsonObject().get("detail");
            if (detail == null || detail.isJsonNull()) return "";
            String value;
            if (detail.isJsonPrimitive() && detail.getAsJsonPrimitive().isString()) {
                value = detail.getAsString();
            } else if (detail.isJsonArray()) {
                List<String> issues = new ArrayList<>();
                for (JsonElement item : detail.getAsJsonArray()) {
                    if (!item.isJsonObject()) continue;
                    JsonObject issue = item.getAsJsonObject();
                    String description = issue.has("msg") && issue.get("msg").isJsonPrimitive()
                            ? issue.get("msg").getAsString() : "";
                    List<String> location = new ArrayList<>();
                    if (issue.has("loc") && issue.get("loc").isJsonArray()) {
                        for (JsonElement part : issue.getAsJsonArray("loc")) {
                            if (part.isJsonPrimitive() && !part.getAsString().equals("body"))
                                location.add(part.getAsString());
                        }
                    }
                    if (!description.isBlank()) {
                        String path = String.join(".", location);
                        issues.add(path.isBlank() ? description : path + ": " + description);
                    }
                    if (issues.size() == 2) break;
                }
                value = String.join("; ", issues);
            } else {
                return "";
            }
            value = value.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ').strip();
            return value.length() <= 240 ? value : value.substring(0, 240) + "…";
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String scenarioJson(JsonObject root) {
        JsonElement value = root.get("scenario");
        if (value == null || !value.isJsonObject()) throw new IllegalArgumentException();
        String json = value.getAsJsonObject().toString();
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_SCENARIO_BYTES) throw new IllegalArgumentException();
        return json;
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
