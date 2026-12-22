package dz.orsec.core;

import java.io.Console;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/** One-time, loopback-only first-administrator bootstrap for headless deployments. */
public final class OrsecBootstrapMain {
    private static final String HOST = "127.0.0.1";
    private static final int PORT = 4178;

    private OrsecBootstrapMain() { }

    public static void main(String[] args) {
        if (args.length != 0) {
            System.err.println("Usage: run this bootstrap interactively; do not pass credentials as arguments.");
            System.exit(2);
            return;
        }
        Console console = System.console();
        if (console == null) {
            System.err.println("An interactive terminal is required; no credentials were requested or sent.");
            System.exit(2);
            return;
        }
        try {
            bootstrap(console);
        } catch (Exception error) {
            String detail = Objects.toString(error.getMessage(), error.getClass().getSimpleName());
            System.err.println("ORSEC first-administrator bootstrap failed: " + detail);
            System.exit(1);
        }
    }

    private static void bootstrap(Console console) throws IOException {
        String actual = ClientService.inspectFingerprint(HOST, PORT);
        console.printf("ORSEC TLS SHA-256 observed on container loopback: %s%n", actual);
        String trusted = console.readLine("Enter the fingerprint verified through a separate trusted channel: ");
        if (!sameFingerprint(actual, trusted)) {
            throw new IllegalStateException("Fingerprint mismatch; no credentials were transmitted.");
        }
        if (!ClientService.bootstrapRequired(HOST, PORT, actual)) {
            throw new IllegalStateException("Account initialization is already complete; no account was created.");
        }

        String username = Objects.toString(console.readLine("Initial administrator username: "), "").trim();
        String displayName = Objects.toString(console.readLine("Display name: "), "").trim();
        if (!username.matches("(?i)[a-z0-9][a-z0-9._@-]{2,63}")) {
            throw new IllegalArgumentException("Username must be 3–64 characters and begin with a letter or digit.");
        }
        if (displayName.isBlank() || displayName.length() > 120) {
            throw new IllegalArgumentException("Display name must contain 1–120 characters.");
        }

        char[] password = console.readPassword("New administrator password (12–256 characters): ");
        char[] confirmation = console.readPassword("Repeat password: ");
        try {
            if (password == null || confirmation == null) throw new IllegalArgumentException("Password input ended.");
            if (password.length < 12 || password.length > 256) {
                throw new IllegalArgumentException("Password must contain 12–256 characters.");
            }
            if (containsControl(password)) throw new IllegalArgumentException("Password contains a control character.");
            if (!Arrays.equals(password, confirmation)) throw new IllegalArgumentException("Passwords do not match.");

            AccountSession session = ClientService.bootstrap(HOST, PORT, actual, username, displayName, password);
            boolean revoked = revokeBootstrapSession(session.token, actual);
            session.token = "";
            if (revoked) {
                console.printf("Initial administrator created; the temporary bootstrap session was revoked.%n");
            } else {
                console.printf("Initial administrator created. The temporary session could not be revoked; it expires automatically.%n");
            }
        } finally {
            if (password != null) Arrays.fill(password, '\0');
            if (confirmation != null) Arrays.fill(confirmation, '\0');
        }
    }

    private static boolean revokeBootstrapSession(String token, String fingerprint) {
        if (token == null || token.isBlank()) return false;
        try {
            HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .sslContext(TlsSupport.pinnedClientContext(fingerprint))
                .sslParameters(TlsSupport.pinnedClientParameters())
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://127.0.0.1:4178/api/logout"))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            return response.statusCode() == 200;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean sameFingerprint(String actual, String expected) {
        String left = compactFingerprint(actual);
        String right = compactFingerprint(expected);
        return left != null && right != null
            && MessageDigest.isEqual(left.getBytes(StandardCharsets.US_ASCII), right.getBytes(StandardCharsets.US_ASCII));
    }

    private static String compactFingerprint(String value) {
        String compact = Objects.toString(value, "").replace(":", "").replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        return compact.matches("[0-9A-F]{64}") ? compact : null;
    }

    private static boolean containsControl(char[] value) {
        for (char character : value) if (Character.isISOControl(character)) return true;
        return false;
    }
}
