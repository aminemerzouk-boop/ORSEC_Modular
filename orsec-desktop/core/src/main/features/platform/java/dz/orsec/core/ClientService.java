package dz.orsec.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;

import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Per-account offline queue and TLS-pinned synchronizer. Offline use never creates a new login. */
public final class ClientService {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final int PORT = 4178;

    private final Role role;
    private final String moduleCode;
    private final AccountSession account;
    private final Path accountDirectory;
    private final HttpClient http;
    private final MediaArchiveClient mediaArchive;
    private Path dbFile;
    private String cutApplied = "";
    private final Object syncLock = new Object();
    private State remote = new State(), local = new State();
    private final List<Operation> pending = new ArrayList<>();
    private final Set<String> inFlight = new HashSet<>();
    private final List<String> conflicts = new ArrayList<>();
    private String host = "127.0.0.1", pinnedFingerprint = "";
    private volatile String last = "Non synchronisé";
    private volatile boolean forcedOffline = false, connected = false, authenticationRequired = false;
    private volatile boolean closed = false;
    private final AtomicBoolean logoutStarted = new AtomicBoolean();
    private final boolean localOnly;

    /** Production constructor: a standalone module may use only its own assignment and cache. */
    public ClientService(AccountSession account, String moduleCode, String host, String fingerprint) throws IOException {
        AccountSession validated = validateSession(account);
        String canonical = ModuleCatalog.canonicalCode(moduleCode);
        if (canonical == null || !ModuleCatalog.canOpenModule(validated, canonical)) {
            throw new IOException("Compte non affecté au module demandé.");
        }
        this.moduleCode = canonical;
        this.account = validated.withModuleContext(canonical);
        this.role = ModuleCatalog.executionContext(canonical);
        this.localOnly = false;
        this.host = TlsPinStore.normalizeHost(host);
        this.pinnedFingerprint = TlsSupport.normalizeFingerprint(fingerprint);
        accountDirectory = AppPaths.data().resolve("accounts").resolve(this.account.accountId());
        Files.createDirectories(accountDirectory);
        restrictPrivateDirectory(accountDirectory);
        dbFile = accountDirectory.resolve(this.moduleCode + ".sqlite");
        migrateLegacyCache(role);
        http = pinnedHttp(this.host, PORT, pinnedFingerprint);
        mediaArchive = new MediaArchiveClient(accountDirectory, this.host, PORT, pinnedFingerprint,
            this.account.token(), this.moduleCode, this::authenticationRejected);
        resolveExerciseFile();
        load();
        forcedOffline = Files.exists(offlineFile()) || account != null && Files.exists(legacyRoleOfflineFile());
        if (forcedOffline) last = "Hors ligne · session déjà authentifiée · cache du module conservé";
    }

    /** Local-only adapter retained for domain/UI fixtures; it can never contact the shared service. */
    @Deprecated
    public ClientService(Role role) {
        this.account = null;
        this.role = Objects.requireNonNull(role, "role");
        this.moduleCode = ModuleCatalog.legacyModuleFor(role);
        this.localOnly = true;
        this.host = "127.0.0.1";
        this.accountDirectory = AppPaths.data().resolve("local-fixtures").resolve(role.name().toLowerCase(Locale.ROOT));
        this.dbFile = accountDirectory.resolve(moduleCode + ".sqlite");
        this.http = null;
        this.mediaArchive = null;
        try { Files.createDirectories(accountDirectory); restrictPrivateDirectory(accountDirectory); resolveExerciseFile(); load(); }
        catch (Exception e) { throw new IllegalStateException("Cache locale indisponible.", e); }
        forcedOffline = Files.exists(offlineFile());
        last = "Local uniquement · aucune authentification réseau";
    }

    public static String inspectFingerprint(String host, int port) throws IOException {
        return TlsSupport.inspectFingerprint(host, port, Duration.ofSeconds(4));
    }

    public static boolean bootstrapRequired(String host, int port, String fingerprint) throws IOException {
        JsonObject response = sendPublic(host, port, fingerprint, "GET", "/api/bootstrap/status", null);
        return response.has("required") && response.get("required").getAsBoolean();
    }

    public static AccountSession bootstrap(String host, int port, String fingerprint,
                                           String username, String displayName, char[] password) throws IOException {
        Objects.requireNonNull(password, "password");
        try {
            Map<String, String> payload = Map.of("username", username, "displayName", displayName,
                "password", new String(password));
            JsonObject response = sendPublic(host, port, fingerprint, "POST", "/api/bootstrap", payload);
            return GSON.fromJson(response, AccountSession.class);
        } finally { Arrays.fill(password, '\0'); }
    }

    public static AccountSession login(String host, int port, String fingerprint,
                                       String username, char[] password) throws IOException {
        Objects.requireNonNull(password, "password");
        try {
            Map<String, String> payload = Map.of("username", username, "password", new String(password));
            JsonObject response = sendPublic(host, port, fingerprint, "POST", "/api/login", payload);
            return GSON.fromJson(response, AccountSession.class);
        } finally { Arrays.fill(password, '\0'); }
    }

    private static JsonObject sendPublic(String host, int port, String fingerprint, String method,
                                         String path, Object body) throws IOException {
        try {
            String cleanHost = TlsPinStore.normalizeHost(host);
            HttpClient http = pinnedHttp(cleanHost, port, fingerprint);
            HttpRequest.Builder request = HttpRequest.newBuilder(endpoint(cleanHost, port, path))
                .timeout(Duration.ofSeconds(15));
            if (body == null) request.method(method, HttpRequest.BodyPublishers.noBody());
            else request.header("Content-Type", "application/json; charset=utf-8")
                .method(method, HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8));
            HttpResponse<byte[]> response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) throw responseException(response);
            return JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Connexion au service ORSEC interrompue.", e);
        } catch (RuntimeException e) {
            if (e instanceof IllegalArgumentException) throw new IOException("Réponse du service ORSEC invalide.", e);
            throw e;
        }
    }

    private static HttpClient pinnedHttp(String host, int port, String fingerprint) throws IOException {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .sslContext(TlsSupport.pinnedClientContext(fingerprint))
            .sslParameters(TlsSupport.pinnedClientParameters())
            .followRedirects(HttpClient.Redirect.NEVER)
            .version(HttpClient.Version.HTTP_1_1).build();
    }

    private static URI endpoint(String host, int port, String path) {
        String uriHost = host.contains(":") ? "[" + host + "]" : host;
        return URI.create("https://" + uriHost + ":" + port + path);
    }

    private static IOException responseException(HttpResponse<byte[]> response) {
        String detail = "Connexion refusée par le service ORSEC (HTTP " + response.statusCode() + ").";
        try {
            JsonObject body = JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (body.has("detail")) detail = body.get("detail").getAsString();
        } catch (RuntimeException ignored) { }
        return new IOException(detail);
    }

    private static AccountSession validateSession(AccountSession account) throws IOException {
        if (account == null || account.token() == null || account.token().length() < 32
            || account.token().length() > 256 || account.accountId() == null
            || !account.accountId().matches("[A-Fa-f0-9-]{36}") || account.username() == null
            || account.profile() == null || account.expiresAt() <= System.currentTimeMillis()
            || !ModuleCatalog.assignmentValid(account.profile(), account.modules())) {
            throw new IOException("Session invalide ou expirée; une connexion en ligne est requise.");
        }
        return account;
    }

    /** Internal adapter consumed by legacy domain validators; not an account role. */
    public Role role() { return role; }
    public String moduleCode() { return moduleCode; }
    public String moduleLabel() { return ModuleCatalog.label(moduleCode); }
    public Operation createOperation(Record record) {
        if (localOnly) return Operation.createLocalFixture(role, record);
        return Operation.create(moduleCode, record);
    }
    public Operation editOperation(Record record, int previousVersion) {
        if (localOnly) return Operation.editLocalFixture(role, record, previousVersion);
        return Operation.edit(moduleCode, record, previousVersion);
    }
    public AccountSession session() { return account; }
    public boolean localOnly() { return localOnly; }
    public boolean allowsLocalFixture(String kind) {
        return localOnly && ServerEngine.allowedForLocalFixture(role, kind);
    }
    public boolean forcedOffline() { return forcedOffline; }
    public boolean connected() { return connected; }
    public boolean authenticationRequired() { return authenticationRequired; }
    public synchronized boolean canAcceptOfflineWrites() {
        return account != null && !closed && !sessionExpired();
    }
    public synchronized boolean canQueueMedia(String incidentId) {
        return mediaArchive != null && canAcceptOfflineWrites()
            && PermissionPolicy.canUploadMedia(account, local.get(incidentId), local);
    }
    public MediaArchive.Metadata queueMedia(String incidentId, Path source) throws IOException {
        return queueMedia(incidentId, source, ignored -> { });
    }

    /** Image decoding and compression can be expensive; never hold the client monitor while doing them. */
    public MediaArchive.Metadata queueMedia(String incidentId, Path source, java.util.function.Consumer<String> progress) throws IOException {
        if (!canQueueMedia(incidentId)) throw new IOException("La session n’est plus autorisée à ajouter des photos à cet incident.");
        return mediaArchive.queueImage(incidentId, source, progress);
    }
    private boolean sessionExpired() {
        if (authenticationRequired) return true;
        if (account != null && account.expiresAt() <= System.currentTimeMillis()) {
            authenticationRequired = true;
            connected = false;
            if (mediaArchive != null) mediaArchive.logout();
            last = "Session service ORSEC expirée · reconnectez-vous en ligne; le cache et les opérations déjà en attente restent conservés";
            return true;
        }
        return false;
    }
    private synchronized void authenticationRejected() {
        if (closed) return;
        authenticationRequired = true;
        connected = false;
        if (mediaArchive != null) mediaArchive.logout();
        last = "Session service ORSEC expirée ou révoquée · reconnectez-vous en ligne; le cache local reste disponible";
    }

    public synchronized String status() { return last; }
    public synchronized int queued() { return pending.size(); }
    public int queuedMedia() { return mediaArchive == null ? 0 : mediaArchive.pendingCount(); }
    public synchronized List<String> conflicts() { return List.copyOf(conflicts); }
    public synchronized List<Operation> queue() { return pending.stream().map(ClientService::copyOperation).toList(); }
    public synchronized State getState() { return local.copy(); }
    public synchronized Record serverRecord(String id) { Record record = remote.get(id); return record == null ? null : record.copy(); }
    public MediaArchiveClient mediaArchive() {
        if (mediaArchive == null) throw new IllegalStateException("L’archive média requiert une session individuelle authentifiée.");
        return mediaArchive;
    }

    /** No password/key-based role headers are accepted; this method only sets an address on local fixtures. */
    @Deprecated
    public synchronized void configure(String host, String ignoredSharedKey) {
        if (!localOnly) throw new IllegalStateException("Les sessions authentifiées utilisent une adresse et une empreinte TLS épinglée.");
        this.host = Objects.toString(host, "127.0.0.1").trim();
    }

    public synchronized void forceOffline(boolean value) {
        if (localOnly && !value) { forcedOffline = false; last = "Local uniquement · aucune authentification réseau"; return; }
        try {
            if (value) { Files.createDirectories(dbFile.getParent()); Files.writeString(offlineFile(), "offline"); }
            else { Files.deleteIfExists(offlineFile()); if(account!=null)Files.deleteIfExists(legacyRoleOfflineFile()); }
        } catch (IOException e) { throw new IllegalStateException("Impossible de conserver l’état réseau local", e); }
        forcedOffline = value;
        if (value) { connected = false; last = "Hors ligne · session authentifiée · " + pending.size() + " en attente"; }
    }

    public synchronized void perform(Operation operation) {
        if (closed) throw new IllegalStateException("Session locale fermée; reconnectez-vous en ligne.");
        if (sessionExpired()) throw new IllegalStateException("La session service ORSEC est expirée ou révoquée; reconnectez-vous en ligne avant toute nouvelle saisie. Le cache et la file existants restent conservés.");
        if (operation == null || operation.record == null) throw new IllegalArgumentException("Opération de module invalide.");
        if (account == null) {
            if (!Objects.equals(operation.actor, role.name())) throw new IllegalArgumentException("Contexte local invalide.");
            if (!ServerEngine.allowedForLocalFixture(role, operation.record.kind)) throw new IllegalArgumentException("Action locale non autorisée.");
        } else {
            // Existing domain editors still construct Role-tagged drafts. Normalize once at the
            // authenticated boundary so only the module slug is queued or sent over the wire.
            if (Objects.equals(operation.actor, role.name())) { operation.actor = moduleCode; operation.module = moduleCode; }
            if (!Objects.equals(operation.actor, moduleCode) || !Objects.equals(operation.module, moduleCode)
                || !ModuleCatalog.canOpenModule(account, moduleCode)) {
                throw new IllegalArgumentException("L’opération ne correspond pas au module lancé.");
            }
            if (!PermissionPolicy.canWrite(this.account, operation, local)) {
                throw new IllegalArgumentException("Action non autorisée par le profil ou les modules affectés.");
            }
        }
        Record shown = local.get(operation.subject);
        if (operation.mode.equals("EDIT") && (shown == null || shown.version != operation.baseVersion)) {
            throw new IllegalArgumentException("Dossier modifié; rouvrez-le avant d’enregistrer.");
        }
        Operation pendingOperation = null;
        for (Operation existing : pending) {
            if (existing.subject.equals(operation.subject) && !inFlight.contains(existing.opId)
                && !Set.of("MISSION", "ALERT", TichyPlan.PLAN, TichyPlan.MEASURE, TichyPlan.DECISION, TichyExercise.RUN,
                    HumanitarianModule.TASK_KIND).contains(operation.record.kind)) pendingOperation = existing;
        }
        List<Operation> backup = new ArrayList<>(pending);
        if (pendingOperation != null) {
            operation.mode = pendingOperation.mode;
            operation.baseVersion = pendingOperation.baseVersion;
            pending.set(pending.indexOf(pendingOperation), operation);
        } else pending.add(operation);
        rebuild();
        try { persist(); }
        catch (RuntimeException e) { pending.clear(); pending.addAll(backup); rebuild(); throw e; }
        last = "Enregistré localement · " + pending.size() + " opération(s) en attente";
    }

    private void rebuild() {
        local = remote.copy();
        for (Operation operation : pending) {
            if (remote.appliedOps.contains(operation.opId)) continue;
            Record record = operation.record.copy();
            record.version = operation.mode.equals("CREATE") ? 1 : operation.baseVersion + 1;
            Record old = local.get(record.id);
            if (operation.mode.equals("CREATE") && Set.of("MISSION", "PATIENT", "EVACUATION", "ADMISSION", "ROAD").contains(record.kind)) {
                Record event = local.get(record.f("eventId"));
                if (event != null) record.put("exerciseId", TichyPlan.scope(event)).put("training", event.f("training"));
            }
            record.updated = operation.time;
            local.records.put(record.id, record);
            if (record.kind.equals(TichyExercise.RUN) && operation.mode.equals("CREATE")) TichyExercise.seed(local, record, operation.time);
            if (record.kind.equals(TichyPlan.DECISION)) {
                record.put("decidedAt", java.time.Instant.ofEpochMilli(operation.time));
                TichyPlan.applyDecision(local, record, operation.time);
            }
            PlanWorkshop.compile(local, record, old, operation.time);
            TichyAlerts.apply(local, record, old, operation.time);
            if (record.kind.equals("EVACUATION")) {
                if (old != null && !old.status.equals("ANNULÉE")) {
                    Record previous = local.get(old.f("shelterId"));
                    if (previous != null) { previous.number = Math.max(0, previous.number - old.number); previous.version++; }
                }
                if (!record.status.equals("ANNULÉE")) {
                    Record shelter = local.get(record.f("shelterId"));
                    if (shelter != null) { shelter.number += record.number; shelter.version++; }
                }
            }
            if (record.kind.equals("ADMISSION") && operation.mode.equals("CREATE")) {
                Record target = local.get(record.f("destinationId"));
                if (target != null) { target.number += record.number; target.version++; }
                for (String id : Catalog.ids(record.f("patientIds"))) {
                    Record patient = local.get(id);
                    if (patient != null) {
                        patient.put("destinationId", record.f("destinationId"));
                        if (target != null && target.kind.equals("FACILITY")) { patient.put("facilityId", target.id); patient.status = "HOSPITALISÉ"; }
                        patient.version++;
                    }
                }
            }
        }
        Set<String> origins = new HashSet<>();
        for (Record patient : local.byKind("PATIENT")) if (!patient.f("missionId").isBlank()) origins.add(patient.f("missionId"));
        for (String id : origins) {
            Record mission = local.get(id);
            if (mission == null) continue;
            mission.number = (int) local.byKind("PATIENT").stream().filter(patient -> patient.f("missionId").equals(id)).count();
            Record known = remote.get(id);
            int parentVersion = known == null ? 0 : known.version;
            long children = pending.stream().filter(op -> op.mode.equals("CREATE") && op.record.kind.equals("PATIENT") && op.record.f("missionId").equals(id)).count();
            long ownEdits = pending.stream().filter(op -> op.record.id.equals(id)).count();
            mission.version = Math.max(mission.version, parentVersion + (int) children + (int) ownEdits);
        }
    }

    public synchronized void discardFirstConflict() {
        if (pending.isEmpty()) return;
        Operation first = pending.remove(0);
        pending.removeIf(operation -> operation.subject.equals(first.subject));
        conflicts.clear(); rebuild(); persist();
    }

    public synchronized void retryFirstWithServerVersion() {
        if (pending.isEmpty()) return;
        Operation operation = pending.get(0);
        Record server = remote.get(operation.subject);
        if (server == null || !operation.mode.equals("EDIT")) throw new IllegalArgumentException("Ce rejet ne peut pas être rebasé; corrigez ou abandonnez l’opération.");
        if (operation.record.kind.equals("MISSION") && role != Role.PC01) {
            Record merged = server.copy(); merged.status = operation.record.status; merged.number = operation.record.number;
            for (String key : List.of("teams", "resources", "departure", "arrival", "result", "report", "reason", "mapX", "mapY", "latitude", "longitude", "progress")) merged.put(key, operation.record.f(key));
            operation.record = merged;
        }
        int next = server.version;
        for (Operation pendingOperation : pending) if (pendingOperation.subject.equals(operation.subject)) {
            pendingOperation.baseVersion = next++;
            pendingOperation.opId = UUID.randomUUID().toString();
        }
        conflicts.clear(); rebuild(); persist();
    }

    private static void reportProgress(java.util.function.Consumer<String> progress, String message) {
        try { progress.accept(message); } catch (RuntimeException ignored) { }
    }

    public String sync() {
        return sync(ignored -> { }, false);
    }

    /** User-requested sync reports archive progress and bypasses media retry backoff. */
    public String sync(java.util.function.Consumer<String> transferProgress) {
        return sync(transferProgress, true);
    }

    private String sync(java.util.function.Consumer<String> transferProgress, boolean manualMediaRetry) {
        java.util.function.Consumer<String> report = transferProgress == null ? ignored -> { } : transferProgress;
        reportProgress(report, "Connexion sécurisée et synchronisation avec service ORSEC…");
        synchronized (syncLock) {
            if (localOnly) { synchronized (this) { connected = false; return last = "Local uniquement · authentification réseau désactivée"; } }
            if (closed || account == null) { synchronized (this) { connected = false; return last = "Session fermée · reconnectez-vous en ligne"; } }
            synchronized (this) { if (sessionExpired()) return last; }
            if (forcedOffline) { synchronized (this) { connected = false; return last = "Hors ligne simulé · " + pending.size() + " opération(s) en attente"; } }
            List<Operation> batch;
            synchronized (this) { batch = new ArrayList<>(pending); batch.forEach(operation -> inFlight.add(operation.opId)); conflicts.clear(); }
            try {
                HttpResponse<byte[]> initial = http.send(builder("/api/snapshot").GET().build(), HttpResponse.BodyHandlers.ofByteArray());
                if (initial.statusCode() != 200) return handleSyncFailure(initial, "snapshot");
                State first = Codec.state(initial.body());
                if (!first.verifyJournal()) throw new IOException("Journal partagé invalide.");
                synchronized (this) {
                    String run = Exercise.run(first);
                    if (!run.isBlank() && !run.equals(Exercise.run(remote))) {
                        persist(); dbFile = exerciseFile(run); pending.clear(); remote = new State(); local = new State(); load();
                        Files.createDirectories(pointer().getParent()); Files.writeString(pointer(), run);
                    } else if (run.isBlank() && !Exercise.run(remote).isBlank()) {
                        persist(); dbFile = accountDirectory.resolve(moduleCode + ".sqlite");
                        pending.clear(); remote = new State(); local = new State(); load(); Files.deleteIfExists(pointer());
                    }
                    remote = first; rebuild(); persist(); batch = new ArrayList<>(pending); inFlight.clear(); batch.forEach(operation -> inFlight.add(operation.opId));
                    Record exercise = Exercise.current(remote);
                    if (exercise != null && exercise.status.equals("ACTIVE")) {
                        if (Exercise.custom(exercise)) {
                            String cutKey=run+"-"+exercise.number;
                            Path marker=dbFile.resolveSibling(moduleCode+"-cut-applied-"+exercise.number);
                            if(Exercise.offlineModules(exercise).contains(moduleCode)&&!forcedOffline
                                &&!cutApplied.equals(cutKey)&&!Files.exists(marker)){
                                Files.writeString(marker,cutKey);cutApplied=cutKey;forceOffline(true);connected=false;
                                return last="Coupure d’exercice pour "+ModuleCatalog.label(moduleCode)+" · opérations gardées dans son cache · reconnecter après l'injection";
                            }
                        }else if(exercise.number==9&&Set.of(Role.PC02,Role.PC05).contains(role)
                            &&!cutApplied.equals(run)&&!Files.exists(dbFile.resolveSibling(role+"-cut-applied"))){
                            Files.writeString(dbFile.resolveSibling(role+"-cut-applied"),run);cutApplied=run;
                            forceOffline(true);connected=false;
                            return last="Coupure d’exercice · travail local · reconnecter après le bilan";
                        }
                    }
                }
                for (Operation operation : batch) {
                    if (closed || sessionExpired()) return last;
                    if (forcedOffline) break;
                    HttpResponse<byte[]> response = http.send(builder("/api/apply")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(Codec.operation(operation))).build(), HttpResponse.BodyHandlers.ofByteArray());
                    if (response.statusCode() == 401 || response.statusCode() == 403) return handleSyncFailure(response, "écriture");
                    if (response.statusCode() != 200) {
                        conflicts.add(operation.subject + " · HTTP " + response.statusCode() + " · "+resultDetail(response));
                        break;
                    }
                    Result result = Codec.result(response.body());
                    synchronized (this) {
                        if (result.ok()) { pending.removeIf(queued -> queued.opId.equals(operation.opId)); persist(); }
                        else { conflicts.add(operation.subject + " · " + result.code + " · " + result.detail); break; }
                    }
                }
                if (closed || sessionExpired()) return last;
                if (forcedOffline) { synchronized (this) { connected = false; return last = "Hors ligne simulé · " + pending.size() + " en attente"; } }
                HttpResponse<byte[]> response = http.send(builder("/api/snapshot").GET().build(), HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) return handleSyncFailure(response, "snapshot final");
                State received = Codec.state(response.body());
                if (!received.verifyJournal()) throw new IOException("Journal partagé invalide.");
                synchronized (this) {
                    if (closed || sessionExpired()) return last;
                    remote = received; rebuild();
                    for (Record message : local.byKind("MESSAGE")) {
                        if (!message.id.startsWith("MODELE-") && Communications.recipients(message).contains(role.name())
                            && !Communications.has(local, message, role, "REÇU")) {
                            Operation receipt = createOperation(Communications.receipt(message, role, "REÇU"));
                            if (account != null && PermissionPolicy.canWrite(account, receipt, local)) perform(receipt);
                        }
                    }
                    if (sessionExpired()) return last;
                    connected = true; authenticationRequired = false;
                }
                int queuedMedia = mediaArchive == null ? 0 : mediaArchive.pendingCount();
                MediaArchiveClient.TransferSummary mediaSummary = queuedMedia == 0 ? null
                    : AppPaths.presentation()
                        ? new MediaArchiveClient.TransferSummary(0, queuedMedia,
                            "Mode présentation · transfert simulé uniquement, aucune photo envoyée à service ORSEC.")
                        : mediaArchive.flushDetailed(received, () -> !closed && !forcedOffline && !authenticationRequired,
                            manualMediaRetry, report);
                synchronized (this) {
                    if (closed || sessionExpired()) return last;
                    if (authenticationRequired) { connected = false; return last; }
                    if (forcedOffline) { connected = false; return last = "Hors ligne simulé · " + pending.size() + " opération(s) en attente"; }
                    last = "En ligne · révision " + remote.revision + " · " + pending.size() + " opération(s) en attente"
                        + (mediaSummary == null ? "" : " · Galerie : " + mediaSummary.detail());
                    persist(); return last;
                }
            } catch (Exception e) {
                synchronized (this) {
                    connected = false;
                    if (closed) return last;
                    return last = (authenticationRequired ? "Session expirée ou révoquée · reconnectez-vous en ligne; le cache local reste disponible"
                        : "Hors ligne · ") + pending.size() + " opération(s) en attente · " + e.getClass().getSimpleName();
                }
            } finally { synchronized (this) { inFlight.clear(); } }
        }
    }

    private String handleSyncFailure(HttpResponse<byte[]> response, String operation) {
        synchronized (this) {
            connected = false;
            if (closed) return last;
            if (response.statusCode() == 401) {
                authenticationRequired = true;
                if (mediaArchive != null) mediaArchive.logout();
                return last = "Session expirée ou révoquée · reconnectez-vous en ligne; le cache local reste disponible";
            }
            if (response.statusCode() == 403) return last = "Accès refusé pendant la " + operation + " · session et cache conservés";
            return last = "service ORSEC indisponible pendant la " + operation + " · " + pending.size() + " opération(s) locale(s) conservée(s)";
        }
    }

    public String exercise(String action, String scenario) {
        return exerciseRequest(action, scenario, false);
    }

    public String startExercise(SimulationScenario scenario) {
        try { return exerciseRequest("start-json", Objects.requireNonNull(scenario).toJson(), true); }
        catch (RuntimeException error) { return "Scénario refusé : " + Objects.toString(error.getMessage(), "validation impossible"); }
    }

    private String exerciseRequest(String action, String payload, boolean jsonBody) {
        if (closed || sessionExpired()) return "Session service ORSEC fermée ou expirée; reconnectez-vous en ligne.";
        if (localOnly || account == null || !moduleCode.equals(ModuleCatalog.EXPERTISE)
            || account.profile() != SecurityProfile.ADMINISTRATEUR) return "Commande réservée à un administrateur du module Expertise et bilan.";
        if (jsonBody && payload.getBytes(StandardCharsets.UTF_8).length > SimulationScenario.MAX_JSON_BYTES)
            return "Scénario refusé : le fichier dépasse la limite de taille.";
        synchronized (syncLock) {
            try {
                String path = "/api/exercise?action=" + URLEncoder.encode(action, StandardCharsets.UTF_8);
                if (!jsonBody) path += "&scenario=" + URLEncoder.encode(payload, StandardCharsets.UTF_8);
                HttpRequest.Builder request = builder(path);
                if (jsonBody) request.header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
                else request.POST(HttpRequest.BodyPublishers.noBody());
                HttpResponse<byte[]> response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() == 401) { authenticationRejected(); return last; }
                if (response.statusCode() != 200) return "Commande refusée : HTTP " + response.statusCode() + " · " + resultDetail(response);
                return Codec.result(response.body()).detail;
            } catch (Exception e) { return "Serveur indisponible; cache local conservé."; }
        }
    }

    public synchronized void receipt(Record message, String stage) {
        Operation operation = createOperation(Communications.receipt(message, role, stage));
        if (account == null || PermissionPolicy.canWrite(account, operation, local)) perform(operation);
    }

    public String resetServer() {
        if (closed || sessionExpired()) return "Session service ORSEC fermée ou expirée; reconnectez-vous en ligne.";
        if (localOnly || account == null || !moduleCode.equals(ModuleCatalog.GENERAL_SECRETARIAT)
            || account.profile() != SecurityProfile.ADMINISTRATEUR || !AppPaths.fire()) return "Réinitialisation réservée à l’administrateur du service en démonstration.";
        synchronized (syncLock) {
            synchronized (this) { if (!pending.isEmpty()) return "Synchronisez ou abandonnez les opérations locales avant de réinitialiser."; }
            try {
                HttpResponse<byte[]> response = http.send(builder("/api/reset").POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() == 401) { authenticationRejected(); return last; }
                return response.statusCode() == 200 ? "Exercice réinitialisé. Les autres postes doivent synchroniser."
                    : response.statusCode() == 409 ? "Utilisez Simulation : démarrer / recommencer un scénario partagé."
                    : "Action refusée : HTTP " + response.statusCode();
            } catch (Exception e) { return "Serveur service ORSEC indisponible."; }
        }
    }

    public List<AccountService.AccountSummary> accounts() throws IOException {
        JsonElement response = sendAuthenticated("GET", "/api/accounts", null);
        return GSON.fromJson(response, new com.google.gson.reflect.TypeToken<List<AccountService.AccountSummary>>() { }.getType());
    }

    public List<AccountService.PersonnelChoice> personnelChoices(String module) throws IOException {
        String canonical = ModuleCatalog.canonicalCode(module);
        if (canonical == null || !Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH).contains(canonical)) return List.of();
        JsonElement response = sendAuthenticated("GET", "/api/accounts/personnel?module=" + canonical, null);
        return GSON.fromJson(response, new com.google.gson.reflect.TypeToken<List<AccountService.PersonnelChoice>>() { }.getType());
    }

    public AccountService.AccountSummary createAccount(AccountService.ProvisionRequest request) throws IOException {
        JsonElement response = sendAuthenticated("POST", "/api/accounts", request);
        return GSON.fromJson(response, AccountService.AccountSummary.class);
    }

    public AccountService.AccountSummary updateAccount(String id, AccountService.ProvisionRequest request) throws IOException {
        JsonElement response = sendAuthenticated("PUT", "/api/accounts/" + id, request);
        return GSON.fromJson(response, AccountService.AccountSummary.class);
    }

    public List<AccountService.AuditEvent> securityAudit() throws IOException {
        JsonElement response = sendAuthenticated("GET", "/api/audit", null);
        return GSON.fromJson(response, new com.google.gson.reflect.TypeToken<List<AccountService.AuditEvent>>() { }.getType());
    }

    public List<MediaArchive.AuditEvent> mediaAudit() throws IOException {
        JsonElement response = sendAuthenticated("GET", "/api/media/audit", null);
        return GSON.fromJson(response, new com.google.gson.reflect.TypeToken<List<MediaArchive.AuditEvent>>() { }.getType());
    }

    private JsonElement sendAuthenticated(String method, String path, Object body) throws IOException {
        if (localOnly || account == null || closed) throw new IOException("Session authentifiée requise.");
        HttpRequest.Builder request = builder(path).timeout(Duration.ofSeconds(20));
        if (body == null) request.method(method, HttpRequest.BodyPublishers.noBody());
        else request.header("Content-Type", "application/json; charset=utf-8")
            .method(method, HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8));
        try {
            HttpResponse<byte[]> response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 401) authenticationRejected();
            if (response.statusCode() < 200 || response.statusCode() >= 300) throw responseException(response);
            return JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); throw new IOException("Requête service ORSEC interrompue.", e);
        }
    }

    public void logout() {
        if (!logoutStarted.compareAndSet(false, true)) return;
        closed = true;
        connected = false;
        authenticationRequired = true;
        forcedOffline = true;
        last = "Déconnecté · cache conservé, nouvelles écritures bloquées";
        if (mediaArchive != null) mediaArchive.logout();
        if (localOnly || account == null || http == null) return;
        try {
            HttpRequest request = HttpRequest.newBuilder(endpoint(host, PORT, "/api/logout"))
                .timeout(Duration.ofSeconds(3)).header("Authorization", "Bearer " + account.token())
                .POST(HttpRequest.BodyPublishers.noBody()).build();
            http.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        } catch (RuntimeException ignored) { }
    }

    private HttpRequest.Builder builder(String path) {
        if (localOnly || account == null || http == null || closed || sessionExpired()) throw new IllegalStateException("Session service ORSEC fermée, expirée ou non authentifiée.");
        return HttpRequest.newBuilder(endpoint(host, PORT, path)).timeout(Duration.ofSeconds(4))
            .header("Authorization", "Bearer " + account.token())
            .header("X-ORSEC-MODULE", moduleCode)
            .header("X-ORSEC-RUN", Exercise.run(remote));
    }

    private static String resultDetail(HttpResponse<byte[]> response) {
        if (response.body() == null || response.body().length == 0) return "";
        try { return Codec.result(response.body()).detail; }
        catch (Exception ignored) { return responseException(response).getMessage(); }
    }

    private Path pointer() { return accountDirectory.resolve("last-exercise"); }
    private Path offlineFile() { return dbFile.resolveSibling((account==null?role.name():moduleCode)+"-offline"); }
    private Path legacyRoleOfflineFile() { return dbFile.resolveSibling(role+"-offline"); }
    private Path exerciseFile(String run) { return accountDirectory.resolve("exercises").resolve(run).resolve(moduleCode + ".sqlite"); }

    private void migrateLegacyCache(Role actor) throws IOException {
        // Migrate the former role cache once into that post's primary replacement module.
        if (!moduleCode.equals(ModuleCatalog.legacyModuleFor(actor))) return;
        Path legacy = accountDirectory.resolve(actor.name().toLowerCase(Locale.ROOT) + ".sqlite");
        if (Files.exists(legacy) && !Files.exists(dbFile)) Files.copy(legacy, dbFile, StandardCopyOption.COPY_ATTRIBUTES);
    }

    private void resolveExerciseFile() {
        try {
            Path pointer = pointer();
            if (!Files.exists(pointer)) return;
            String run = Files.readString(pointer).trim();
            if (run.matches("[a-f0-9-]{12}")) {
                Path saved = exerciseFile(run);
                if (Files.exists(saved)) dbFile = saved;
            }
        } catch (Exception ignored) { }
    }

    private synchronized void load() {
        try {
            remote = dz.orsec.platform.cache.SqliteCache.load(dbFile, remote, pending);
            if (account != null) {
                boolean normalized = false;
                for (Operation operation : pending) {
                    if (Objects.equals(operation.actor, role.name()) || operation.module.isBlank()) {
                        operation.actor = moduleCode;
                        operation.module = moduleCode;
                        normalized = true;
                    }
                }
                if (normalized) persist();
            }
            restrictPrivateFile(dbFile);
            rebuild();
        } catch (Exception e) { throw new IllegalStateException("Cache SQLite indisponible : " + e.getMessage(), e); }
    }

    private synchronized void persist() {
        try { dz.orsec.platform.cache.SqliteCache.save(dbFile, remote, pending); restrictPrivateFile(dbFile); }
        catch (Exception e) { throw new IllegalStateException("Échec d’écriture SQLite; opération non garantie : " + e.getMessage(), e); }
    }

    private static void restrictPrivateDirectory(Path directory) {
        try { Files.setPosixFilePermissions(directory, EnumSet.of(PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* Windows inherits the private user profile ACL. */ }
    }

    private static void restrictPrivateFile(Path file) {
        try { Files.setPosixFilePermissions(file, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* Windows inherits the private user profile ACL. */ }
    }

    private static Operation copyOperation(Operation operation) {
        try { return Codec.operation(Codec.operation(operation)); }
        catch (IOException e) { throw new IllegalStateException(e); }
    }
}
