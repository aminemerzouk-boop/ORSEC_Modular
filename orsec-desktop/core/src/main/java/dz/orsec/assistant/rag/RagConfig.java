package dz.orsec.assistant.rag;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/** Local-only configuration. Remote deployment stays disabled until secured and verified. */
public record RagConfig(URI baseUri, Duration connectTimeout, Duration requestTimeout,
                        Duration healthTimeout, String region) {
    public RagConfig {
        if (baseUri == null || baseUri.getHost() == null)
            throw new IllegalArgumentException("URL racine de l'API IA invalide.");
        String host = baseUri.getHost().toLowerCase(Locale.ROOT);
        if (!host.equals("localhost") && !host.equals("127.0.0.1") && !host.equals("[::1]") && !host.equals("::1"))
            throw new IllegalArgumentException("Accès IA distant désactivé : utilisez localhost ou une adresse de boucle locale.");
        String scheme = baseUri.getScheme();
        if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || baseUri.getUserInfo() != null || baseUri.getQuery() != null || baseUri.getFragment() != null
                || !(baseUri.getPath().isEmpty() || baseUri.getPath().equals("/"))
                || baseUri.getPort() == 0 || baseUri.getPort() > 65535)
            throw new IllegalArgumentException("Indiquez l'URL racine de l'API, sans chemin, identifiants ni paramètres.");
        for (Duration value : new Duration[]{connectTimeout, requestTimeout, healthTimeout})
            if (value == null || value.isNegative() || value.isZero() || value.compareTo(Duration.ofHours(1)) > 0)
                throw new IllegalArgumentException("Les délais IA doivent être positifs et ne pas dépasser 3600 secondes.");
        if (region == null || region.isBlank()) throw new IllegalArgumentException("Région IA manquante.");
        region = region.strip();
    }

    public static RagConfig load() { return load(System.getProperties(), System.getenv()); }

    /** Precedence: system property, environment, ai.properties, built-in local defaults. */
    public static RagConfig load(Properties system, Map<String, String> environment) {
        Path file = Path.of(system.getProperty("orsec.ai.config", "ai.properties"));
        Properties local = new Properties();
        if (Files.exists(file)) {
            try (var input = Files.newBufferedReader(file, java.nio.charset.StandardCharsets.UTF_8)) { local.load(input); }
            catch (IOException e) { throw new IllegalArgumentException("Impossible de lire la configuration IA.", e); }
        } else if (system.containsKey("orsec.ai.config")) {
            throw new IllegalArgumentException("Le fichier de configuration IA indiqué est absent.");
        }
        try {
            return new RagConfig(URI.create(value(system, environment, local, "url", "ORSEC_AI_RAG_URL", "api.url", "http://127.0.0.1:8001")),
                    seconds(value(system, environment, local, "connectTimeoutSeconds", "ORSEC_AI_CONNECT_TIMEOUT_SECONDS", "connect.timeout.seconds", "3")),
                    seconds(value(system, environment, local, "requestTimeoutSeconds", "ORSEC_AI_REQUEST_TIMEOUT_SECONDS", "request.timeout.seconds", "600")),
                    seconds(value(system, environment, local, "healthTimeoutSeconds", "ORSEC_AI_HEALTH_TIMEOUT_SECONDS", "health.timeout.seconds", "20")),
                    value(system, environment, local, "region", "ORSEC_AI_REGION", "region", "tichy"));
        } catch (NumberFormatException e) { throw new IllegalArgumentException("Un délai IA n'est pas un entier valide.", e); }
    }

    private static Duration seconds(String value) { return Duration.ofSeconds(Long.parseLong(value)); }

    private static String value(Properties system, Map<String, String> env, Properties local,
                                String key, String variable, String fileKey, String fallback) {
        for (String value : new String[]{system.getProperty("orsec.ai.rag." + key), env.get(variable), local.getProperty(fileKey), fallback})
            if (value != null && !value.isBlank()) return value.strip();
        return fallback;
    }
}
