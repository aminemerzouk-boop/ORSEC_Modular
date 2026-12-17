package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;

import java.util.*;
import java.util.stream.Collectors;

/**
 * The assignable module catalogue. M01-M18 are Cahier modules and M19 is the
 * standalone humanitarian coordination module. Tichy measure assignments are
 * deliberately namespaced separately (measure 05 is not module M05, Alerts).
 */
public final class ModuleCatalog {
    public record Module(String code, String label, Set<Role> posts, List<String> pages) {
        public Module {
            posts = Set.copyOf(posts);
            pages = List.copyOf(pages);
        }
    }

    public static final String HUMANITARIAN_MODULE = "M19";
    private static final Set<Role> ALL = EnumSet.allOf(Role.class);
    private static final Set<Role> COMMAND_AND_SERVICES = EnumSet.range(Role.PC01, Role.PC06);
    private static final Map<String, Module> MODULES;
    private static final Map<Role, Set<String>> BY_POST;
    private static final Map<String, String> ROUTE_MODULE;

    static {
        List<Module> modules = List.of(
            module("M01", "Tableau de bord", ALL, "Tableau de bord"),
            module("M02", "Événements et signalements", posts(Role.PC01, Role.PC07), "Signalements", "Événements"),
            module("M03", "Gravité et validation", posts(Role.PC01), "Événements"),
            module("M04", "Cartographie SIG", ALL, "Atlas territorial", "Atlas Tichy", "Carte SIG", "Carte historique de Béjaïa", "Lieux & zones"),
            module("M05", "Alertes", ALL, "Alertes", "Alertes historiques"),
            module("M06", "Personnel et équipes", COMMAND_AND_SERVICES, "Équipes", "Personnel"),
            module("M07", "Moyens et ressources", COMMAND_AND_SERVICES, "Ressources"),
            module("M08", "Missions", COMMAND_AND_SERVICES, "Missions", "Comptes rendus"),
            module("M09", "Victimes et parcours", posts(Role.PC01, Role.PC02, Role.PC04, Role.PC06), "Santé", "Victimes", "Parcours population"),
            module("M10", "Évacuations", posts(Role.PC01, Role.PC06), "Évacuations"),
            module("M11", "Centres d’accueil", posts(Role.PC01, Role.PC06), "Hébergement"),
            module("M12", "Communications", ALL, "Communications", "Messages"),
            module("M13", "Journal et audit", ALL, "Journal", "Audit de sécurité"),
            module("M14", "Plans ORSEC", COMMAND_AND_SERVICES, "Rédaction du plan", "Gestion du plan ORSEC", "Plan ORSEC Tichy", "Plan d'urgence", "Plans historiques"),
            module("M15", "Scénarios", ALL, "Simulation"),
            module("M16", "Exercices", ALL, "Simulation", "Exercices historiques"),
            module("M17", "Documents et IA locale", ALL, "Assistant IA"),
            module("M18", "Services techniques PC07", posts(Role.PC07), "Serveur"),
            module(HUMANITARIAN_MODULE, "Coordination humanitaire", posts(Role.PC01, Role.PC06), "Espace humanitaire")
        );
        LinkedHashMap<String, Module> byCode = new LinkedHashMap<>();
        modules.forEach(module -> byCode.put(module.code(), module));
        MODULES = Collections.unmodifiableMap(byCode);

        EnumMap<Role, Set<String>> postModules = new EnumMap<>(Role.class);
        for (Role post : Role.values()) {
            LinkedHashSet<String> codes = new LinkedHashSet<>();
            for (Module module : modules) if (module.posts().contains(post)) codes.add(module.code());
            postModules.put(post, Collections.unmodifiableSet(codes));
        }
        BY_POST = Collections.unmodifiableMap(postModules);

        LinkedHashMap<String, String> routes = new LinkedHashMap<>();
        for (Module module : modules) {
            for (String page : module.pages()) routes.putIfAbsent(page, module.code());
        }
        ROUTE_MODULE = Collections.unmodifiableMap(routes);
    }

    private ModuleCatalog() { }

    private static Module module(String code, String label, Set<Role> posts, String... pages) {
        return new Module(code, label, posts, List.of(pages));
    }

    private static Set<Role> posts(Role... posts) {
        return EnumSet.copyOf(List.of(posts));
    }

    public static List<Module> modules() {
        return List.copyOf(MODULES.values());
    }

    public static Set<String> allowedFor(Role post) {
        LinkedHashSet<String> result = new LinkedHashSet<>(BY_POST.getOrDefault(post, Set.of()));
        // PC01 is the coordinating post and may be assigned service-measure
        // consultation/workspaces in addition to its command modules.
        if (post == Role.PC01) {
            for (int i = 1; i <= 13; i++) result.add(measureCode(i));
        } else {
            for (int i = 1; i <= 13; i++) {
                if (measurePost(i) == post) result.add(measureCode(i));
            }
        }
        return Collections.unmodifiableSet(result);
    }

    /** Filter post modules through the security-profile assignment boundary. */
    public static Set<String> allowedFor(SecurityProfile profile, Role post) {
        if (profile == null || post == null) return Set.of();
        if (profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            return post == Role.PC06 ? Set.of(HUMANITARIAN_MODULE) : Set.of();
        }
        LinkedHashSet<String> result = new LinkedHashSet<>(allowedFor(post));
        if (profile != SecurityProfile.RESPONSABLE_CRISE) result.remove(HUMANITARIAN_MODULE);
        return Collections.unmodifiableSet(result);
    }

    public static Set<String> defaultFor(SecurityProfile profile, Role post) {
        if (profile == SecurityProfile.PARTENAIRE_HUMANITAIRE && post != Role.PC06) {
            throw new IllegalArgumentException("Le partenaire humanitaire est rattaché au PC06.");
        }
        return allowedFor(profile, post);
    }

    public static boolean assignmentValid(SecurityProfile profile, Role post, Collection<String> codes) {
        if (profile == null || post == null || codes == null || codes.isEmpty()) return false;
        Set<String> allowed = allowedFor(profile, post);
        LinkedHashSet<String> unique = new LinkedHashSet<>(codes);
        if (unique.size() != codes.size() || unique.stream().anyMatch(code -> code == null || !allowed.contains(code))) return false;
        if (profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            return post == Role.PC06 && unique.equals(Set.of(HUMANITARIAN_MODULE));
        }
        return true;
    }

    public static String measureCode(int measure) {
        return String.format(Locale.ROOT, "TICHY_MEASURE_%02d", measure);
    }

    private static Role measurePost(int measure) {
        return Role.valueOf(TichyPlan.baseMeasure(TichyPlan.REFERENCE, measure).f("post"));
    }

    public static boolean hasModule(AccountService.Account account, String code) {
        return account != null && account.modules != null && account.modules.contains(code);
    }

    public static boolean hasModule(AccountSession session, String code) {
        return session != null && session.modules().contains(code);
    }

    public static String routeModule(String page) {
        return ROUTE_MODULE.get(page);
    }

    public static List<String> routes(AccountService.Account account) {
        if (account == null || account.modules == null) return List.of();
        return account.modules.stream().map(MODULES::get).filter(Objects::nonNull)
            .flatMap(module -> module.pages().stream()).distinct().toList();
    }

    public static List<String> routes(AccountSession session) {
        if (session == null) return List.of();
        return session.modules().stream().map(MODULES::get).filter(Objects::nonNull)
            .flatMap(module -> module.pages().stream()).distinct().toList();
    }

    public static String moduleForRecord(Record record) {
        if (record == null) return null;
        return switch (record.kind) {
            case "REPORT", "EVENT" -> "M02";
            case "MISSION" -> "M08";
            case "TEAM", "PERSON" -> "M06";
            case "RESOURCE" -> "M07";
            case "ROAD", TichyGeo.FEATURE, TerritoryAtlas.NOTE -> "M04";
            case "FACILITY", "PATIENT", "ADMISSION", CaseAssignments.KIND -> "M09";
            case "EVACUATION" -> "M10";
            case "SHELTER" -> "M11";
            case "PLAN", TichyPlan.PLAN, TichyPlan.MEASURE, TichyPlan.DECISION -> "M14";
            case "ALERT", TichyAlerts.CONTACT -> "M05";
            case "MESSAGE", "PIN", "RECEIPT" -> "M12";
            case ServiceRegister.KIND -> measureCode(parseMeasure(record.f("module")));
            case TichyExercise.RUN, TichyExercise.REVIEW, TichyExercise.CHECK, "EXERCISE", "EXERCISE_ACK" -> "M16";
            case HumanitarianModule.TASK_KIND, HumanitarianModule.UPDATE_KIND -> HUMANITARIAN_MODULE;
            case "AUDIT_CORRECTION" -> "M13";
            default -> null;
        };
    }

    private static int parseMeasure(String value) {
        try {
            int measure = Integer.parseInt(value);
            return measure >= 1 && measure <= 13 ? measure : -1;
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    public static boolean canOpenPage(AccountService.Account account, String page) {
        if (account == null || page == null) return false;
        if (page.equals("Gestion des comptes")) return account.profile == SecurityProfile.ADMINISTRATEUR;
        if (page.equals("Audit de sécurité") || page.equals("Journal")) return account.modules != null && account.modules.contains("M13")
            && (account.profile == SecurityProfile.ADMINISTRATEUR || account.profile == SecurityProfile.DIRECTEUR
                || account.profile == SecurityProfile.AUDITEUR);
        if (page.equals("Espace humanitaire")) {
            if (!hasModule(account, HUMANITARIAN_MODULE)) return false;
            return account.profile == SecurityProfile.PARTENAIRE_HUMANITAIRE && account.post == Role.PC06
                || account.profile == SecurityProfile.RESPONSABLE_CRISE
                    && Set.of(Role.PC01, Role.PC06).contains(account.post);
        }
        if (page.equals("Synchronisation") || page.equals("Paramètres")) return account.modules != null && !account.modules.isEmpty();
        if (page.equals("Mon service")) return account.modules != null
            && account.modules.stream().anyMatch(codeValue -> codeValue.startsWith("TICHY_MEASURE_"));
        return account.modules != null && MODULES.values().stream()
            .anyMatch(module -> module.pages().contains(page) && module.posts().contains(account.post)
                && account.modules.contains(module.code()));
    }

    public static boolean canOpenPage(AccountSession session, String page) {
        if (session == null || page == null) return false;
        if (page.equals("Gestion des comptes")) return session.profile() == SecurityProfile.ADMINISTRATEUR;
        if (page.equals("Audit de sécurité") || page.equals("Journal")) return ModuleCatalog.hasModule(session, "M13")
            && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR, SecurityProfile.AUDITEUR).contains(session.profile());
        if (page.equals("Espace humanitaire")) {
            if (!ModuleCatalog.hasModule(session, HUMANITARIAN_MODULE)) return false;
            return session.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE && session.post() == Role.PC06
                || session.profile() == SecurityProfile.RESPONSABLE_CRISE
                    && Set.of(Role.PC01, Role.PC06).contains(session.post());
        }
        if (session.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            return page.equals("Synchronisation") && ModuleCatalog.hasModule(session, HUMANITARIAN_MODULE);
        }
        if (page.equals("Synchronisation") || page.equals("Paramètres")) return !session.modules().isEmpty();
        if (page.equals("Mon service")) return session.modules().stream().anyMatch(value -> value.startsWith("TICHY_MEASURE_"));
        return MODULES.values().stream().anyMatch(module -> module.pages().contains(page)
            && module.posts().contains(session.post()) && session.modules().contains(module.code()));
    }

    public static List<String> routeModules(Collection<String> routes) {
        if (routes == null) return List.of();
        return routes.stream().map(ROUTE_MODULE::get).filter(Objects::nonNull).distinct().collect(Collectors.toList());
    }
}
