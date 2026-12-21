package dz.orsec.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dz.orsec.core.Domain.Role;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Shared authenticated account directory, password verifier, revocable sessions and security audit. */
public final class AccountService {
    public static final String PARTNER_ORGANIZATION = "CROISSANT_ROUGE_ALGERIEN";
    private static final int PBKDF2_ITERATIONS = 210_000;
    private static final int HASH_BITS = 256;
    private static final int LOCK_AFTER_FAILURES = 5;
    private static final long LOCK_DURATION_MS = Duration.ofMinutes(5).toMillis();
    private static final long SESSION_DURATION_MS = Duration.ofHours(12).toMillis();
    private static final int MAX_AUDIT_ROWS = 20_000;
    /** Intentionally weak credentials for the isolated, explicitly seeded classroom simulation only. */
    private static final String SIMULATION_PASSWORD = "123456789123";
    private static final String GENESIS = "GENESIS";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Type LEGACY_ACCOUNT_LIST = new TypeToken<List<LegacyAccount>>() { }.getType();

    /** Read-only compatibility shape for upgrading stored accounts that still contain a PC post field. */
    private static final class LegacyAccount {
        public String id = UUID.randomUUID().toString();
        public String username = "";
        public String displayName = "";
        public SecurityProfile profile = SecurityProfile.OBSERVATEUR;
        public Role post;
        public List<String> modules = new ArrayList<>();
        public String organization = "";
        public String personnelId = "";
        public boolean active = true;
        public String passwordSalt = "";
        public String passwordVerifier = "";
        public int failedAttempts;
        public long lockedUntil;
        public long sessionVersion = 1;
        public long createdAt = System.currentTimeMillis();
    }
    private static final byte[] DUMMY_SALT = randomBytes(16);
    private static final byte[] DUMMY_HASH = derive("ORSEC-invalid-login-timing".toCharArray(), DUMMY_SALT);

    public static final class Account {
        public String id = UUID.randomUUID().toString();
        public String username = "";
        public String displayName = "";
        public SecurityProfile profile = SecurityProfile.OBSERVATEUR;
        public List<String> modules = new ArrayList<>();
        public String organization = "";
        public String personnelId = "";
        public boolean active = true;
        public String passwordSalt = "";
        public String passwordVerifier = "";
        public int failedAttempts;
        public long lockedUntil;
        public long sessionVersion = 1;
        public long createdAt = System.currentTimeMillis();
        public long updatedAt = System.currentTimeMillis();
    }

    public record AccountSummary(
        String id, String username, String displayName, SecurityProfile profile,
        List<String> modules, String organization, String personnelId,
        boolean active, long updatedAt
    ) {
        public AccountSummary {
            modules = List.copyOf(modules == null ? List.of() : modules);
            organization = Objects.toString(organization, "");
            personnelId = Objects.toString(personnelId, "");
        }
    }

    public record AuditEvent(
        long sequence, long time, String actorId, String actor, String action,
        String targetId, String outcome, String remoteAddress, String previousHash, String hash
    ) { }

    public record PersonnelChoice(String id, String name, String module) { }

    public record ProvisionRequest(
        String username, String displayName, String password, SecurityProfile profile,
        List<String> modules, String organization, String personnelId, Boolean active
    ) { }

    public static final class AuthFailure extends RuntimeException {
        private final int status;
        public AuthFailure(int status, String message) { super(message); this.status = status; }
        public int status() { return status; }
    }

    private record SessionState(String accountId, long sessionVersion, long expiresAt) { }

    private final Path accountFile;
    private final Path auditFile;
    private final Map<String, Account> accounts = new LinkedHashMap<>();
    private final Map<String, SessionState> sessions = new ConcurrentHashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();
    private String lastAuditHash = GENESIS;

    public AccountService(Path directory) {
        this(directory, false);
    }

    AccountService(Path directory, boolean seedSimulationAccounts) {
        Objects.requireNonNull(directory, "directory");
        accountFile = directory.resolve("accounts.json");
        auditFile = directory.resolve("security-audit.jsonl");
        try {
            Files.createDirectories(directory);
            restrictDirectory(directory);
            loadAccounts();
            loadAudit();
            if (seedSimulationAccounts) {
                if (!AppPaths.fire()) throw new IllegalStateException("Les comptes prédéfinis sont réservés au profil de simulation isolé.");
                seedSimulationModuleAccounts();
            }
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Le stockage des comptes ou de l’audit est indisponible.", e);
        }
    }

    /** Seed missing, module-scoped training accounts only when the isolated simulation launcher opts in. */
    private synchronized void seedSimulationModuleAccounts() {
        Set<String> existingUsernames = new HashSet<>();
        accounts.values().forEach(account -> existingUsernames.add(account.username));
        List<Account> created = new ArrayList<>();
        Set<String> moduleUsernames = new HashSet<>();
        for (ModuleCatalog.Module module : ModuleCatalog.modules()) {
            String code = module.code();
            String username = simulationUsernameForModule(code);
            if (!moduleUsernames.add(username)) {
                throw new IllegalStateException("Les premiers mots des modules de simulation doivent être uniques.");
            }
            if (!existingUsernames.add(username)) continue;
            SecurityProfile profile = code.equals(ModuleCatalog.GENERAL_SECRETARIAT)
                ? SecurityProfile.ADMINISTRATEUR : SecurityProfile.RESPONSABLE_CRISE;
            char[] password = SIMULATION_PASSWORD.toCharArray();
            Account account;
            try {
                account = newAccount(username, module.label(), password, profile, List.of(code), "", "");
            } finally {
                Arrays.fill(password, '\0');
            }
            accounts.put(account.id, account);
            created.add(account);
        }
        if (created.isEmpty()) return;
        try {
            saveAccounts();
        } catch (IOException | RuntimeException error) {
            created.forEach(account -> accounts.remove(account.id));
            throw new IllegalStateException("Impossible de créer les comptes de module de la simulation isolée.", error);
        }
        appendAuditQuietly("SYSTEM", "Simulation isolée", "SIMULATION_MODULE_ACCOUNTS_SEEDED", "",
            Integer.toString(created.size()), InetAddress.getLoopbackAddress());
    }

    private static String simulationUsernameForModule(String moduleCode) {
        int separator = moduleCode.indexOf('-');
        return separator < 0 ? moduleCode : moduleCode.substring(0, separator);
    }

    /** First-admin bootstrap is allowed only for a completely empty account directory. */
    public synchronized boolean bootstrapRequired() {
        return accounts.isEmpty();
    }

    /** The first administrator can only be created from the shared service machine itself. */
    public synchronized AccountSession bootstrap(String username, String displayName, char[] password, InetAddress remote) {
        if (remote == null || !remote.isLoopbackAddress()) throw new AuthFailure(403, "La création initiale doit être effectuée localement sur le service.");
        if (!bootstrapRequired() || !accounts.isEmpty()) throw new AuthFailure(409, "L’initialisation des comptes est déjà terminée.");
        Account account = newAccount(username, displayName, password, SecurityProfile.ADMINISTRATEUR,
            ModuleCatalog.defaultFor(SecurityProfile.ADMINISTRATEUR), "", "");
        accounts.put(account.id, account);
        try {
            saveAccounts();
            appendAudit("SYSTEM", "Système", "FIRST_ADMIN_CREATED", account.id, "OK", remote);
        } catch (IOException | RuntimeException e) {
            accounts.remove(account.id);
            try { saveAccounts(); }
            catch (IOException rollback) { e.addSuppressed(rollback); }
            throw new AuthFailure(503, "Impossible d’enregistrer le premier compte administrateur.");
        }
        return issueSession(account, remote, "BOOTSTRAP_SESSION");
    }

    public synchronized AccountSession authenticate(String username, char[] password, InetAddress remote) {
        String normalized;
        try {
            normalized = normalizeUsername(username);
        } catch (IllegalArgumentException e) {
            // Pay the same password-derivation cost for malformed/unknown names.
            derive(password == null ? new char[0] : password.clone(), DUMMY_SALT);
            appendAuditQuietly("", "Inconnu", "LOGIN_DENIED", "", "INVALID_USERNAME", remote);
            throw new AuthFailure(401, "Nom d’utilisateur ou mot de passe incorrect.");
        }

        Account account = accounts.values().stream().filter(a -> a.username.equals(normalized)).findFirst().orElse(null);
        long now = System.currentTimeMillis();
        if (account != null && account.lockedUntil > now) {
            appendAuditQuietly(account.id, account.username, "LOGIN_LOCKED", account.id, "LOCKED", remote);
            throw new AuthFailure(423, "Compte temporairement verrouillé après plusieurs tentatives.");
        }
        char[] candidate = password == null ? new char[0] : password.clone();
        byte[] expected = account == null ? DUMMY_HASH : decode(account.passwordVerifier, DUMMY_HASH);
        byte[] salt = account == null ? DUMMY_SALT : decode(account.passwordSalt, DUMMY_SALT);
        byte[] actual = derive(candidate, salt);
        Arrays.fill(candidate, '\0');
        boolean matches = MessageDigest.isEqual(expected, actual);
        Arrays.fill(actual, (byte) 0);

        if (account == null || !account.active || !matches) {
            if (account != null && account.active) {
                account.failedAttempts++;
                if (account.failedAttempts >= LOCK_AFTER_FAILURES) {
                    account.failedAttempts = 0;
                    account.lockedUntil = now + LOCK_DURATION_MS;
                }
                account.updatedAt = now;
                try { saveAccounts(); }
                catch (IOException e) { throw new AuthFailure(503, "Impossible d’enregistrer la tentative de connexion."); }
            }
            appendAuditQuietly(account == null ? "" : account.id,
                account == null ? normalized : account.username, "LOGIN_DENIED",
                account == null ? "" : account.id, account != null && !account.active ? "DISABLED" : "INVALID_CREDENTIALS", remote);
            throw new AuthFailure(401, "Nom d’utilisateur ou mot de passe incorrect.");
        }

        account.failedAttempts = 0;
        account.lockedUntil = 0;
        account.updatedAt = now;
        try { saveAccounts(); }
        catch (IOException e) { throw new AuthFailure(503, "Impossible d’enregistrer la connexion."); }
        return issueSession(account, remote, "LOGIN_SUCCESS");
    }

    public AccountSession resolve(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) throw new AuthFailure(401, "Session requise.");
        String tokenHash = tokenHash(bearerToken);
        SessionState session = sessions.get(tokenHash);
        if (session == null) throw new AuthFailure(401, "Session expirée ou révoquée; reconnectez-vous en ligne.");
        long now = System.currentTimeMillis();
        synchronized (this) {
            Account account = accounts.get(session.accountId());
            if (session.expiresAt() <= now || account == null || !account.active
                || account.sessionVersion != session.sessionVersion()) {
                sessions.remove(tokenHash);
                throw new AuthFailure(401, "Session expirée ou révoquée; reconnectez-vous en ligne.");
            }
            return sessionView(account, bearerToken, session.expiresAt());
        }
    }

    public void logout(String bearerToken, InetAddress remote) {
        if (bearerToken == null || bearerToken.isBlank()) return;
        SessionState session = sessions.remove(tokenHash(bearerToken));
        if (session == null) return;
        synchronized (this) {
            Account account = accounts.get(session.accountId());
            if (account != null) appendAuditQuietly(account.id, account.username, "LOGOUT", account.id, "OK", remote);
        }
    }

    public synchronized List<AccountSummary> listAccounts(AccountSession actor) {
        requireAdministrator(actor);
        return accounts.values().stream().sorted(Comparator.comparing(a -> a.username))
            .map(AccountService::summary).toList();
    }

    public synchronized List<PersonnelChoice> listPersonnel(AccountSession actor, Domain.State state, String module, InetAddress remote) {
        requireAdministrator(actor);
        String canonical = ModuleCatalog.canonicalCode(module);
        if (state == null || canonical == null
            || !Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH).contains(canonical)) return List.of();
        appendAudit(actor.accountId(), actor.username(), "PERSONNEL_LINK_DIRECTORY_READ", canonical, "OK", remote);
        return state.byKind("PERSON").stream()
            .filter(person -> ModuleCatalog.moduleOwner(person.owner).equals(canonical))
            .sorted(Comparator.comparing(person -> person.title, String.CASE_INSENSITIVE_ORDER))
            .map(person -> new PersonnelChoice(person.id, person.title, canonical)).toList();
    }

    public synchronized AccountSummary createAccount(AccountSession actor, ProvisionRequest request, InetAddress remote) {
        requireAdministrator(actor);
        if (request == null) throw new AuthFailure(400, "Données de compte manquantes.");
        SecurityProfile profile = Objects.requireNonNull(request.profile(), "Profil requis");
        Account account = newAccount(request.username(), request.displayName(),
            Objects.toString(request.password(), "").toCharArray(), profile,
            request.modules(), request.organization(), request.personnelId());
        if (accounts.values().stream().anyMatch(existing -> existing.username.equals(account.username))) {
            throw new AuthFailure(409, "Ce nom d’utilisateur existe déjà.");
        }
        if (Boolean.FALSE.equals(request.active())) account.active = false;
        accounts.put(account.id, account);
        try {
            saveAccounts();
            appendAudit(actor.accountId(), actor.username(), "ACCOUNT_CREATED", account.id, "OK", remote);
        } catch (IOException | RuntimeException e) {
            accounts.remove(account.id);
            try { saveAccounts(); }
            catch (IOException rollback) { e.addSuppressed(rollback); }
            throw new AuthFailure(503, "Impossible d’enregistrer le compte.");
        }
        return summary(account);
    }

    public synchronized AccountSummary updateAccount(AccountSession actor, String targetId,
                                                       ProvisionRequest request, InetAddress remote) {
        requireAdministrator(actor);
        if (request == null || targetId == null || targetId.isBlank()) throw new AuthFailure(400, "Données de compte manquantes.");
        if (targetId.equals(actor.accountId())) throw new AuthFailure(403, "Un administrateur ne peut pas modifier ou révoquer son propre accès depuis cette page.");
        Account old = accounts.get(targetId);
        if (old == null) throw new AuthFailure(404, "Compte introuvable.");
        Account backup = copyAccount(old);
        String username = normalizeUsername(request.username());
        if (accounts.values().stream().anyMatch(other -> !other.id.equals(targetId) && other.username.equals(username))) {
            throw new AuthFailure(409, "Ce nom d’utilisateur existe déjà.");
        }
        SecurityProfile profile = Objects.requireNonNull(request.profile(), "Profil requis");
        List<String> modules = normalizeModules(request.modules());
        validateAccount(profile, modules, request.organization(), request.personnelId());
        boolean active = request.active() == null || request.active();
        long activeAdministrators = accounts.values().stream()
            .filter(account -> account.active && account.profile == SecurityProfile.ADMINISTRATEUR).count();
        boolean removesAdministrator = old.active && old.profile == SecurityProfile.ADMINISTRATEUR
            && (!active || profile != SecurityProfile.ADMINISTRATEUR);
        if (removesAdministrator && activeAdministrators <= 1) {
            throw new AuthFailure(409, "Le dernier administrateur actif ne peut pas être désactivé ou rétrogradé.");
        }

        old.username = username;
        old.displayName = cleanDisplayName(request.displayName());
        old.profile = profile;
        old.modules = modules;
        old.organization = profile == SecurityProfile.PARTENAIRE_HUMANITAIRE ? PARTNER_ORGANIZATION : "";
        old.personnelId = cleanOptional(request.personnelId(), 80);
        old.active = active;
        String password = Objects.toString(request.password(), "");
        if (!password.isEmpty()) setPassword(old, password.toCharArray());
        old.sessionVersion++;
        old.failedAttempts = 0;
        old.lockedUntil = 0;
        old.updatedAt = System.currentTimeMillis();
        try {
            saveAccounts();
            appendAudit(actor.accountId(), actor.username(), "ACCOUNT_UPDATED", old.id, "SESSIONS_REVOKED", remote);
        } catch (IOException | RuntimeException e) {
            accounts.put(targetId, backup);
            try { saveAccounts(); }
            catch (IOException rollback) { e.addSuppressed(rollback); }
            throw new AuthFailure(503, "Impossible d’enregistrer les changements de compte.");
        }
        return summary(old);
    }

    public synchronized List<AuditEvent> readAudit(AccountSession actor) {
        SecurityProfile profile = actor == null ? null : actor.profile();
        if (actor == null || !ModuleCatalog.hasModule(actor, ModuleCatalog.EXPERTISE)
            || !actor.activeModule().isBlank() && !actor.activeModule().equals(ModuleCatalog.EXPERTISE)
            || !Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR, SecurityProfile.AUDITEUR).contains(profile)) {
            throw new AuthFailure(403, "Consultation de l’audit de sécurité non autorisée.");
        }
        int first = Math.max(0, audit.size() - MAX_AUDIT_ROWS);
        return List.copyOf(audit.subList(first, audit.size()));
    }

    public synchronized void recordAuditRead(AccountSession actor, String action, InetAddress remote) {
        recordAuditRead(actor, action, "OK", remote);
    }

    public synchronized void recordAuditRead(AccountSession actor, String action, String outcome, InetAddress remote) {
        if (actor == null) return;
        appendAuditQuietly(actor.accountId(), actor.username(), action, "", outcome, remote);
    }

    /** Fail closed for sensitive read endpoints that must not silently omit an audit entry. */
    public synchronized void recordAuditReadStrict(AccountSession actor, String action, InetAddress remote) {
        if (actor == null) throw new AuthFailure(401, "Session requise pour journaliser la consultation.");
        appendAudit(actor.accountId(), actor.username(), action, "", "OK", remote);
    }

    public synchronized boolean isActiveAdministrator(AccountSession actor) {
        if (actor == null) return false;
        Account account = accounts.get(actor.accountId());
        return account != null && account.active && account.profile == SecurityProfile.ADMINISTRATEUR
            && account.sessionVersion == sessionVersion(actor.accountId());
    }

    private synchronized long sessionVersion(String id) {
        Account account = accounts.get(id);
        return account == null ? -1 : account.sessionVersion;
    }

    private AccountSession issueSession(Account account, InetAddress remote, String action) {
        byte[] raw = randomBytes(32);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Arrays.fill(raw, (byte) 0);
        long expiry = System.currentTimeMillis() + SESSION_DURATION_MS;
        sessions.put(tokenHash(token), new SessionState(account.id, account.sessionVersion, expiry));
        appendAudit(account.id, account.username, action, account.id, "OK", remote);
        return sessionView(account, token, expiry);
    }

    private static AccountSession sessionView(Account account, String token, long expiresAt) {
        return new AccountSession(token, account.id, account.username, account.displayName,
            account.profile, account.modules, account.organization, account.personnelId, expiresAt);
    }

    private Account newAccount(String username, String displayName, char[] password,
                               SecurityProfile profile, Collection<String> modules,
                               String organization, String personnelId) {
        Account account = new Account();
        account.username = normalizeUsername(username);
        account.displayName = cleanDisplayName(displayName);
        account.profile = Objects.requireNonNull(profile, "Profil requis");
        account.modules = normalizeModules(modules);
        validateAccount(account.profile, account.modules, organization, personnelId);
        setPassword(account, password == null ? new char[0] : password.clone());
        account.organization = account.profile == SecurityProfile.PARTENAIRE_HUMANITAIRE ? PARTNER_ORGANIZATION : "";
        account.personnelId = cleanOptional(personnelId, 80);
        account.active = true;
        return account;
    }

    private static void validateAccount(SecurityProfile profile, List<String> modules,
                                        String organization, String personnelId) {
        if (profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            if (!PARTNER_ORGANIZATION.equals(Objects.toString(organization, PARTNER_ORGANIZATION))
                || !modules.equals(List.of(ModuleCatalog.SOLIDARITY))) {
                throw new AuthFailure(400, "Le profil partenaire est réservé au Croissant-Rouge et au module Solidarité et ravitaillement.");
            }
        } else if (organization != null && !organization.isBlank()) {
            throw new AuthFailure(400, "Le champ organisme est réservé au profil partenaire humanitaire.");
        }
        if (!ModuleCatalog.assignmentValid(profile, modules)) {
            throw new AuthFailure(400, "Affectation de modules invalide pour ce profil.");
        }
        String personnel = cleanOptional(personnelId, 80);
        if (!personnel.isEmpty() && (profile != SecurityProfile.OPERATEUR
            || Collections.disjoint(modules, Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH)))) {
            throw new AuthFailure(400, "Le lien vers une fiche personnel est réservé à un Opérateur affecté à Secours et évacuation ou Santé et salubrité.");
        }
    }

    private static List<String> normalizeModules(Collection<String> modules) {
        if (modules == null) throw new AuthFailure(400, "Affectez au moins un module.");
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String module : modules) {
            if (module == null || module.isBlank() || module.length() > 80) throw new AuthFailure(400, "Code de module invalide.");
            String canonical = ModuleCatalog.canonicalCode(module);
            if (canonical == null || !result.add(canonical)) throw new AuthFailure(400, "Code de module inconnu ou dupliqué.");
        }
        if (result.isEmpty()) throw new AuthFailure(400, "Affectez au moins un module.");
        return List.copyOf(result);
    }

    private static void setPassword(Account account, char[] password) {
        try {
            validatePassword(password);
            byte[] salt = randomBytes(16);
            byte[] verifier = derive(password, salt);
            account.passwordSalt = Base64.getEncoder().encodeToString(salt);
            account.passwordVerifier = Base64.getEncoder().encodeToString(verifier);
            Arrays.fill(salt, (byte) 0);
            Arrays.fill(verifier, (byte) 0);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static void validatePassword(char[] password) {
        if (password == null || password.length < 12 || password.length > 256) {
            throw new AuthFailure(400, "Le mot de passe doit contenir entre 12 et 256 caractères.");
        }
        for (char c : password) if (Character.isISOControl(c)) throw new AuthFailure(400, "Le mot de passe contient un caractère interdit.");
    }

    private synchronized void requireAdministrator(AccountSession actor) {
        if (actor == null || actor.profile() != SecurityProfile.ADMINISTRATEUR || !isActiveAdministrator(actor)) {
            throw new AuthFailure(403, "Action réservée à un administrateur actif.");
        }
    }

    private synchronized void loadAccounts() throws IOException {
        accounts.clear();
        if (!Files.exists(accountFile)) return;
        String json = Files.readString(accountFile, StandardCharsets.UTF_8);
        List<LegacyAccount> loaded = GSON.fromJson(json, LEGACY_ACCOUNT_LIST);
        if (loaded == null) throw new IOException("Registre de comptes vide ou invalide");
        boolean migrated = false;
        for (LegacyAccount stored : loaded) {
            if (stored == null || stored.id == null || stored.username == null || stored.profile == null
                || stored.passwordSalt == null || stored.passwordVerifier == null) throw new IOException("Compte corrompu");
            Account account = copyLegacyAccount(stored);
            List<String> oldModules = account.modules == null ? List.of() : List.copyOf(account.modules);
            account.username = normalizeUsername(account.username);
            account.modules = ModuleCatalog.migrateLegacyAssignments(account.profile, stored.post, oldModules);
            account.modules = normalizeModules(account.modules);
            account.organization = Objects.toString(account.organization, "");
            account.personnelId = Objects.toString(account.personnelId, "");
            validateAccount(account.profile, account.modules, account.organization, account.personnelId);
            boolean accountMigrated = stored.post != null || !oldModules.equals(account.modules);
            if (accountMigrated) account.sessionVersion++;
            migrated |= accountMigrated;
            if (accounts.putIfAbsent(account.id, account) != null) throw new IOException("Identifiant de compte dupliqué");
        }
        if (migrated) saveAccounts();
    }

    private static Account copyLegacyAccount(LegacyAccount legacy) {
        Account account = new Account();
        account.id = legacy.id; account.username = legacy.username; account.displayName = legacy.displayName;
        account.profile = legacy.profile; account.modules = legacy.modules == null ? new ArrayList<>() : new ArrayList<>(legacy.modules);
        account.organization = legacy.organization; account.personnelId = legacy.personnelId; account.active = legacy.active;
        account.passwordSalt = legacy.passwordSalt; account.passwordVerifier = legacy.passwordVerifier;
        account.failedAttempts = legacy.failedAttempts; account.lockedUntil = legacy.lockedUntil;
        account.sessionVersion = legacy.sessionVersion;
        account.createdAt = legacy.createdAt; account.updatedAt = System.currentTimeMillis();
        return account;
    }

    private synchronized void loadAudit() throws IOException {
        audit.clear();
        lastAuditHash = GENESIS;
        if (!Files.exists(auditFile)) return;
        int expectedSequence = 0;
        for (String line : Files.readAllLines(auditFile, StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            AuditEvent event;
            try { event = GSON.fromJson(line, AuditEvent.class); }
            catch (RuntimeException e) { throw new IOException("Ligne d’audit illisible", e); }
            if (event == null || event.sequence() != expectedSequence++
                || !Objects.equals(event.previousHash(), lastAuditHash)
                || !Objects.equals(event.hash(), auditHash(event.sequence(), event.time(), event.actorId(), event.actor(), event.action(),
                    event.targetId(), event.outcome(), event.remoteAddress(), event.previousHash()))) {
                throw new IOException("La chaîne d’audit de sécurité est invalide");
            }
            audit.add(event);
            lastAuditHash = event.hash();
        }
    }

    private synchronized void saveAccounts() throws IOException {
        Path parent = accountFile.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temp = accountFile.resolveSibling(accountFile.getFileName() + ".tmp");
        Files.writeString(temp, GSON.toJson(accounts.values()), StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        restrictFile(temp);
        try { Files.move(temp, accountFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException ignored) { Files.move(temp, accountFile, StandardCopyOption.REPLACE_EXISTING); }
        restrictFile(accountFile);
    }

    private synchronized void appendAudit(String actorId, String actor, String action, String targetId,
                                          String outcome, InetAddress remote) {
        long sequence = audit.size();
        long time = System.currentTimeMillis();
        String safeActorId = cleanOptional(actorId, 80);
        String safeActor = cleanOptional(actor, 100);
        String safeAction = cleanOptional(action, 80);
        String safeTargetId = cleanOptional(targetId, 80);
        String safeOutcome = cleanOptional(outcome, 80);
        String address = cleanOptional(remote == null ? "" : remote.getHostAddress(), 64);
        AuditEvent event = new AuditEvent(sequence, time, safeActorId, safeActor, safeAction,
            safeTargetId, safeOutcome, address, lastAuditHash, auditHash(sequence, time, safeActorId,
            safeActor, safeAction, safeTargetId, safeOutcome, address, lastAuditHash));
        try {
            Files.createDirectories(auditFile.toAbsolutePath().getParent());
            Files.writeString(auditFile, GSON.toJson(event) + System.lineSeparator(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE);
            restrictFile(auditFile);
            audit.add(event);
            lastAuditHash = event.hash();
        } catch (IOException e) {
            throw new AuthFailure(503, "Impossible d’enregistrer l’audit de sécurité.");
        }
    }

    private synchronized void appendAuditQuietly(String actorId, String actor, String action, String targetId,
                                                 String outcome, InetAddress remote) {
        try { appendAudit(actorId, actor, action, targetId, outcome, remote); }
        catch (RuntimeException ignored) { /* Never leak internal file details in an auth response. */ }
    }

    private static String auditHash(long sequence, long time, String actorId, String actor, String action,
                                    String targetId, String outcome, String address, String previousHash) {
        String[] values = {Long.toString(sequence), Long.toString(time), actorId, actor, action,
            targetId, outcome, address, previousHash};
        StringBuilder material = new StringBuilder();
        for (String value : values) {
            String safe = Objects.toString(value, "");
            material.append(safe.length()).append(':').append(safe);
        }
        return Domain.digest(material.toString());
    }

    private static Account copyAccount(Account account) {
        Account copy = GSON.fromJson(GSON.toJson(account), Account.class);
        copy.modules = new ArrayList<>(account.modules);
        return copy;
    }

    private static AccountSummary summary(Account account) {
        return new AccountSummary(account.id, account.username, account.displayName, account.profile,
            account.modules, account.organization, account.personnelId, account.active, account.updatedAt);
    }

    private static String normalizeUsername(String username) {
        String value = Objects.toString(username, "").trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9][a-z0-9._@-]{2,63}")) throw new IllegalArgumentException("Nom d’utilisateur invalide.");
        return value;
    }

    private static String cleanDisplayName(String value) {
        String clean = Objects.toString(value, "").trim().replaceAll("[\\p{Cntrl}]", " ").replaceAll("\\s+", " ");
        if (clean.isBlank() || clean.length() > 120) throw new AuthFailure(400, "Indiquez un nom d’affichage de 1 à 120 caractères.");
        return clean;
    }

    private static String cleanOptional(String value, int max) {
        String clean = Objects.toString(value, "").trim().replaceAll("[\\p{Cntrl}]", " ");
        if (clean.length() > max) throw new AuthFailure(400, "Un champ de compte dépasse sa limite de longueur.");
        return clean;
    }

    private static byte[] derive(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, PBKDF2_ITERATIONS, HASH_BITS);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        catch (Exception e) { throw new IllegalStateException("PBKDF2 indisponible", e); }
        finally { spec.clearPassword(); Arrays.fill(password, '\0'); }
    }

    private static byte[] randomBytes(int count) {
        byte[] result = new byte[count];
        RANDOM.nextBytes(result);
        return result;
    }

    private static byte[] decode(String value, byte[] fallback) {
        try { return Base64.getDecoder().decode(value); }
        catch (RuntimeException ignored) { return fallback.clone(); }
    }

    private static String tokenHash(String token) {
        return Domain.digest(token);
    }

    private static void restrictFile(Path file) {
        try { Files.setPosixFilePermissions(file, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* Windows ACLs inherit from the user's private data directory. */ }
    }

    private static void restrictDirectory(Path directory) {
        try { Files.setPosixFilePermissions(directory, EnumSet.of(PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* Windows ACLs inherit from the user's private data directory. */ }
    }
}
