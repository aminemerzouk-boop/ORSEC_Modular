package dz.orsec.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.*;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.util.*;
import java.util.concurrent.*;

/** Shared ORSEC HTTPS service. Every operational endpoint requires an individual-account session. */
public final class ServerHost {
    private static final int MAX_JSON_BYTES = 256 * 1024;
    private static final int MAX_OPERATION_BYTES = 150_000;
    private static final int MAX_MEDIA_BYTES = MediaArchive.MAX_UPLOAD_BYTES;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private HttpsServer http;
    private ExecutorService executor;
    private final Path stateFile;
    private final Path serverDirectory;
    private final ServerEngine engine;
    private final AccountService accounts;
    private final MediaArchive media;
    private TlsSupport.ServerIdentity tlsIdentity;
    private Discovery.Responder discovery;

    public ServerHost(Path data) {
        stateFile = Objects.requireNonNull(data, "data").toAbsolutePath();
        serverDirectory = stateFile.getParent();
        if (serverDirectory == null) throw new IllegalArgumentException("Le chemin du service ORSEC doit avoir un dossier parent.");
        try { Files.createDirectories(serverDirectory); restrictPrivateDirectory(serverDirectory); }
        catch (IOException error) { throw new IllegalStateException("Dossier de données du service ORSEC indisponible.", error); }
        boolean seedSimulationAccounts = Boolean.getBoolean("orsec.demo.seedModuleAccounts");
        if (seedSimulationAccounts && !AppPaths.fire()) {
            throw new IllegalStateException("Les comptes prédéfinis sont réservés au profil de simulation isolé.");
        }
        engine = new ServerEngine(stateFile);
        accounts = new AccountService(serverDirectory, seedSimulationAccounts);
        media = new MediaArchive(serverDirectory.resolve("media"));
    }

    /**
     * Legacy signature retained only to fail closed for old launchers/tests. The
     * shared demo key is ignored; no endpoint accepts it as authentication.
     */
    @Deprecated
    public ServerHost(Path data, String ignoredSharedKey) {
        this(data);
    }

    public boolean running() { return http != null; }
    public String fingerprint() { return tlsIdentity == null ? "" : tlsIdentity.fingerprint(); }
    public boolean bootstrapRequired() { return accounts.bootstrapRequired(); }
    public AccountService accountService() { return accounts; }
    public ServerEngine engine() { return engine; }

    public synchronized void start(int port) throws IOException {
        if (http != null) return;
        tlsIdentity = TlsSupport.loadOrCreate(serverDirectory.resolve("tls"));
        HttpsServer next = HttpsServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        SSLContext context = tlsIdentity.context();
        next.setHttpsConfigurator(new HttpsConfigurator(context) {
            @Override public void configure(HttpsParameters parameters) {
                SSLParameters ssl = context.getDefaultSSLParameters();
                ssl.setProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
                parameters.setSSLParameters(ssl);
            }
        });
        next.createContext("/api/bootstrap/status", this::bootstrapStatus);
        next.createContext("/api/bootstrap", this::bootstrap);
        next.createContext("/api/login", this::login);
        next.createContext("/api/logout", this::logout);
        next.createContext("/api/health", this::health);
        next.createContext("/api/snapshot", this::snapshot);
        next.createContext("/api/apply", this::apply);
        next.createContext("/api/reset", this::reset);
        next.createContext("/api/exercise", this::exercise);
        next.createContext("/api/accounts", this::accountManagement);
        next.createContext("/api/audit", this::securityAudit);
        next.createContext("/api/media/audit", this::mediaAudit);
        next.createContext("/api/media/upload", this::uploadMedia);
        next.createContext("/api/media/", this::mediaItem);
        next.createContext("/api/media", this::mediaList);
        executor = Executors.newFixedThreadPool(12, task -> {
            Thread thread = new Thread(task, "orsec-shared-https");
            thread.setDaemon(true);
            return thread;
        });
        next.setExecutor(executor);
        next.start();
        http = next;
        try { discovery = new Discovery.Responder(port); discovery.start(); }
        catch (Exception ignored) { discovery = null; }
    }

    private void bootstrapStatus(HttpExchange exchange) throws IOException {
        if (!method(exchange, "GET")) return;
        json(exchange, 200, Map.of("required", accounts.bootstrapRequired()));
    }

    private void bootstrap(HttpExchange exchange) throws IOException {
        if (!method(exchange, "POST")) return;
        try {
            JsonObject request = parseJson(exchange, 16_384);
            String username = string(request, "username");
            String displayName = string(request, "displayName");
            char[] password = string(request, "password").toCharArray();
            try {
                AccountSession session = accounts.bootstrap(username, displayName, password, remote(exchange));
                json(exchange, 201, session);
            } finally { Arrays.fill(password, '\0'); }
        } catch (AccountService.AuthFailure error) { jsonError(exchange, error.status(), error.getMessage()); }
        catch (Exception error) { jsonError(exchange, 400, safeMessage(error)); }
    }

    private void login(HttpExchange exchange) throws IOException {
        if (!method(exchange, "POST")) return;
        try {
            JsonObject request = parseJson(exchange, 16_384);
            char[] password = string(request, "password").toCharArray();
            try {
                AccountSession session = accounts.authenticate(string(request, "username"), password, remote(exchange));
                json(exchange, 200, session);
            } finally { Arrays.fill(password, '\0'); }
        } catch (AccountService.AuthFailure error) { jsonError(exchange, error.status(), error.getMessage()); }
        catch (Exception error) { jsonError(exchange, 400, "Demande de connexion invalide."); }
    }

    private void logout(HttpExchange exchange) throws IOException {
        if (!method(exchange, "POST")) return;
        accounts.logout(bearer(exchange), remote(exchange));
        json(exchange, 200, Map.of("ok", true));
    }

    private void health(HttpExchange exchange) throws IOException {
        if (!method(exchange, "GET")) return;
        json(exchange, 200, Map.of("service", "ORSEC", "tls", true,
            "bootstrapRequired", accounts.bootstrapRequired()));
    }

    private void snapshot(HttpExchange exchange) throws IOException {
        if (!method(exchange, "GET")) return;
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        State visible = engine.snapshotWithExerciseProgress();
        State filtered = PermissionPolicy.filterSnapshot(actor, visible);
        PermissionPolicy.redactVictimDetails(actor, filtered);
        if (PermissionPolicy.canReadVictims(actor) && filtered.byKind("PATIENT").size() > 0) {
            accounts.recordAuditRead(actor, "VICTIM_DATA_READ", remote(exchange));
        }
        answer(exchange, 200, Codec.state(filtered));
    }

    private void apply(HttpExchange exchange) throws IOException {
        if (!method(exchange, "POST")) return;
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        byte[] body;
        try { body = readLimited(exchange, MAX_OPERATION_BYTES); }
        catch (IOException e) { binary(exchange, 413, Codec.result(new Result("INVALID", "Opération trop volumineuse", 0, 0))); return; }
        try {
            Operation operation = Codec.operation(body);
            String requestedModule = ModuleCatalog.canonicalCode(operation.module);
            if (requestedModule == null || !requestedModule.equals(actor.activeModule())
                || !requestedModule.equals(operation.actor)
                || !ModuleCatalog.canOpenModule(actor, requestedModule)) {
                binary(exchange, 200, Codec.result(new Result("FORBIDDEN", "Module de l’opération incohérent ou non affecté", 0, 0)));
                return;
            }
            operation.module = requestedModule;
            operation.actor = actor.domainActor().name();
            String run = Exercise.run(engine.snapshot());
            if (!run.equals(Objects.toString(exchange.getRequestHeaders().getFirst("X-ORSEC-RUN"), ""))) {
                binary(exchange, 409, Codec.result(new Result("CONFLICT", "Exercice différent; synchronisez", engine.snapshot().revision, 0)));
                return;
            }
            Result result = engine.applyAuthenticated(operation, actor);
            if ("FORBIDDEN".equals(result.code)) accounts.recordAuditRead(actor, "ACCESS_DENIED_OPERATION", "DENIED", remote(exchange));
            binary(exchange, 200, Codec.result(result));
        } catch (Exception error) {
            binary(exchange, 400, Codec.result(new Result("INVALID", safeMessage(error), 0, 0)));
        }
    }

    private void reset(HttpExchange exchange) throws IOException {
        if (!method(exchange, "POST")) return;
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        if (!actor.activeModule().equals(ModuleCatalog.GENERAL_SECRETARIAT)
            || actor.profile() != SecurityProfile.ADMINISTRATEUR || !AppPaths.fire()) {
            jsonError(exchange, 403, "La réinitialisation est réservée à l’administrateur du service en mode démonstration.");
            return;
        }
        if (Exercise.current(engine.snapshot()) != null) { jsonError(exchange, 409, "Utilisez la simulation pour recommencer un scénario."); return; }
        engine.reset();
        json(exchange, 200, Map.of("ok", true));
    }

    private void exercise(HttpExchange exchange) throws IOException {
        if (!method(exchange, "POST")) return;
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        if (!actor.activeModule().equals(ModuleCatalog.EXPERTISE)
            || actor.profile() != SecurityProfile.ADMINISTRATEUR || !AppPaths.fire()) {
            jsonError(exchange, 403, "Commande de simulation réservée à l’administrateur du module Expertise et bilan en mode démonstration.");
            return;
        }
        Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
        String action=query.getOrDefault("action", "");
        String expectedRun = Objects.toString(exchange.getRequestHeaders().getFirst("X-ORSEC-RUN"), "");
        String scenario=query.getOrDefault("scenario", "");
        if(action.equals("start-json")){
            try { scenario=new String(readLimited(exchange,SimulationScenario.MAX_JSON_BYTES),StandardCharsets.UTF_8); }
            catch(IOException tooLarge){jsonError(exchange,413,"Le fichier de scénario dépasse la limite de taille autorisée.");return;}
        }
        Result result = engine.exercise(action,scenario,expectedRun);
        binary(exchange, result.code.equals("OK") ? 200 : 409, Codec.result(result));
    }

    private void accountManagement(HttpExchange exchange) throws IOException {
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        if (!requireModuleContext(exchange, actor, ModuleCatalog.GENERAL_SECRETARIAT,
            "La gestion des comptes est réservée au module Secrétariat général.")) return;
        String path = exchange.getRequestURI().getPath();
        try {
            if (path.equals("/api/accounts") || path.equals("/api/accounts/")) {
                if (!actor.activeModule().equals(ModuleCatalog.GENERAL_SECRETARIAT)) {
                    jsonError(exchange, 403, "La gestion des comptes est réservée au module Secrétariat général."); return;
                }
                if (exchange.getRequestMethod().equals("GET")) {
                    List<AccountService.AccountSummary> rows = accounts.listAccounts(actor);
                    accounts.recordAuditReadStrict(actor, "ACCOUNT_DIRECTORY_READ", remote(exchange));
                    json(exchange, 200, rows);
                } else if (exchange.getRequestMethod().equals("POST")) {
                    JsonObject body = parseJson(exchange, MAX_JSON_BYTES);
                    AccountService.ProvisionRequest request = GSON.fromJson(body, AccountService.ProvisionRequest.class);
                    validatePersonnelLink(request);
                    json(exchange, 201, accounts.createAccount(actor, request, remote(exchange)));
                } else methodNotAllowed(exchange);
                return;
            }
            if (path.equals("/api/accounts/personnel")) {
                if (!exchange.getRequestMethod().equals("GET")) { methodNotAllowed(exchange); return; }
                if (!actor.activeModule().equals(ModuleCatalog.GENERAL_SECRETARIAT)) {
                    jsonError(exchange, 403, "La gestion des comptes est réservée au module Secrétariat général."); return;
                }
                String module = query(exchange.getRequestURI().getRawQuery()).getOrDefault("module", "");
                json(exchange, 200, accounts.listPersonnel(actor, engine.snapshot(), module, remote(exchange)));
                return;
            }
            if (path.startsWith("/api/accounts/")) {
                String id = path.substring("/api/accounts/".length());
                if (!id.matches("[A-Fa-f0-9-]{36}")) { jsonError(exchange, 400, "Identifiant de compte invalide."); return; }
                if (!exchange.getRequestMethod().equals("PUT")) { methodNotAllowed(exchange); return; }
                JsonObject body = parseJson(exchange, MAX_JSON_BYTES);
                AccountService.ProvisionRequest request = GSON.fromJson(body, AccountService.ProvisionRequest.class);
                validatePersonnelLink(request);
                json(exchange, 200, accounts.updateAccount(actor, id, request, remote(exchange)));
                return;
            }
            jsonError(exchange, 404, "Ressource introuvable.");
        } catch (AccountService.AuthFailure error) {
            if (error.status() == 403) accounts.recordAuditRead(actor, "ACCOUNT_ADMIN_DENIED", "DENIED", remote(exchange));
            jsonError(exchange, error.status(), error.getMessage());
        } catch (Exception error) { jsonError(exchange, 400, safeMessage(error)); }
    }

    private void securityAudit(HttpExchange exchange) throws IOException {
        if (!method(exchange, "GET")) return;
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        if (!requireModuleContext(exchange, actor, ModuleCatalog.EXPERTISE,
            "La consultation de l’audit est réservée au module Expertise et bilan.")) return;
        try {
            List<AccountService.AuditEvent> rows = accounts.readAudit(actor);
            accounts.recordAuditReadStrict(actor, "SECURITY_AUDIT_READ", remote(exchange));
            json(exchange, 200, rows);
        } catch (AccountService.AuthFailure error) {
            if (error.status() == 403) accounts.recordAuditRead(actor, "SECURITY_AUDIT_DENIED", "DENIED", remote(exchange));
            jsonError(exchange, error.status(), error.getMessage());
        }
    }

    private void mediaList(HttpExchange exchange) throws IOException {
        if (!method(exchange, "GET")) return;
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        if (!requireModuleContext(exchange, actor, ModuleCatalog.PUBLIC_INFORMATION,
            "L’archive incident est réservée au module Information du public.")) return;
        Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
        try { json(exchange, 200, media.list(query.get("incident"), engine.snapshot(), actor)); }
        catch (SecurityException error) { jsonError(exchange, 403, error.getMessage()); }
        catch (Exception error) { jsonError(exchange, 400, safeMessage(error)); }
    }

    private void mediaAudit(HttpExchange exchange) throws IOException {
        if (!method(exchange, "GET")) return;
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        if (!requireModuleContext(exchange, actor, ModuleCatalog.EXPERTISE,
            "L’audit média est réservé au module Expertise et bilan.")) return;
        try {
            List<MediaArchive.AuditEvent> rows = media.audit(actor);
            accounts.recordAuditReadStrict(actor, "MEDIA_AUDIT_READ", remote(exchange));
            json(exchange, 200, rows);
        } catch (SecurityException error) {
            accounts.recordAuditRead(actor, "MEDIA_AUDIT_DENIED", "DENIED", remote(exchange));
            jsonError(exchange, 403, error.getMessage());
        } catch (AccountService.AuthFailure error) { jsonError(exchange, error.status(), error.getMessage()); }
    }

    private void uploadMedia(HttpExchange exchange) throws IOException {
        if (!method(exchange, "POST")) return;
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        if (!requireModuleContext(exchange, actor, ModuleCatalog.PUBLIC_INFORMATION,
            "L’archive incident est réservée au module Information du public.")) return;
        byte[] body;
        try { body = readLimited(exchange, MAX_MEDIA_BYTES); }
        catch (IOException e) { jsonError(exchange, 413, "Image supérieure à la limite de 5 Mo."); return; }
        String incident = exchange.getRequestHeaders().getFirst("X-ORSEC-INCIDENT");
        String filename = decodeHeader(exchange.getRequestHeaders().getFirst("X-ORSEC-FILENAME"));
        String digest = exchange.getRequestHeaders().getFirst("X-ORSEC-SHA256");
        String uploadId = exchange.getRequestHeaders().getFirst("X-ORSEC-MEDIA-OPID");
        String contentType = Objects.toString(exchange.getRequestHeaders().getFirst("Content-Type"), "").split(";", 2)[0].trim();
        try { json(exchange, 201, media.upload(incident, filename, contentType, digest, uploadId, body, engine.snapshot(), actor)); }
        catch (SecurityException error) { jsonError(exchange, 403, error.getMessage()); }
        catch (IllegalArgumentException error) { jsonError(exchange, 400, safeMessage(error)); }
        catch (Exception error) { jsonError(exchange, 503, safeMessage(error)); }
    }

    private void mediaItem(HttpExchange exchange) throws IOException {
        AccountSession actor = authenticate(exchange);
        if (actor == null) return;
        if (!requireModuleContext(exchange, actor, ModuleCatalog.PUBLIC_INFORMATION,
            "L’archive incident est réservée au module Information du public.")) return;
        String path = exchange.getRequestURI().getPath();
        if (!path.startsWith("/api/media/") || path.equals("/api/media/upload")) { jsonError(exchange, 404, "Ressource média introuvable."); return; }
        String id = path.substring("/api/media/".length());
        if (!id.matches("[A-Fa-f0-9-]{36}")) { jsonError(exchange, 400, "Identifiant média invalide."); return; }
        if (!method(exchange, "GET")) return;
        try {
            byte[] content = media.read(id, engine.snapshot(), actor);
            String type = media.listForId(id).mediaType();
            exchange.getResponseHeaders().set("Content-Type", type);
            answer(exchange, 200, content);
        } catch (SecurityException error) { jsonError(exchange, 403, error.getMessage()); }
        catch (NoSuchElementException error) { jsonError(exchange, 404, "Média introuvable."); }
        catch (Exception error) { jsonError(exchange, 503, safeMessage(error)); }
    }

    private void validatePersonnelLink(AccountService.ProvisionRequest request) {
        if (request == null || request.profile() != SecurityProfile.OPERATEUR
            || request.personnelId() == null || request.personnelId().isBlank()) return;
        Record person = engine.snapshot().get(request.personnelId().trim());
        String personModule = person == null ? "" : ModuleCatalog.moduleOwner(person.owner);
        if (person == null || !person.kind.equals("PERSON")
            || !Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH).contains(personModule)
            || request.modules() == null || !request.modules().contains(personModule)) {
            throw new AccountService.AuthFailure(400, "Sélectionnez une fiche personnel existante dans un module affecté au compte.");
        }
    }

    private static boolean requireModuleContext(HttpExchange exchange, AccountSession actor,
                                                String expectedModule, String message) throws IOException {
        if (actor != null && expectedModule.equals(actor.activeModule())) return true;
        jsonError(exchange, 403, message);
        return false;
    }

    private AccountSession authenticate(HttpExchange exchange) throws IOException {
        try {
            AccountSession session = accounts.resolve(bearer(exchange));
            String requested = ModuleCatalog.canonicalCode(exchange.getRequestHeaders().getFirst("X-ORSEC-MODULE"));
            if (requested == null || !ModuleCatalog.canOpenModule(session, requested)) {
                jsonError(exchange, 403, "Module non affecté au compte.");
                return null;
            }
            return session.withModuleContext(requested);
        } catch (AccountService.AuthFailure error) { jsonError(exchange, error.status(), error.getMessage()); return null; }
    }

    private static String bearer(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) return "";
        return header.substring(7).trim();
    }

    private static boolean method(HttpExchange exchange, String expected) throws IOException {
        if (exchange.getRequestMethod().equals(expected)) return true;
        methodNotAllowed(exchange);
        return false;
    }

    private static void methodNotAllowed(HttpExchange exchange) throws IOException { jsonError(exchange, 405, "Méthode HTTP non autorisée."); }

    private static JsonObject parseJson(HttpExchange exchange, int limit) throws IOException {
        byte[] bytes = readLimited(exchange, limit);
        try {
            String body = new String(bytes, StandardCharsets.UTF_8);
            if (body.isBlank()) throw new IllegalArgumentException("Corps JSON requis.");
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (RuntimeException e) { throw new IOException("Demande JSON invalide.", e); }
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
    }

    private static byte[] readLimited(HttpExchange exchange, int limit) throws IOException {
        try (InputStream input = exchange.getRequestBody(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int read; int total = 0;
            while ((read = input.read(buffer)) >= 0) {
                total += read;
                if (total > limit) throw new IOException("Payload limit exceeded.");
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> result = new HashMap<>();
        if (raw == null || raw.isBlank()) return result;
        for (String part : raw.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2) result.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8), URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
        }
        return result;
    }

    private static String decodeHeader(String value) {
        if (value == null) return "";
        try { return URLDecoder.decode(value, StandardCharsets.UTF_8); }
        catch (IllegalArgumentException e) { return value; }
    }

    private static InetAddress remote(HttpExchange exchange) {
        return exchange.getRemoteAddress() == null ? null : exchange.getRemoteAddress().getAddress();
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) return "Demande refusée.";
        return message.length() > 300 ? message.substring(0, 300) : message;
    }

    private static void jsonError(HttpExchange exchange, int status, String detail) throws IOException {
        json(exchange, status, Map.of("detail", Objects.toString(detail, "Demande refusée.")));
    }

    private static void json(HttpExchange exchange, int status, Object value) throws IOException {
        answer(exchange, status, GSON.toJson(value).getBytes(StandardCharsets.UTF_8), "application/json; charset=utf-8");
    }

    private static void binary(HttpExchange exchange, int status, byte[] bytes) throws IOException {
        answer(exchange, status, bytes, "application/octet-stream");
    }

    private static void answer(HttpExchange exchange, int status, byte[] bytes) throws IOException {
        answer(exchange, status, bytes, "application/octet-stream");
    }

    private static void answer(HttpExchange exchange, int status, byte[] bytes, String contentType) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) { output.write(bytes); }
    }

    private static void restrictPrivateDirectory(Path directory) {
        try { Files.setPosixFilePermissions(directory, EnumSet.of(PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* Windows inherits from the protected user profile. */ }
    }

    public synchronized void stop() {
        if (discovery != null) { discovery.close(); discovery = null; }
        if (http != null) { http.stop(0); http = null; }
        if (executor != null) { executor.shutdownNow(); executor = null; }
    }
}
