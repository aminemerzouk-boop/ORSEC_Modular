package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;

import java.util.*;
import java.util.stream.Collectors;

/** Module-first product catalogue. Legacy roles are used only by the migration/compatibility adapter. */
public final class ModuleCatalog {
    public static final String RESCUE = "secours-evacuation";
    public static final String PUBLIC_SAFETY = "securite-publique";
    public static final String HEALTH = "sante-salubrite";
    public static final String PUBLIC_INFORMATION = "information-public";
    public static final String SOLIDARITY = "solidarite-ravitaillement";
    public static final String ENERGY = "energie";
    public static final String SHELTER = "hebergement-provisoire";
    public static final String PUBLIC_WORKS = "travaux-publics";
    public static final String WATER = "eau-potable";
    public static final String EQUIPMENT = "equipements-materiels";
    public static final String TELECOMMUNICATIONS = "liaison-telecommunications";
    public static final String TRANSPORT = "transport";
    public static final String EXPERTISE = "expertise-bilan";
    public static final String GENERAL_SECRETARIAT = "secretariat-general";

    /** Compatibility name retained for old humanitarian-domain call sites; its persisted value is now the module slug. */
    public static final String HUMANITARIAN_MODULE = SOLIDARITY;

    /** Modules whose current interfaces can receive and execute a field mission. */
    public static final Set<String> MISSION_OWNER_MODULES = Set.of(
        RESCUE, PUBLIC_SAFETY, HEALTH, SOLIDARITY, SHELTER, PUBLIC_WORKS, EQUIPMENT, TRANSPORT);

    private static final Map<Integer, String> MEASURE_MODULES = Map.ofEntries(
        Map.entry(1, RESCUE), Map.entry(2, PUBLIC_SAFETY), Map.entry(3, HEALTH),
        Map.entry(4, PUBLIC_INFORMATION), Map.entry(5, SOLIDARITY), Map.entry(6, ENERGY),
        Map.entry(7, SHELTER), Map.entry(8, PUBLIC_WORKS), Map.entry(9, WATER),
        Map.entry(10, EQUIPMENT), Map.entry(11, TELECOMMUNICATIONS), Map.entry(12, TRANSPORT),
        Map.entry(13, EXPERTISE));

    public record Module(String code, String label, Role executionContext, List<String> pages,
                         Set<String> recordKinds) {
        public Module {
            pages = List.copyOf(pages);
            recordKinds = Set.copyOf(recordKinds);
        }

        /** Compatibility accessor for older architecture/tests; not an account assignment. */
        @Deprecated public Set<Role> posts() { return Set.of(executionContext); }
    }

    private static final Map<String, Module> MODULES;
    private static final Map<String, String> ROUTE_MODULE;
    private static final Map<String, String> LEGACY_CODES;
    private static final Map<Role, String> LEGACY_POST_MODULE;
    private static final Map<Role, List<String>> LEGACY_POST_MODULES;

    static {
        List<Module> rows = List.of(
            module(RESCUE, "Secours et évacuation", Role.PC02,
                pages("Tableau de bord", "Rédaction du plan", "Missions", "Équipes", "Personnel", "Évacuations", "Carte SIG", "Atlas territorial", "Atlas Tichy", "Simulation"),
                kinds("MISSION", "TEAM", "PERSON", "EVACUATION", "EXERCISE_ACK")),
            module(PUBLIC_SAFETY, "Sécurité publique", Role.PC03,
                pages("Tableau de bord", "Rédaction du plan", "Missions", "Routes", "Alertes", "Alertes historiques", "Carte SIG", "Lieux & zones", "Atlas Tichy", "Simulation"),
                kinds("MISSION", "ROAD", "ALERT", TichyGeo.FEATURE, TerritoryAtlas.NOTE)),
            module(HEALTH, "Santé et salubrité", Role.PC04,
                pages("Tableau de bord", "Rédaction du plan", "Missions", "Équipes", "Personnel", "Ressources", "Santé", "Victimes", "Parcours population", "Évacuations", "Carte SIG", "Atlas Tichy", "Simulation"),
                kinds("FACILITY", "PATIENT", "ADMISSION", CaseAssignments.KIND)),
            module(PUBLIC_INFORMATION, "Information du public", Role.PC07,
                pages("Tableau de bord", "Rédaction du plan", "Signalements", "Alertes", "Alertes historiques", "Communications", "Messages", "Simulation"),
                kinds("REPORT", "EVENT", "ALERT", TichyAlerts.CONTACT, "MESSAGE", "PIN", "RECEIPT")),
            module(SOLIDARITY, "Solidarité et ravitaillement", Role.PC06,
                pages("Espace humanitaire", "Rédaction du plan", "Ressources", "Équipes", "Missions", "Simulation"),
                kinds("RESOURCE", "TEAM", "MISSION", HumanitarianModule.TASK_KIND, HumanitarianModule.UPDATE_KIND)),
            module(ENERGY, "Énergie", Role.PC05,
                pages("Énergie", "Rédaction du plan", "Ressources", "Carte SIG", "Lieux & zones", "Atlas Tichy", "Simulation"),
                kinds("RESOURCE", "FACILITY", TichyGeo.FEATURE)),
            module(SHELTER, "Hébergement provisoire", Role.PC06,
                pages("Tableau de bord", "Rédaction du plan", "Missions", "Équipes", "Personnel", "Ressources", "Hébergement", "Évacuations", "Victimes", "Parcours population", "Carte SIG", "Atlas Tichy", "Simulation"),
                kinds("SHELTER", "EVACUATION", "PATIENT", "ADMISSION", CaseAssignments.KIND)),
            module(PUBLIC_WORKS, "Travaux publics", Role.PC05,
                pages("Rédaction du plan", "Missions", "Routes", "Ressources", "Équipes", "Carte SIG", "Lieux & zones", "Atlas Tichy", "Simulation"),
                kinds("MISSION", "ROAD", "RESOURCE", "TEAM", "PERSON", TichyGeo.FEATURE, TerritoryAtlas.NOTE)),
            module(WATER, "Eau potable", Role.PC06,
                pages("Eau potable", "Rédaction du plan", "Ressources", "Carte SIG", "Lieux & zones", "Atlas Tichy", "Simulation"),
                kinds("RESOURCE", "FACILITY", TichyGeo.FEATURE)),
            module(EQUIPMENT, "Équipements et matériels", Role.PC05,
                pages("Rédaction du plan", "Ressources", "Équipes", "Personnel", "Missions", "Simulation"),
                kinds("RESOURCE", "TEAM", "PERSON", "MISSION")),
            module(TELECOMMUNICATIONS, "Liaison et télécommunications", Role.PC07,
                pages("Communications", "Rédaction du plan", "Messages", "Alertes", "Synchronisation", "Simulation"),
                kinds("MESSAGE", "PIN", "RECEIPT", "ALERT", TichyAlerts.CONTACT)),
            module(TRANSPORT, "Transport", Role.PC03,
                pages("Rédaction du plan", "Missions", "Routes", "Évacuations", "Carte SIG", "Atlas Tichy", "Simulation"),
                kinds("MISSION", "ROAD", "EVACUATION", "TEAM", "RESOURCE")),
            module(EXPERTISE, "Expertise et bilan", Role.PC01,
                pages("Tableau de bord", "Rédaction du plan", "Journal", "Audit de sécurité", "Simulation", "Exercices historiques", "Assistant IA"),
                kinds("AUDIT_CORRECTION", TichyExercise.RUN, TichyExercise.REVIEW, TichyExercise.CHECK,
                    "EXERCISE", "EXERCISE_ACK")),
            module(GENERAL_SECRETARIAT, "Secrétariat général — rédaction", Role.PC01,
                pages("Rédaction du plan", "Gestion du plan ORSEC", "Plan ORSEC Tichy", "Plan d'urgence",
                    "Plans historiques", "Tableau de bord", "Signalements", "Événements", "Missions", "Comptes rendus",
                    "Alertes", "Alertes historiques", "Communications", "Messages", "Atlas Tichy", "Gestion des comptes", "Paramètres", "Synchronisation", "Serveur", "Simulation"),
                kinds("PLAN", TichyPlan.PLAN, TichyPlan.MEASURE, TichyPlan.DECISION, "ALERT", TichyAlerts.CONTACT,
                    ServiceRegister.KIND, "AUDIT_CORRECTION"))
        );
        LinkedHashMap<String, Module> byCode = new LinkedHashMap<>();
        rows.forEach(row -> byCode.put(row.code(), row));
        MODULES = Collections.unmodifiableMap(byCode);

        LinkedHashMap<String, String> routes = new LinkedHashMap<>();
        for (Module module : rows) for (String page : module.pages()) routes.putIfAbsent(page, module.code());
        routes.put("Rédaction du plan", GENERAL_SECRETARIAT);
        routes.put("Simulation", EXPERTISE);
        // The shared page is exposed everywhere but keeps a stable canonical route for legacy callers.
        routes.put("Assistant IA", EXPERTISE);
        ROUTE_MODULE = Collections.unmodifiableMap(routes);

        EnumMap<Role, String> oldPostModules = new EnumMap<>(Role.class);
        oldPostModules.put(Role.PC01, GENERAL_SECRETARIAT);
        oldPostModules.put(Role.PC02, RESCUE);
        oldPostModules.put(Role.PC03, PUBLIC_SAFETY);
        oldPostModules.put(Role.PC04, HEALTH);
        oldPostModules.put(Role.PC05, PUBLIC_WORKS);
        oldPostModules.put(Role.PC06, SHELTER);
        oldPostModules.put(Role.PC07, PUBLIC_INFORMATION);
        LEGACY_POST_MODULE = Collections.unmodifiableMap(oldPostModules);

        // Preserve the old bundled workspace when a stored PC post is upgraded: users can
        // still launch each new standalone module, while no post remains on the account.
        EnumMap<Role, List<String>> oldPostAssignments = new EnumMap<>(Role.class);
        oldPostAssignments.put(Role.PC01, List.of(GENERAL_SECRETARIAT, EXPERTISE));
        oldPostAssignments.put(Role.PC02, List.of(RESCUE));
        oldPostAssignments.put(Role.PC03, List.of(PUBLIC_SAFETY, TRANSPORT, EQUIPMENT, TELECOMMUNICATIONS));
        oldPostAssignments.put(Role.PC04, List.of(HEALTH, EQUIPMENT, TELECOMMUNICATIONS));
        oldPostAssignments.put(Role.PC05, List.of(PUBLIC_WORKS, ENERGY, WATER, EQUIPMENT, TELECOMMUNICATIONS));
        oldPostAssignments.put(Role.PC06, List.of(SHELTER, SOLIDARITY, WATER, TRANSPORT, TELECOMMUNICATIONS));
        oldPostAssignments.put(Role.PC07, List.of(PUBLIC_INFORMATION, TELECOMMUNICATIONS));
        LEGACY_POST_MODULES = Collections.unmodifiableMap(oldPostAssignments);

        Map<String, String> oldCodes = new HashMap<>();
        oldCodes.put("M01", GENERAL_SECRETARIAT);
        oldCodes.put("M02", PUBLIC_INFORMATION);
        oldCodes.put("M03", EXPERTISE);
        oldCodes.put("M04", PUBLIC_WORKS);
        oldCodes.put("M05", PUBLIC_INFORMATION);
        oldCodes.put("M06", RESCUE);
        oldCodes.put("M07", EQUIPMENT);
        oldCodes.put("M08", RESCUE);
        oldCodes.put("M09", HEALTH);
        oldCodes.put("M10", RESCUE);
        oldCodes.put("M11", SHELTER);
        oldCodes.put("M12", TELECOMMUNICATIONS);
        oldCodes.put("M13", EXPERTISE);
        oldCodes.put("M14", GENERAL_SECRETARIAT);
        oldCodes.put("M15", EXPERTISE);
        oldCodes.put("M16", EXPERTISE);
        oldCodes.put("M17", EXPERTISE);
        oldCodes.put("M18", GENERAL_SECRETARIAT);
        oldCodes.put("M19", SOLIDARITY);
        for (int index = 1; index <= 13; index++) oldCodes.put(measureCode(index), GENERAL_SECRETARIAT);
        LEGACY_CODES = Collections.unmodifiableMap(oldCodes);
    }

    private ModuleCatalog() { }

    private static Module module(String code, String label, Role context, List<String> pages, Set<String> kinds) {
        // Shared assistant navigation is available in every module; page access remains assignment-scoped.
        List<String> navigationPages = new ArrayList<>(pages);
        if (!navigationPages.contains("Assistant IA")) navigationPages.add("Assistant IA");
        return new Module(code, label, context, navigationPages, kinds);
    }
    private static List<String> pages(String... values) { return List.of(values); }
    private static Set<String> kinds(String... values) { return Set.of(values); }

    public static List<Module> modules() { return List.copyOf(MODULES.values()); }
    public static Optional<Module> find(String code) { return Optional.ofNullable(MODULES.get(canonicalCode(code))); }
    public static Module require(String code) {
        Module module = MODULES.get(canonicalCode(code));
        if (module == null) throw new IllegalArgumentException("Module ORSEC inconnu.");
        return module;
    }
    public static String label(String code) { return find(code).map(Module::label).orElse("Module ORSEC"); }
    public static Set<String> moduleCodes() { return MODULES.keySet(); }
    public static boolean isModule(String code) { return MODULES.containsKey(canonicalCode(code)); }
    public static boolean isMissionOwner(String code) { return MISSION_OWNER_MODULES.contains(canonicalCode(code)); }
    public static String missionOwner(Record record) {
        if (record == null || !record.kind.equals("MISSION")) return null;
        String declared = canonicalCode(record.f("module"));
        if (declared != null) return declared;
        String legacy = moduleOwner(record.owner);
        return isMissionOwner(legacy) ? legacy : null;
    }
    public static Role executionContext(String code) { return require(code).executionContext(); }

    /** Valid module choices depend on the account's security profile, never on a PC/post selector. */
    public static Set<String> allowedFor(SecurityProfile profile) {
        if (profile == null) return Set.of();
        if (profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) return Set.of(SOLIDARITY);
        if (profile == SecurityProfile.AUDITEUR) return Set.of(EXPERTISE, GENERAL_SECRETARIAT);
        return Collections.unmodifiableSet(new LinkedHashSet<>(MODULES.keySet()));
    }

    public static Set<String> defaultFor(SecurityProfile profile) {
        if (profile == null) return Set.of();
        if (profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) return Set.of(SOLIDARITY);
        if (profile == SecurityProfile.ADMINISTRATEUR) return allowedFor(profile);
        if (profile == SecurityProfile.DIRECTEUR) return Set.of(EXPERTISE, GENERAL_SECRETARIAT, PUBLIC_INFORMATION);
        if (profile == SecurityProfile.RESPONSABLE_CRISE) return Set.of(RESCUE, PUBLIC_INFORMATION, GENERAL_SECRETARIAT);
        if (profile == SecurityProfile.COORDINATEUR) return Set.of(RESCUE);
        if (profile == SecurityProfile.AUDITEUR) return Set.of(EXPERTISE);
        return Set.of();
    }

    public static boolean assignmentValid(SecurityProfile profile, Collection<String> codes) {
        if (profile == null || codes == null || codes.isEmpty()) return false;
        Set<String> allowed = allowedFor(profile);
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String code : codes) {
            String canonical = canonicalCode(code);
            if (canonical == null || !allowed.contains(canonical) || !unique.add(canonical)) return false;
        }
        return profile != SecurityProfile.PARTENAIRE_HUMANITAIRE || unique.equals(Set.of(SOLIDARITY));
    }

    /** Legacy overloads remain only to read old clients/data; new account provisioning does not accept a post. */
    @Deprecated public static Set<String> allowedFor(Role legacyPost) { return allowedFor(SecurityProfile.RESPONSABLE_CRISE); }
    @Deprecated public static Set<String> allowedFor(SecurityProfile profile, Role ignoredLegacyPost) { return allowedFor(profile); }
    @Deprecated public static Set<String> defaultFor(SecurityProfile profile, Role ignoredLegacyPost) { return defaultFor(profile); }
    @Deprecated public static boolean assignmentValid(SecurityProfile profile, Role ignoredLegacyPost, Collection<String> codes) {
        return assignmentValid(profile, codes);
    }

    /** Map old account post/module data into least-surprise module assignments before the old post field is discarded. */
    public static List<String> migrateLegacyAssignments(SecurityProfile profile, Role oldPost, Collection<String> oldCodes) {
        if (profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) return List.of(SOLIDARITY);
        boolean hadLegacyHumanitarianMeasure = oldCodes != null && oldCodes.stream()
            .filter(Objects::nonNull)
            .anyMatch(code -> code.trim().equalsIgnoreCase(measureCode(5)));
        LinkedHashSet<String> migrated = new LinkedHashSet<>();
        if (oldCodes != null) for (String code : oldCodes) {
            String canonical = canonicalCode(code);
            if (canonical != null && MODULES.containsKey(canonical)) migrated.add(canonical);
            else {
                String mapped = LEGACY_CODES.get(Objects.toString(code, "").toUpperCase(Locale.ROOT));
                if (mapped != null) migrated.add(mapped);
            }
        }
        if (oldPost != null) migrated.addAll(legacyModulesFor(oldPost));
        // Earlier humanitarian accounts carried the numeric Measure 05 assignment. Preserve its
        // access as the canonical Solidarity module when migrating command accounts off PC posts.
        if (hadLegacyHumanitarianMeasure && profile == SecurityProfile.RESPONSABLE_CRISE
            && oldPost != null && Set.of(Role.PC01, Role.PC06).contains(oldPost)) migrated.add(SOLIDARITY);
        migrated.retainAll(allowedFor(profile));
        if (migrated.isEmpty()) migrated.addAll(defaultFor(profile));
        return List.copyOf(migrated);
    }

    /** Select the internal legacy domain actor for old persisted record validators; it is not an account assignment. */
    public static Role legacyRoleFor(Collection<String> modules) {
        if (modules != null) for (String code : modules) {
            Module module = MODULES.get(canonicalCode(code));
            if (module != null) return module.executionContext();
        }
        return Role.PC01;
    }
    public static Role legacyRoleFor(String module) { return executionContext(module); }
    public static String legacyModuleFor(Role role) { return LEGACY_POST_MODULE.getOrDefault(role, GENERAL_SECRETARIAT); }
    public static List<String> legacyModulesFor(Role role) { return LEGACY_POST_MODULES.getOrDefault(role, List.of(GENERAL_SECRETARIAT)); }

    /** Convert a historical record owner value into a module identity for migrations and legacy rows. */
    public static String moduleOwner(String owner) {
        if (owner == null || owner.isBlank()) return "";
        String canonical = canonicalCode(owner);
        if (canonical != null) return canonical;
        try { return legacyModuleFor(Role.valueOf(owner.trim().toUpperCase(Locale.ROOT))); }
        catch (RuntimeException ignored) { return owner.trim(); }
    }

    public static String canonicalCode(String code) {
        if (code == null) return null;
        String normalized = code.trim().toLowerCase(Locale.ROOT);
        if (MODULES.containsKey(normalized)) return normalized;
        return LEGACY_CODES.get(code.trim().toUpperCase(Locale.ROOT));
    }

    public static String measureCode(int measure) { return String.format(Locale.ROOT, "TICHY_MEASURE_%02d", measure); }
    public static String measureModule(int measure) {
        String module = MEASURE_MODULES.get(measure);
        if (module == null) throw new IllegalArgumentException("Mesure ORSEC sans module correspondant.");
        return module;
    }
    public static List<String> measureModules() {
        return java.util.stream.IntStream.rangeClosed(1, MEASURE_MODULES.size())
            .mapToObj(MEASURE_MODULES::get).toList();
    }
    public static int measureIndex(String moduleCode) {
        String canonical = moduleForLegacyMeasure(moduleCode);
        if (canonical == null) return 0;
        return MEASURE_MODULES.entrySet().stream().filter(entry -> entry.getValue().equals(canonical))
            .map(Map.Entry::getKey).findFirst().orElse(0);
    }
    /** Convert a historical plan-measure number or TICHY_MEASURE_xx code to its module slug. */
    public static String moduleForLegacyMeasure(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        String numeric = normalized.startsWith("TICHY_MEASURE_")
            ? normalized.substring("TICHY_MEASURE_".length()) : normalized;
        try { return MEASURE_MODULES.get(Integer.parseInt(numeric)); }
        catch (NumberFormatException ignored) { return canonicalCode(value); }
    }

    /** Resolve the module identity of both a migrated measure and an older numeric/post record. */
    public static String moduleForMeasure(Record measure) {
        if (measure == null) return null;
        if (!measure.f("module").isBlank()) return moduleForLegacyMeasure(measure.f("module"));
        String module = moduleForLegacyMeasure(measure.f("code"));
        if (module != null) return module;
        String owner = moduleOwner(measure.f("post"));
        return isModule(owner) ? owner : null;
    }

    /** Resolve the service identity from new slugs or old numeric register codes. */
    public static String moduleForServiceRegister(Record register) {
        if (register == null) return null;
        if (!register.f("module").isBlank()) return moduleForLegacyMeasure(register.f("module"));
        String owner = moduleOwner(register.owner);
        return isModule(owner) ? owner : null;
    }

    /** Expand canonical module and historical PC-role recipients into the module audience they represent. */
    public static Set<String> planRecipientModules(String raw) {
        if (raw == null || raw.isBlank()) return Set.of();
        LinkedHashSet<String> modules = new LinkedHashSet<>();
        EnumSet<Role> legacyAudience = EnumSet.noneOf(Role.class);
        for (String value : raw.split(",")) try {
            legacyAudience.add(Role.valueOf(value.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ignored) { }
        boolean fullLegacyAudience = legacyAudience.containsAll(EnumSet.allOf(Role.class));
        EnumSet<Role> legacyWorkshopContributors = EnumSet.of(
            Role.PC02, Role.PC03, Role.PC04, Role.PC05, Role.PC06);
        if (legacyAudience.equals(legacyWorkshopContributors))
            return Collections.unmodifiableSet(new LinkedHashSet<>(measureModules()));
        for (String value : raw.split(",")) {
            String recipient = value.trim();
            if (recipient.isEmpty()) continue;
            String canonical = moduleForLegacyMeasure(recipient);
            if (canonical != null && isModule(canonical)) {
                modules.add(canonical);
                continue;
            }
            try {
                Role legacy = Role.valueOf(recipient.toUpperCase(Locale.ROOT));
                if (legacy == Role.PC01) {
                    modules.add(GENERAL_SECRETARIAT);
                    if (fullLegacyAudience) modules.add(EXPERTISE);
                } else modules.addAll(legacyModulesFor(legacy));
            } catch (IllegalArgumentException ignored) { }
        }
        return Collections.unmodifiableSet(modules);
    }

    /** Store a new plan-message recipient list as canonical module slugs. */
    public static String canonicalPlanRecipients(String raw) {
        return String.join(",", planRecipientModules(raw));
    }

    public static boolean reachesAllMeasureModules(String raw) {
        return planRecipientModules(raw).containsAll(measureModules());
    }

    /** Recognize a historical broadcast explicitly addressed to every old PC role. */
    public static boolean hasFullLegacyPlanAudience(String raw) {
        if (raw == null || raw.isBlank()) return false;
        EnumSet<Role> roles = EnumSet.noneOf(Role.class);
        for (String value : raw.split(",")) try {
            roles.add(Role.valueOf(value.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ignored) { }
        return roles.containsAll(EnumSet.allOf(Role.class));
    }

    /** Check canonical module ownership while allowing records created under a bundled legacy PC role. */
    public static boolean recordBelongsToModule(Record record, String moduleCode) {
        String target = moduleForLegacyMeasure(moduleCode);
        if (record == null || target == null) return false;
        if (!record.f("module").isBlank()) {
            String declared = moduleForLegacyMeasure(record.f("module"));
            if (declared != null && isModule(declared)) return target.equals(declared);
        }
        String owner = canonicalCode(record.owner);
        if (owner != null) return target.equals(owner);
        try {
            Role legacyOwner = Role.valueOf(Objects.toString(record.owner, "").trim().toUpperCase(Locale.ROOT));
            return legacyModulesFor(legacyOwner).contains(target);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    public static String routeModule(String page) { return ROUTE_MODULE.get(page); }
    public static List<String> routeModules(Collection<String> routes) {
        if (routes == null) return List.of();
        return routes.stream().map(ROUTE_MODULE::get).filter(Objects::nonNull).distinct().collect(Collectors.toList());
    }

    public static boolean hasModule(AccountService.Account account, String code) {
        String target = canonicalCode(code);
        return account != null && target != null && account.modules != null && account.modules.stream()
            .map(ModuleCatalog::canonicalCode).anyMatch(target::equals);
    }
    public static boolean hasModule(AccountSession session, String code) {
        String target = canonicalCode(code);
        return session != null && target != null && session.modules().stream()
            .map(ModuleCatalog::canonicalCode).anyMatch(target::equals);
    }

    public static List<String> routes(AccountService.Account account) {
        if (account == null || account.modules == null) return List.of();
        return account.modules.stream().map(ModuleCatalog::canonicalCode).map(MODULES::get).filter(Objects::nonNull)
            .flatMap(module -> module.pages().stream()).distinct().toList();
    }
    public static List<String> routes(AccountSession session) {
        if (session == null) return List.of();
        return session.modules().stream().map(ModuleCatalog::canonicalCode).map(MODULES::get).filter(Objects::nonNull)
            .flatMap(module -> module.pages().stream()).distinct().toList();
    }

    public static String moduleForRecord(Record record) {
        if (record == null) return null;
        if (record.kind.equals("MISSION")) {
            String owner = missionOwner(record);
            if (owner != null) return owner;
        }
        if (Set.of("TEAM", "PERSON", "RESOURCE", "FACILITY", "SHELTER", "EXERCISE_ACK").contains(record.kind)) {
            String declared = canonicalCode(record.f("module"));
            if (declared != null) return declared;
        }
        return switch (record.kind) {
            case "REPORT", "EVENT" -> PUBLIC_INFORMATION;
            case "MISSION" -> RESCUE;
            case "TEAM", "PERSON" -> RESCUE;
            case "RESOURCE" -> EQUIPMENT;
            case "ROAD", TichyGeo.FEATURE, TerritoryAtlas.NOTE -> PUBLIC_WORKS;
            case "FACILITY", "PATIENT", "ADMISSION", CaseAssignments.KIND -> HEALTH;
            case "EVACUATION", "SHELTER" -> SHELTER;
            case "PLAN", TichyPlan.PLAN, TichyPlan.MEASURE, TichyPlan.DECISION -> GENERAL_SECRETARIAT;
            case "ALERT", TichyAlerts.CONTACT -> PUBLIC_INFORMATION;
            case "MESSAGE", "PIN", "RECEIPT" -> TELECOMMUNICATIONS;
            case ServiceRegister.KIND -> GENERAL_SECRETARIAT;
            case TichyExercise.RUN, TichyExercise.REVIEW, TichyExercise.CHECK, "EXERCISE", "EXERCISE_ACK" -> EXPERTISE;
            case HumanitarianModule.TASK_KIND, HumanitarianModule.UPDATE_KIND -> SOLIDARITY;
            case "AUDIT_CORRECTION" -> EXPERTISE;
            default -> null;
        };
    }

    public static Set<String> modulesForRecord(Record record) {
        if (record == null) return Set.of();
        if (record.kind.equals("MESSAGE") && !record.f("workPlan").isBlank()) {
            LinkedHashSet<String> planAudience = new LinkedHashSet<>();
            planAudience.add(GENERAL_SECRETARIAT);
            addModuleIdentity(planAudience, record.f("module"));
            addModuleIdentity(planAudience, record.f("provider"));
            planAudience.addAll(planRecipientModules(record.f("recipients")));
            return Collections.unmodifiableSet(planAudience);
        }
        LinkedHashSet<String> modules = new LinkedHashSet<>();
        String primary = moduleForRecord(record);
        if (primary != null) modules.add(primary);
        if (record.kind.equals(TichyPlan.MEASURE)) {
            String owner = moduleForMeasure(record);
            if (owner != null) modules.add(owner);
        } else if (record.kind.equals(ServiceRegister.KIND)) {
            String owner = moduleForServiceRegister(record);
            if (owner != null) modules.add(owner);
        } else if (record.kind.equals("MESSAGE") && !record.f("workPlan").isBlank()) {
            String owner = moduleForLegacyMeasure(record.f("module"));
            if (owner != null) modules.add(owner);
        }
        for (Module module : MODULES.values()) {
            if (module.recordKinds().contains(record.kind)) modules.add(module.code());
        }
        if (Set.of("MISSION", "TEAM", "PERSON", "RESOURCE", "FACILITY", "SHELTER", "EXERCISE_ACK").contains(record.kind)) {
            String declared = canonicalCode(record.f("module"));
            if (declared != null) modules.add(declared);
        }
        switch (record.kind) {
            case "REPORT" -> modules.add(GENERAL_SECRETARIAT); // Command may review reports without owning their intake.
            case "EVENT" -> modules.addAll(MODULES.keySet()); // Shared incident context; write rules remain module-specific.
            case "MISSION" -> {
                modules.addAll(MISSION_OWNER_MODULES);
                modules.add(GENERAL_SECRETARIAT);
            }
            case "EXERCISE", "EXERCISE_ACK" -> modules.addAll(MODULES.keySet());
            case "RESOURCE" -> modules.addAll(Set.of(SOLIDARITY, ENERGY, PUBLIC_WORKS, WATER, EQUIPMENT));
            case "TEAM", "PERSON" -> modules.addAll(Set.of(RESCUE, SOLIDARITY, PUBLIC_WORKS, EQUIPMENT, TRANSPORT));
            case "EVACUATION", "PATIENT", "ADMISSION" -> modules.addAll(Set.of(HEALTH, SHELTER, RESCUE));
            case "FACILITY" -> modules.addAll(Set.of(HEALTH, SHELTER, WATER, ENERGY));
            case "SHELTER" -> modules.addAll(Set.of(HEALTH, SHELTER, WATER, ENERGY));
            case "ROAD" -> modules.addAll(Set.of(PUBLIC_SAFETY, PUBLIC_WORKS, TRANSPORT));
            case "MESSAGE", "ALERT" -> modules.addAll(Set.of(PUBLIC_INFORMATION, TELECOMMUNICATIONS, GENERAL_SECRETARIAT));
            default -> { }
        }
        return Collections.unmodifiableSet(modules);
    }

    private static void addModuleIdentity(Set<String> modules, String identity) {
        String canonical = moduleForLegacyMeasure(identity);
        if (canonical != null && isModule(canonical)) modules.add(canonical);
    }

    /** Modules allowed to submit changes; read access is intentionally broader for shared incident context. */
    public static Set<String> writableModulesForRecord(Record record) {
        if (record == null) return Set.of();
        LinkedHashSet<String> writable = new LinkedHashSet<>(modulesForRecord(record));
        switch (record.kind) {
            case "EVENT" -> writable.retainAll(Set.of(GENERAL_SECRETARIAT, EXPERTISE));
            case "MISSION" -> {
                String owner = missionOwner(record);
                Set<String> allowed = new LinkedHashSet<>();
                if (owner == null) allowed.addAll(MISSION_OWNER_MODULES);
                else if (isMissionOwner(owner)) allowed.add(owner);
                allowed.add(GENERAL_SECRETARIAT);
                writable.retainAll(allowed);
            }
            case "TEAM", "PERSON", "RESOURCE" -> {
                String owner = canonicalCode(record.f("module"));
                if (owner != null) writable.retainAll(Set.of(owner));
            }
            case "FACILITY" -> writable.retainAll(Set.of(HEALTH, GENERAL_SECRETARIAT));
            case "SHELTER" -> writable.retainAll(Set.of(SHELTER, GENERAL_SECRETARIAT));
            case "EVACUATION" -> writable.retainAll(Set.of(RESCUE, SHELTER, TRANSPORT, GENERAL_SECRETARIAT));
            case "PATIENT" -> writable.retainAll(Set.of(RESCUE, HEALTH));
            case "ADMISSION" -> writable.retainAll(Set.of(HEALTH, SHELTER));
            case CaseAssignments.KIND -> writable.retainAll(Set.of(RESCUE, HEALTH, SHELTER, GENERAL_SECRETARIAT));
            case ServiceRegister.KIND -> {
                String owner = moduleForServiceRegister(record);
                writable.retainAll(owner == null ? Set.of() : Set.of(owner));
            }
            case HumanitarianModule.TASK_KIND, HumanitarianModule.UPDATE_KIND -> writable.retainAll(Set.of(SOLIDARITY));
            case TichyPlan.MEASURE -> {
                String owner = moduleForMeasure(record);
                Set<String> allowed = new LinkedHashSet<>();
                if (owner != null) allowed.add(owner);
                allowed.add(GENERAL_SECRETARIAT);
                writable.retainAll(allowed);
            }
            case "PLAN", TichyPlan.PLAN, TichyPlan.DECISION -> writable.retainAll(Set.of(GENERAL_SECRETARIAT));
            case "AUDIT_CORRECTION", TichyExercise.RUN, TichyExercise.REVIEW, TichyExercise.CHECK,
                 "EXERCISE" -> writable.retainAll(Set.of(EXPERTISE));
            case "EXERCISE_ACK" -> {
                String module = canonicalCode(record.f("module"));
                writable.retainAll(module == null ? Set.of(EXPERTISE) : Set.of(module));
            }
            case "REPORT" -> writable.retainAll(Set.of(PUBLIC_INFORMATION));
            case "MESSAGE" -> {
                if (!record.f("workPlan").isBlank()) {
                    String owner = moduleForLegacyMeasure(record.f("module"));
                    Set<String> allowed = new LinkedHashSet<>(Set.of(GENERAL_SECRETARIAT));
                    if (owner != null) allowed.add(owner);
                    writable.retainAll(allowed);
                } else writable.retainAll(Set.of(PUBLIC_INFORMATION, TELECOMMUNICATIONS, GENERAL_SECRETARIAT));
            }
            case "PIN", "RECEIPT" ->
                writable.retainAll(Set.of(PUBLIC_INFORMATION, TELECOMMUNICATIONS, GENERAL_SECRETARIAT));
            case "ALERT" -> writable.retainAll(TichyAlerts.tracked(record)
                ? Set.of(GENERAL_SECRETARIAT)
                : Set.of(PUBLIC_SAFETY, PUBLIC_INFORMATION, TELECOMMUNICATIONS));
            case TichyAlerts.CONTACT -> writable.retainAll(Set.of(GENERAL_SECRETARIAT));
            default -> { }
        }
        return Collections.unmodifiableSet(writable);
    }

    public static boolean canOpenModule(AccountSession session, String code) {
        String canonical = canonicalCode(code);
        return session != null && canonical != null && allowedFor(session.profile()).contains(canonical)
            && session.modules().stream().map(ModuleCatalog::canonicalCode).anyMatch(canonical::equals);
    }
    public static boolean canOpenPage(AccountService.Account account, String page) {
        if (account == null || page == null) return false;
        if (page.equals("Gestion des comptes")) return account.profile == SecurityProfile.ADMINISTRATEUR
            && hasModule(account, GENERAL_SECRETARIAT);
        if (page.equals("Audit de sécurité") || page.equals("Journal")) return hasModule(account, EXPERTISE)
            && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR, SecurityProfile.AUDITEUR).contains(account.profile);
        if (page.equals("Synchronisation") || page.equals("Paramètres")) return account.modules != null && !account.modules.isEmpty();
        if (page.equals("Mon service")) return account.profile != SecurityProfile.PARTENAIRE_HUMANITAIRE
            && account.modules != null && account.modules.stream().map(ModuleCatalog::canonicalCode)
                .filter(Objects::nonNull).anyMatch(code -> measureIndex(code) > 0 && hasModule(account, code));
        if (page.equals("Rédaction du plan") && account.profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) return false;
        return account.modules != null && MODULES.values().stream()
            .anyMatch(module -> module.pages().contains(page) && hasModule(account, module.code()));
    }
    public static boolean canOpenPage(AccountSession session, String page) {
        if (session == null || page == null) return false;
        if (page.equals("Gestion des comptes")) return session.profile() == SecurityProfile.ADMINISTRATEUR
            && hasModule(session, GENERAL_SECRETARIAT);
        if (page.equals("Audit de sécurité") || page.equals("Journal")) return hasModule(session, EXPERTISE)
            && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR, SecurityProfile.AUDITEUR).contains(session.profile());
        if (page.equals("Synchronisation") || page.equals("Paramètres")) return !session.modules().isEmpty();
        if (page.equals("Mon service")) return session.profile() != SecurityProfile.PARTENAIRE_HUMANITAIRE
            && session.modules().stream().map(ModuleCatalog::canonicalCode).filter(Objects::nonNull)
                .anyMatch(code -> measureIndex(code) > 0 && hasModule(session, code));
        if (page.equals("Rédaction du plan") && session.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE) return false;
        return MODULES.values().stream()
            .anyMatch(module -> module.pages().contains(page) && hasModule(session, module.code()));
    }

    public static boolean canSeeRecord(AccountSession session, Record record) {
        return PermissionPolicy.canRead(session, record);
    }
}
