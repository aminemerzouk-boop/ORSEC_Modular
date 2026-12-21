package dz.orsec.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Versioned, data-only exercise script. Imported JSON is bounded and validated before it can
 * reach the shared demo service; it never contains executable code or operational commands.
 */
public final class SimulationScenario {
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_JSON_BYTES = 48 * 1024;
    private static final int MAX_JSON_NESTING = 32;
    private static final String SAMPLE_RESOURCE =
        "/dz/orsec/core/simulation/scenarios/protection-civile-feux-foret.json";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Pattern SCENARIO_ID = Pattern.compile("[a-z0-9][a-z0-9-]{2,29}");
    private static final Pattern ENTITY_ID = Pattern.compile("[a-z0-9][a-z0-9-]{1,31}");
    private static final Set<String> RECORD_KINDS = Set.of(
        "REPORT", "EVENT", "MISSION", "PATIENT", "ADMISSION", "EVACUATION", "ROAD", "MESSAGE",
        "RESOURCE", "TEAM", "FACILITY", "SHELTER");

    public int schemaVersion = SCHEMA_VERSION;
    public String id = "";
    public String title = "";
    public String language = "fr-DZ";
    public String source = "";
    public boolean exerciseOnly = true;
    public String hazardType = "";
    public String description = "";
    public String area = "";
    public int durationMinutes;
    public String safetyNotice = "";
    public Weather weather = new Weather();
    public List<ModuleParticipation> modules = new ArrayList<>();
    public List<String> objectives = new ArrayList<>();
    public List<Zone> zones = new ArrayList<>();
    public List<PopulationGroup> populationGroups = new ArrayList<>();
    public List<TeamTemplate> teams = new ArrayList<>();
    public List<ResourceTemplate> resources = new ArrayList<>();
    public List<FacilityTemplate> facilities = new ArrayList<>();
    public List<ShelterTemplate> shelters = new ArrayList<>();
    public List<ReportTemplate> reports = new ArrayList<>();
    public List<EventTemplate> events = new ArrayList<>();
    public List<MissionTemplate> missions = new ArrayList<>();
    public List<TimelineStep> timeline = new ArrayList<>();
    public List<String> successCriteria = new ArrayList<>();
    public List<String> debriefQuestions = new ArrayList<>();
    public List<String> facilitatorNotes = new ArrayList<>();

    public static final class Weather {
        public String summary = "";
        public String wind = "";
        public String temperature = "";
        public String conditions = "";
    }

    public static final class ModuleParticipation {
        public String code = "";
        public boolean required;
        public String responsibility = "";
    }

    public static final class Zone {
        public String id = "";
        public String name = "";
        public String posture = "";
        public String location = "";
        public String objective = "";
        public String notes = "";
    }

    /** Kind is casualty, evacuees, exposed, or other. Casualty counts can be turned into anonymous demo drafts. */
    public static final class PopulationGroup {
        public String id = "";
        public String label = "";
        public String kind = "other";
        public int count;
        public String triage = "";
        public String needs = "";
        public String injuryProfile = "";
        public String missionRef = "";
        public String notes = "";
    }

    /** A team is seeded only when people is explicitly present in the JSON. */
    public static final class TeamTemplate {
        public String id = "";
        public String name = "";
        public String module = "";
        public Integer people;
        public String specialty = "";
        public String notes = "";
    }

    /** A resource is seeded only when quantity is explicitly present. Null means not specified. */
    public static final class ResourceTemplate {
        public String id = "";
        public String title = "";
        public String module = "";
        public String category = "";
        public Integer quantity;
        public String unit = "unité";
        public String notes = "";
    }

    public static final class FacilityTemplate {
        public String id = "";
        public String title = "";
        public String module = ModuleCatalog.HEALTH;
        public Integer capacity;
        public Integer occupied;
        public String notes = "";
    }

    public static final class ShelterTemplate {
        public String id = "";
        public String title = "";
        public String module = ModuleCatalog.SHELTER;
        public Integer capacity;
        public Integer occupied;
        public String notes = "";
    }

    public static final class ReportTemplate {
        public String id = "";
        public String title = "";
        public String source = "";
        public int minutesFromStart;
        public String area = "";
        public String detail = "";
        public String reliability = "";
        public int personsAtRisk;
        public int injured;
        public String injuryProfile = "";
        public String eventRef = "";
    }

    public static final class EventTemplate {
        public String id = "";
        public String title = "";
        /** Must be one of the application's supported incident types (e.g. Incendie). */
        public String type = "";
        public String phase = "Intervention";
        public String area = "";
        public String detail = "";
        public int severity;
        public List<String> reportRefs = new ArrayList<>();
        public List<String> activationPlans = new ArrayList<>();
        public String activationAuthority = "";
        public String decisionReference = "";
        public String decisionReason = "";
    }

    public static final class MissionTemplate {
        public String id = "";
        public String title = "";
        public String module = "";
        public String eventRef = "";
        public String objective = "";
        public String priority = "Urgente";
        /** Null means the source did not specify a required staffing count. */
        public Integer peopleRequired;
        public List<String> zoneRefs = new ArrayList<>();
        public List<String> supportModules = new ArrayList<>();
        public List<String> teamRefs = new ArrayList<>();
        public List<String> resourceRefs = new ArrayList<>();
        public String resourceRequirements = "";
        public String expectedOutcome = "";
    }

    public static final class TimelineStep {
        public String id = "";
        public String title = "";
        public int minutesFromStart;
        public int durationMinutes;
        public String briefing = "";
        public String instruction = "";
        public List<String> participantModules = new ArrayList<>();
        public List<String> expectedActions = new ArrayList<>();
        public List<String> reportRefs = new ArrayList<>();
        public List<String> eventRefs = new ArrayList<>();
        public List<String> missionRefs = new ArrayList<>();
        /** Module slugs to be isolated by the exercise client at the start of this step. */
        public List<String> simulatedOfflineModules = new ArrayList<>();
        public CompletionCriterion completion = new CompletionCriterion();
    }

    /** Safe criterion language; no expressions, scripting, reflection, or user-defined classes. */
    public static final class CompletionCriterion {
        public String type = "manual";
        public String kind = "";
        public int minimum = 1;
        public String status = "";
        public String module = "";
        public String field = "";
        public String equals = "";
        public List<CompletionCriterion> rules = new ArrayList<>();
    }

    public record CasualtyDraft(PopulationGroup group, int index, String recordId) { }

    public static SimulationScenario parse(String json) {
        if (json == null || json.isBlank()) throw new IllegalArgumentException("Le fichier JSON est vide.");
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_JSON_BYTES) {
            throw new IllegalArgumentException("Le scénario dépasse la limite de " + MAX_JSON_BYTES + " octets.");
        }
        try {
            validateJsonNesting(json);
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) throw new IllegalArgumentException("La racine du fichier doit être un objet JSON.");
            validateJsonShape(root.getAsJsonObject());
            SimulationScenario scenario = GSON.fromJson(root, SimulationScenario.class);
            scenario.validate();
            return scenario;
        } catch (JsonSyntaxException | IllegalStateException error) {
            throw new IllegalArgumentException("JSON invalide : " + concise(error.getMessage()), error);
        }
    }

    public static SimulationScenario read(Path file) throws IOException {
        Objects.requireNonNull(file, "file");
        long size = Files.size(file);
        if (size <= 0 || size > MAX_JSON_BYTES) {
            throw new IOException("Le fichier doit contenir entre 1 et " + MAX_JSON_BYTES + " octets.");
        }
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    public static SimulationScenario protectionCivil() {
        try (InputStream input = SimulationScenario.class.getResourceAsStream(SAMPLE_RESOURCE)) {
            if (input == null) throw new IOException("Scénario de démonstration introuvable.");
            byte[] bytes = input.readNBytes(MAX_JSON_BYTES + 1);
            if (bytes.length > MAX_JSON_BYTES) throw new IOException("Scénario intégré trop volumineux.");
            return parse(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new IllegalStateException("Impossible de charger le scénario Protection civile.", error);
        }
    }

    /** A valid, editable authoring starter with every canonical module available. */
    public static SimulationScenario authoringTemplate() {
        SimulationScenario scenario = new SimulationScenario();
        scenario.id = "scenario-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        scenario.title = "Nouveau scénario à compléter";
        scenario.source = "Créé dans l'éditeur ORSEC";
        scenario.hazardType = "À préciser";
        scenario.description = "Décrivez ici une situation fictive pour l'exercice.";
        scenario.area = "Zone d'exercice à préciser";
        scenario.durationMinutes = 180;
        scenario.safetyNotice = "Exercice fictif uniquement. Vérifiez les plans, autorités et procédures avant tout usage réel.";
        for (ModuleCatalog.Module module : ModuleCatalog.modules()) {
            ModuleParticipation participant = new ModuleParticipation();
            participant.code = module.code();
            participant.required = !module.code().equals(ModuleCatalog.GENERAL_SECRETARIAT);
            participant.responsibility = "Définir la responsabilité de " + module.label() + " dans cet exercice.";
            scenario.modules.add(participant);
        }
        scenario.objectives.add("Définir les objectifs pédagogiques de l'exercice.");
        scenario.successCriteria.add("Évaluer les objectifs et consigner les enseignements au bilan.");
        scenario.debriefQuestions.add("Qu'est-ce qui a bien fonctionné et que faut-il améliorer ?");
        List<String> moduleCodes = scenario.modules.stream().map(item -> item.code).toList();

        TimelineStep briefing = new TimelineStep();
        briefing.id = "briefing-initial";
        briefing.title = "Briefing initial";
        briefing.minutesFromStart = 0;
        briefing.durationMinutes = 30;
        briefing.briefing = "Présentez la situation fictive, les objectifs et les consignes de sécurité.";
        briefing.instruction = "Lisez le scénario, vérifiez vos responsabilités et confirmez la présence de votre module.";
        briefing.participantModules.addAll(moduleCodes);
        briefing.expectedActions.add("Chaque module requis confirme sa présence.");
        briefing.completion.type = "participants-ready";
        scenario.timeline.add(briefing);

        TimelineStep coordination = new TimelineStep();
        coordination.id = "coordination-bilan";
        coordination.title = "Coordination et bilan";
        coordination.minutesFromStart = 30;
        coordination.durationMinutes = 150;
        coordination.briefing = "Déroulez les actions prévues, puis organisez un retour d'expérience.";
        coordination.instruction = "Complétez les actions de votre module et consignez les résultats fictifs.";
        coordination.participantModules.addAll(moduleCodes);
        coordination.expectedActions.add("Les modules rendent compte de leurs actions et des points à améliorer.");
        coordination.completion.type = "manual";
        scenario.timeline.add(coordination);
        scenario.validate();
        return scenario;
    }

    public String toJson() {
        validate();
        String json = GSON.toJson(this);
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_JSON_BYTES) {
            throw new IllegalArgumentException("Le scénario normalisé dépasse la limite autorisée.");
        }
        return json;
    }

    public void validate() {
        require(schemaVersion == SCHEMA_VERSION, "schemaVersion doit être " + SCHEMA_VERSION + ".");
        require(SCENARIO_ID.matcher(text(id)).matches(), "id : utilisez 3 à 30 caractères minuscules, chiffres ou tirets.");
        requireText(title, "title", 160);
        requireText(language, "language", 20);
        requireText(hazardType, "hazardType", 120);
        requireText(description, "description", 4000);
        requireText(area, "area", 240);
        require(durationMinutes >= 1 && durationMinutes <= 10080,
            "durationMinutes doit être compris entre 1 minute et 7 jours.");
        require(exerciseOnly, "exerciseOnly doit rester true : un scénario importé est toujours fictif.");
        requireOptional(source, "source", 240);
        requireOptional(safetyNotice, "safetyNotice", 1200);
        require(weather != null, "weather est requis.");
        requireOptional(weather.summary, "weather.summary", 800);
        requireOptional(weather.wind, "weather.wind", 500);
        requireOptional(weather.temperature, "weather.temperature", 300);
        requireOptional(weather.conditions, "weather.conditions", 800);

        validateModules();
        validateTextList(objectives, "objectives", 1, 20, 500);
        validateTextList(successCriteria, "successCriteria", 1, 40, 500);
        validateTextList(debriefQuestions, "debriefQuestions", 0, 40, 500);
        validateTextList(facilitatorNotes, "facilitatorNotes", 0, 40, 1000);

        Set<String> allIds = new LinkedHashSet<>();
        validateZones(allIds);
        validatePopulation(allIds);
        validateTeams(allIds);
        validateResources(allIds);
        validateFacilities(allIds);
        validateShelters(allIds);
        validateReports(allIds);
        validateEvents(allIds);
        validateMissions(allIds);
        validateTimeline(allIds);

        require(timeline.size() >= 2 && timeline.size() <= 60,
            "timeline doit contenir entre 2 et 60 étapes.");
        require(GSON.toJson(this).getBytes(StandardCharsets.UTF_8).length <= MAX_JSON_BYTES,
            "Le scénario normalisé dépasse la limite de taille.");
    }

    private void validateModules() {
        require(modules != null && !modules.isEmpty() && modules.size() <= ModuleCatalog.modules().size(),
            "modules doit contenir entre 1 et 14 modules canoniques.");
        Set<String> known = new HashSet<>();
        boolean required = false;
        for (ModuleParticipation item : modules) {
            require(item != null, "modules contient une entrée vide.");
            String code = ModuleCatalog.canonicalCode(item.code);
            require(code != null && code.equals(item.code),
                "Module inconnu ou non canonique : « " + text(item.code) + " ». Utilisez les slugs de docs/MODULE_INDEX.md.");
            require(known.add(code), "Module en double : " + code + ".");
            requireText(item.responsibility, "responsibility de " + code, 600);
            required |= item.required;
        }
        require(required, "Au moins un module doit être marqué required=true.");
    }

    private void validateZones(Set<String> ids) {
        require(zones != null && zones.size() <= 50, "zones ne peut pas dépasser 50 entrées.");
        for (Zone item : zones) {
            require(item != null, "zones contient une entrée vide.");
            addId(ids, item.id, "zone");
            requireText(item.name, "zone.name", 160);
            requireText(item.posture, "zone.posture", 80);
            requireText(item.location, "zone.location", 240);
            requireText(item.objective, "zone.objective", 700);
            requireOptional(item.notes, "zone.notes", 1000);
        }
    }

    private void validatePopulation(Set<String> ids) {
        require(populationGroups != null && populationGroups.size() <= 40, "populationGroups ne peut pas dépasser 40 entrées.");
        int casualtyTotal = 0;
        int fatalityTotal = 0;
        for (PopulationGroup item : populationGroups) {
            require(item != null, "populationGroups contient une entrée vide.");
            addId(ids, item.id, "population group");
            requireText(item.label, "populationGroup.label", 180);
            require(Set.of("casualty", "fatality", "evacuees", "exposed", "other").contains(item.kind),
                "populationGroup.kind doit être casualty, fatality, evacuees, exposed ou other.");
            require(item.count >= 0 && item.count <= 1_000_000, "populationGroup.count hors limites.");
            requireOptional(item.triage, "populationGroup.triage", 80);
            requireOptional(item.needs, "populationGroup.needs", 240);
            requireOptional(item.injuryProfile, "populationGroup.injuryProfile", 800);
            requireOptional(item.notes, "populationGroup.notes", 1000);
            if (item.kind.equals("casualty")) {
                casualtyTotal += item.count;
                require(item.count <= 50 && casualtyTotal <= 100,
                    "Les groupes casualty dépassent la limite de 100 fiches de démonstration.");
                require(item.count == 0 || Set.of("Rouge", "Jaune", "Vert", "Noir", "Non évalué").contains(item.triage),
                    "Une casualty doit définir un triage compatible avec l'application.");
            } else if (item.kind.equals("fatality")) {
                fatalityTotal += item.count;
                require(item.count <= 50 && fatalityTotal <= 100,
                    "Les groupes fatality dépassent la limite de 100 personnes fictives.");
            }
        }
        require(casualtyTotal + fatalityTotal <= 100,
            "Les groupes casualty et fatality dépassent la limite de 100 personnes fictives.");
    }

    private void validateTeams(Set<String> ids) {
        require(teams != null && teams.size() <= 100, "teams ne peut pas dépasser 100 entrées.");
        int totalPeople = 0;
        for (TeamTemplate item : teams) {
            require(item != null, "teams contient une entrée vide.");
            addId(ids, item.id, "team");
            requireText(item.name, "team.name", 180);
            requireModule(item.module, "team.module");
            requireDeclaredModule(item.module, "team.module");
            require(item.people == null || item.people >= 0 && item.people <= 500,
                "team.people doit être omis ou compris entre 0 et 500.");
            totalPeople += item.people == null ? 0 : item.people;
            require(totalPeople <= 1000, "Le scénario ne peut pas générer plus de 1 000 fiches de personnel fictives.");
            requireOptional(item.specialty, "team.specialty", 200);
            requireOptional(item.notes, "team.notes", 1000);
        }
    }

    private void validateResources(Set<String> ids) {
        require(resources != null && resources.size() <= 100, "resources ne peut pas dépasser 100 entrées.");
        for (ResourceTemplate item : resources) {
            require(item != null, "resources contient une entrée vide.");
            addId(ids, item.id, "resource");
            requireText(item.title, "resource.title", 180);
            requireModule(item.module, "resource.module");
            requireDeclaredModule(item.module, "resource.module");
            requireText(item.category, "resource.category", 120);
            require(item.quantity == null || item.quantity >= 0 && item.quantity <= 1_000_000,
                "resource.quantity doit être omis ou compris entre 0 et 1 000 000.");
            requireOptional(item.unit, "resource.unit", 80);
            requireOptional(item.notes, "resource.notes", 1000);
        }
    }

    private void validateFacilities(Set<String> ids) {
        require(facilities != null && facilities.size() <= 40, "facilities ne peut pas dépasser 40 entrées.");
        for (FacilityTemplate item : facilities) {
            require(item != null, "facilities contient une entrée vide.");
            addId(ids, item.id, "facility");
            requireText(item.title, "facility.title", 180);
            requireModule(item.module, "facility.module");
            requireDeclaredModule(item.module, "facility.module");
            require(item.module.equals(ModuleCatalog.HEALTH) || item.module.equals(ModuleCatalog.WATER)
                || item.module.equals(ModuleCatalog.ENERGY), "facility.module doit être santé, eau ou énergie.");
            validateCapacity(item.capacity, item.occupied, "facility");
            requireOptional(item.notes, "facility.notes", 1000);
        }
    }

    private void validateShelters(Set<String> ids) {
        require(shelters != null && shelters.size() <= 40, "shelters ne peut pas dépasser 40 entrées.");
        for (ShelterTemplate item : shelters) {
            require(item != null, "shelters contient une entrée vide.");
            addId(ids, item.id, "shelter");
            requireText(item.title, "shelter.title", 180);
            requireModule(item.module, "shelter.module");
            requireDeclaredModule(item.module, "shelter.module");
            require(item.module.equals(ModuleCatalog.SHELTER) || item.module.equals(ModuleCatalog.SOLIDARITY),
                "shelter.module doit être hébergement provisoire ou solidarité.");
            validateCapacity(item.capacity, item.occupied, "shelter");
            requireOptional(item.notes, "shelter.notes", 1000);
        }
    }

    private void validateReports(Set<String> ids) {
        require(reports != null && reports.size() <= 50, "reports ne peut pas dépasser 50 entrées.");
        for (ReportTemplate item : reports) {
            require(item != null, "reports contient une entrée vide.");
            addId(ids, item.id, "report");
            requireText(item.title, "report.title", 200);
            requireOptional(item.source, "report.source", 100);
            require(item.minutesFromStart >= 0 && item.minutesFromStart <= durationMinutes,
                "report.minutesFromStart doit être dans la durée de l'exercice.");
            requireOptional(item.area, "report.area", 240);
            requireText(item.detail, "report.detail", 2400);
            requireOptional(item.reliability, "report.reliability", 500);
            require(item.personsAtRisk >= 0 && item.personsAtRisk <= 1_000_000,
                "report.personsAtRisk hors limites.");
            require(item.injured >= 0 && item.injured <= 1_000_000, "report.injured hors limites.");
            requireOptional(item.injuryProfile, "report.injuryProfile", 800);
            requireOptional(item.eventRef, "report.eventRef", 40);
        }
    }

    private void validateEvents(Set<String> ids) {
        require(events != null && events.size() <= 20, "events ne peut pas dépasser 20 entrées.");
        for (EventTemplate item : events) {
            require(item != null, "events contient une entrée vide.");
            addId(ids, item.id, "event");
            requireText(item.title, "event.title", 200);
            require(Catalog.TYPES.contains(item.type), "event.type doit être un type connu de l'application.");
            require(Catalog.PHASES.contains(item.phase), "event.phase doit être une phase connue de l'application.");
            requireOptional(item.area, "event.area", 240);
            requireText(item.detail, "event.detail", 3000);
            require(item.severity >= 0 && item.severity <= 5, "event.severity doit être compris entre 0 et 5.");
            validateTextList(item.reportRefs, "event.reportRefs", 0, 50, 40);
            validateTextList(item.activationPlans, "event.activationPlans", 0, 12, 180);
            requireOptional(item.activationAuthority, "event.activationAuthority", 180);
            requireOptional(item.decisionReference, "event.decisionReference", 120);
            requireOptional(item.decisionReason, "event.decisionReason", 1200);
        }
    }

    private void validateMissions(Set<String> ids) {
        require(missions != null && missions.size() <= 50, "missions ne peut pas dépasser 50 entrées.");
        for (MissionTemplate item : missions) {
            require(item != null, "missions contient une entrée vide.");
            addId(ids, item.id, "mission");
            requireText(item.title, "mission.title", 200);
            requireModule(item.module, "mission.module");
            requireDeclaredModule(item.module, "mission.module");
            require(ModuleCatalog.isMissionOwner(item.module),
                "mission.module n'est pas autorisé à porter une mission dans le modèle actuel : " + item.module);
            requireText(item.eventRef, "mission.eventRef", 40);
            requireText(item.objective, "mission.objective", 3000);
            require(Catalog.PRIORITIES.contains(item.priority), "mission.priority doit être une priorité connue.");
            require(item.peopleRequired == null || item.peopleRequired >= 0 && item.peopleRequired <= 1_000_000,
                "mission.peopleRequired doit être omis, nul ou compris entre 0 et 1 000 000.");
            validateTextList(item.zoneRefs, "mission.zoneRefs", 0, 50, 40);
            validateModulesList(item.supportModules, "mission.supportModules", 0, 14, "mission.supportModules");
            validateTextList(item.teamRefs, "mission.teamRefs", 0, 100, 40);
            validateTextList(item.resourceRefs, "mission.resourceRefs", 0, 100, 40);
            requireOptional(item.resourceRequirements, "mission.resourceRequirements", 1200);
            requireOptional(item.expectedOutcome, "mission.expectedOutcome", 1200);
        }
        Set<String> eventIds = new HashSet<>();
        events.forEach(item -> eventIds.add(item.id));
        Set<String> zoneIds = new HashSet<>();
        zones.forEach(item -> zoneIds.add(item.id));
        Set<String> teamIds = new HashSet<>();
        teams.forEach(item -> teamIds.add(item.id));
        Set<String> resourceIds = new HashSet<>();
        resources.forEach(item -> resourceIds.add(item.id));
        for (MissionTemplate item : missions) {
            require(eventIds.contains(item.eventRef), "Mission " + item.id + " référence un eventRef inconnu.");
            require(zoneIds.containsAll(item.zoneRefs), "Mission " + item.id + " référence une zone inconnue.");
            require(teamIds.containsAll(item.teamRefs), "Mission " + item.id + " référence une équipe inconnue.");
            require(resourceIds.containsAll(item.resourceRefs), "Mission " + item.id + " référence une ressource inconnue.");
            for (String teamId : item.teamRefs) {
                TeamTemplate team = teams.stream().filter(candidate -> candidate.id.equals(teamId)).findFirst().orElseThrow();
                require(team.module.equals(item.module), "Mission " + item.id + " référence une équipe d'un autre module responsable.");
            }
            for (String resourceId : item.resourceRefs) {
                ResourceTemplate resource = resources.stream().filter(candidate -> candidate.id.equals(resourceId)).findFirst().orElseThrow();
                require(resource.module.equals(item.module), "Mission " + item.id + " référence un moyen d'un autre module responsable.");
            }
        }
        Set<String> missionIds = new HashSet<>();
        missions.forEach(item -> missionIds.add(item.id));
        for (PopulationGroup item : populationGroups) {
            if (!item.missionRef.isBlank()) require(missionIds.contains(item.missionRef),
                "PopulationGroup " + item.id + " référence une mission inconnue.");
        }
    }

    private void validateTimeline(Set<String> ids) {
        require(timeline != null, "timeline est requis.");
        Set<String> moduleIds = moduleIds();
        Set<String> reportIds = new HashSet<>(); reports.forEach(item -> reportIds.add(item.id));
        Set<String> eventIds = new HashSet<>(); events.forEach(item -> eventIds.add(item.id));
        Set<String> missionIds = new HashSet<>(); missions.forEach(item -> missionIds.add(item.id));
        int previousMinute = -1;
        for (TimelineStep item : timeline) {
            require(item != null, "timeline contient une entrée vide.");
            addId(ids, item.id, "step");
            requireText(item.title, "timeline.title", 180);
            require(item.minutesFromStart >= 0 && item.minutesFromStart <= durationMinutes,
                "timeline.minutesFromStart doit être dans la durée de l'exercice.");
            require(item.minutesFromStart >= previousMinute, "timeline doit être triée par minutesFromStart.");
            previousMinute = item.minutesFromStart;
            require(item.durationMinutes >= 0 && item.durationMinutes <= durationMinutes,
                "timeline.durationMinutes hors limites.");
            requireText(item.briefing, "timeline.briefing", 1600);
            requireText(item.instruction, "timeline.instruction", 2000);
            validateModulesList(item.participantModules, "timeline.participantModules", 1, 14, "timeline.participantModules");
            require(moduleIds.containsAll(item.participantModules), "Une étape référence un module absent de modules.");
            validateTextList(item.expectedActions, "timeline.expectedActions", 1, 20, 500);
            validateTextList(item.reportRefs, "timeline.reportRefs", 0, 50, 40);
            validateTextList(item.eventRefs, "timeline.eventRefs", 0, 20, 40);
            validateTextList(item.missionRefs, "timeline.missionRefs", 0, 50, 40);
            validateModulesList(item.simulatedOfflineModules, "timeline.simulatedOfflineModules", 0, 14, "timeline.simulatedOfflineModules");
            require(moduleIds.containsAll(item.simulatedOfflineModules),
                "simulatedOfflineModules doit référencer un module déclaré dans modules.");
            require(reportIds.containsAll(item.reportRefs), "Une étape référence un report inconnu.");
            require(eventIds.containsAll(item.eventRefs), "Une étape référence un event inconnu.");
            require(missionIds.containsAll(item.missionRefs), "Une étape référence une mission inconnue.");
            validateCriterion(item.completion, 0);
        }
        for (ReportTemplate item : reports) {
            if (!item.eventRef.isBlank()) require(eventIds.contains(item.eventRef), "Report " + item.id + " référence un event inconnu.");
        }
        for (EventTemplate item : events) {
            require(reportIds.containsAll(item.reportRefs), "Event " + item.id + " référence un report inconnu.");
        }
    }

    private void validateCriterion(CompletionCriterion item, int depth) {
        require(item != null, "completion est requis pour chaque étape.");
        require(depth <= 5, "completion ne peut pas dépasser cinq niveaux.");
        Set<String> types = Set.of("manual", "participants-ready", "record-count", "record-status-count",
            "field-match-count", "event-activated", "missions-complete", "evacuation-count",
            "admission-count", "orsec-lifted", "all", "any");
        require(types.contains(item.type), "completion.type inconnu : " + text(item.type) + ".");
        if (!item.module.isBlank()) {
            requireModule(item.module, "completion.module");
            requireDeclaredModule(item.module, "completion.module");
        }
        if (item.type.equals("all") || item.type.equals("any")) {
            require(item.rules != null && !item.rules.isEmpty() && item.rules.size() <= 10,
                "completion.rules doit contenir entre 1 et 10 règles.");
            for (CompletionCriterion child : item.rules) validateCriterion(child, depth + 1);
            return;
        }
        require(item.rules == null || item.rules.isEmpty(), "completion.rules n'est valide qu'avec all ou any.");
        if (Set.of("record-count", "record-status-count", "field-match-count").contains(item.type)) {
            require(RECORD_KINDS.contains(item.kind), "completion.kind n'est pas pris en charge.");
        }
        if (Set.of("record-count", "record-status-count", "field-match-count", "event-activated",
            "missions-complete", "evacuation-count", "admission-count").contains(item.type)) {
            require(item.minimum >= 1 && item.minimum <= 1_000_000, "completion.minimum doit être compris entre 1 et 1 000 000.");
        }
        if (item.type.equals("record-status-count")) requireText(item.status, "completion.status", 80);
        if (item.type.equals("field-match-count")) {
            requireText(item.field, "completion.field", 80);
            requireText(item.equals, "completion.equals", 200);
        }
        if (item.type.equals("record-count") || item.type.equals("record-status-count") || item.type.equals("field-match-count")) {
            requireModuleOptional(item.module, "completion.module");
        }
    }

    private static void validateCapacity(Integer capacity, Integer occupied, String name) {
        require(capacity == null || capacity >= 0 && capacity <= 1_000_000,
            name + ".capacity doit être omis ou compris entre 0 et 1 000 000.");
        require(occupied == null || occupied >= 0 && occupied <= 1_000_000,
            name + ".occupied doit être omis ou compris entre 0 et 1 000 000.");
        if (capacity != null && occupied != null) require(occupied <= capacity, name + ".occupied dépasse capacity.");
    }

    private static void validateJsonNesting(String json) {
        int depth = 0;
        boolean quoted = false;
        boolean escaped = false;
        for (int index = 0; index < json.length(); index++) {
            char character = json.charAt(index);
            if (quoted) {
                if (escaped) escaped = false;
                else if (character == '\\') escaped = true;
                else if (character == '\"') quoted = false;
                continue;
            }
            if (character == '\"') quoted = true;
            else if (character == '{' || character == '[') {
                depth++;
                require(depth <= MAX_JSON_NESTING,
                    "Le JSON dépasse la profondeur d'imbrication maximale (" + MAX_JSON_NESTING + ").");
            } else if (character == '}' || character == ']') {
                depth--;
                require(depth >= 0, "Le JSON contient une fermeture de structure inattendue.");
            }
        }
    }

    private static void validateJsonShape(JsonObject root) {
        Set<String> top = Set.of("schemaVersion", "id", "title", "language", "source", "exerciseOnly",
            "hazardType", "description", "area", "durationMinutes", "safetyNotice", "weather", "modules",
            "objectives", "zones", "populationGroups", "teams", "resources", "facilities", "shelters",
            "reports", "events", "missions", "timeline", "successCriteria", "debriefQuestions", "facilitatorNotes");
        checkKeys(root, top, "root");
        requireKeys(root, "schemaVersion", "id", "title", "exerciseOnly", "hazardType", "description",
            "area", "durationMinutes", "weather", "modules", "objectives", "zones", "populationGroups",
            "teams", "resources", "facilities", "shelters", "reports", "events", "missions", "timeline", "successCriteria");
        stringProperties(root, "root", "id", "title", "language", "source", "hazardType", "description", "area", "safetyNotice");
        integerProperties(root, "root", "schemaVersion", "durationMinutes");
        booleanProperties(root, "root", "exerciseOnly");
        objectArray(root, "modules", Set.of("code", "required", "responsibility"), Set.of("code", "required", "responsibility"));
        objectArray(root, "zones", Set.of("id", "name", "posture", "location", "objective", "notes"), Set.of("id", "name", "posture", "location", "objective"));
        objectArray(root, "populationGroups", Set.of("id", "label", "kind", "count", "triage", "needs", "injuryProfile", "missionRef", "notes"), Set.of("id", "label", "count"));
        objectArray(root, "teams", Set.of("id", "name", "module", "people", "specialty", "notes"), Set.of("id", "name", "module"));
        objectArray(root, "resources", Set.of("id", "title", "module", "category", "quantity", "unit", "notes"), Set.of("id", "title", "module", "category"));
        objectArray(root, "facilities", Set.of("id", "title", "module", "capacity", "occupied", "notes"), Set.of("id", "title"));
        objectArray(root, "shelters", Set.of("id", "title", "module", "capacity", "occupied", "notes"), Set.of("id", "title"));
        objectArray(root, "reports", Set.of("id", "title", "source", "minutesFromStart", "area", "detail", "reliability", "personsAtRisk", "injured", "injuryProfile", "eventRef"), Set.of("id", "title", "detail"));
        objectArray(root, "events", Set.of("id", "title", "type", "phase", "area", "detail", "severity", "reportRefs", "activationPlans", "activationAuthority", "decisionReference", "decisionReason"), Set.of("id", "title", "type", "detail", "severity"));
        objectArray(root, "missions", Set.of("id", "title", "module", "eventRef", "objective", "priority", "peopleRequired", "zoneRefs", "supportModules", "teamRefs", "resourceRefs", "resourceRequirements", "expectedOutcome"), Set.of("id", "title", "module", "eventRef", "objective"));
        objectArray(root, "timeline", Set.of("id", "title", "minutesFromStart", "durationMinutes", "briefing", "instruction", "participantModules", "expectedActions", "reportRefs", "eventRefs", "missionRefs", "simulatedOfflineModules", "completion"), Set.of("id", "title", "minutesFromStart", "briefing", "instruction", "participantModules", "expectedActions", "completion"));
        objectProperty(root, "weather", Set.of("summary", "wind", "temperature", "conditions"), Set.of());
        stringProperties(root.getAsJsonObject("weather"), "weather", "summary", "wind", "temperature", "conditions");
        for (String key : List.of("objectives", "successCriteria", "debriefQuestions", "facilitatorNotes")) stringArray(root, key);
        stringFields(root, "root", "id", "title", "language", "source", "hazardType", "description", "area", "safetyNotice");
        intFields(root, "root", "schemaVersion", "durationMinutes");
        boolFields(root, "root", "exerciseOnly");

        for (String key : List.of("modules", "zones", "populationGroups", "teams", "resources", "facilities", "shelters",
            "reports", "events", "missions", "timeline")) {
            JsonArray rows = root.getAsJsonArray(key);
            for (int i = 0; i < rows.size(); i++) {
                JsonObject row = rows.get(i).getAsJsonObject();
                String path = key + "[" + i + "]";
                for (String property : row.keySet()) {
                    if (row.get(property).isJsonNull()) continue;
                    JsonElement value = row.get(property);
                    if (isStringKey(key, property)) requireString(value, path + "." + property);
                    if (isIntegerKey(key, property)) requireInteger(value, path + "." + property);
                    if (key.equals("modules") && property.equals("required")) requireBoolean(value, path + ".required");
                    if (key.equals("teams") && property.equals("people")) requireInteger(value, path + ".people");
                    if (key.equals("resources") && property.equals("quantity")) requireInteger(value, path + ".quantity");
                    if ((key.equals("facilities") || key.equals("shelters")) && Set.of("capacity", "occupied").contains(property)) requireInteger(value, path + "." + property);
                    if ((key.equals("events") && Set.of("reportRefs", "activationPlans").contains(property))
                        || (key.equals("missions") && Set.of("zoneRefs", "supportModules", "teamRefs", "resourceRefs").contains(property))
                        || (key.equals("timeline") && Set.of("participantModules", "expectedActions", "reportRefs", "eventRefs", "missionRefs", "simulatedOfflineModules").contains(property))) {
                        requireArrayOfStrings(value, path + "." + property);
                    }
                }
                if (key.equals("timeline")) {
                    objectProperty(row, "completion", Set.of("type", "kind", "minimum", "status", "module", "field", "equals", "rules"), Set.of());
                    integerProperties(row, path, "minutesFromStart", "durationMinutes");
                    if (row.has("completion")) validateCriterionShape(row.getAsJsonObject("completion"), path + ".completion", 0);
                }
                if (key.equals("reports")) integerProperties(row, path, "minutesFromStart", "personsAtRisk", "injured");
                if (key.equals("events")) integerProperties(row, path, "severity");
                if (key.equals("populationGroups")) integerProperties(row, path, "count");
                if (key.equals("missions")) integerProperties(row, path, "peopleRequired");
            }
        }
    }

    private static void validateCriterionShape(JsonObject object, String path, int depth) {
        require(depth <= 5, path + " dépasse la profondeur autorisée.");
        checkKeys(object, Set.of("type", "kind", "minimum", "status", "module", "field", "equals", "rules"), path);
        if (object.has("rules")) {
            JsonArray rules = object.getAsJsonArray("rules");
            for (int i = 0; i < rules.size(); i++) {
                require(rules.get(i).isJsonObject(), path + ".rules doit contenir des objets.");
                validateCriterionShape(rules.get(i).getAsJsonObject(), path + ".rules[" + i + "]", depth + 1);
            }
        }
        stringFields(object, path, "type", "kind", "status", "module", "field", "equals");
        intFields(object, path, "minimum");
    }

    private static boolean isStringKey(String array, String key) {
        return switch (array) {
            case "modules" -> Set.of("code", "responsibility").contains(key);
            case "zones" -> Set.of("id", "name", "posture", "location", "objective", "notes").contains(key);
            case "populationGroups" -> Set.of("id", "label", "kind", "triage", "needs", "injuryProfile", "missionRef", "notes").contains(key);
            case "teams" -> Set.of("id", "name", "module", "specialty", "notes").contains(key);
            case "resources" -> Set.of("id", "title", "module", "category", "unit", "notes").contains(key);
            case "facilities", "shelters" -> Set.of("id", "title", "module", "notes").contains(key);
            case "reports" -> Set.of("id", "title", "source", "area", "detail", "reliability", "injuryProfile", "eventRef").contains(key);
            case "events" -> Set.of("id", "title", "type", "phase", "area", "detail", "activationAuthority", "decisionReference", "decisionReason").contains(key);
            case "missions" -> Set.of("id", "title", "module", "eventRef", "objective", "priority", "resourceRequirements", "expectedOutcome").contains(key);
            case "timeline" -> Set.of("id", "title", "briefing", "instruction").contains(key);
            default -> false;
        };
    }

    private static boolean isIntegerKey(String array, String key) {
        return switch (array) {
            case "zones" -> false;
            case "populationGroups" -> key.equals("count");
            case "reports" -> Set.of("minutesFromStart", "personsAtRisk", "injured").contains(key);
            case "events" -> key.equals("severity");
            case "timeline" -> Set.of("minutesFromStart", "durationMinutes").contains(key);
            case "missions" -> key.equals("peopleRequired");
            default -> false;
        };
    }

    private static void objectArray(JsonObject root, String key, Set<String> allowed, Set<String> required) {
        if (!root.has(key) || root.get(key).isJsonNull()) return;
        require(root.get(key).isJsonArray(), key + " doit être un tableau.");
        JsonArray rows = root.getAsJsonArray(key);
        for (int i = 0; i < rows.size(); i++) {
            require(rows.get(i).isJsonObject(), key + "[" + i + "] doit être un objet.");
            JsonObject object = rows.get(i).getAsJsonObject();
            checkKeys(object, allowed, key + "[" + i + "]");
            requireKeys(object, required.toArray(String[]::new));
        }
    }

    private static void objectProperty(JsonObject parent, String key, Set<String> allowed, Set<String> required) {
        if (!parent.has(key) || parent.get(key).isJsonNull()) return;
        require(parent.get(key).isJsonObject(), key + " doit être un objet.");
        JsonObject object = parent.getAsJsonObject(key);
        checkKeys(object, allowed, key);
        requireKeys(object, required.toArray(String[]::new));
    }

    private static void stringArray(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()) return;
        requireArrayOfStrings(object.get(key), key);
    }

    private static void requireArrayOfStrings(JsonElement element, String path) {
        require(element.isJsonArray(), path + " doit être un tableau de chaînes.");
        JsonArray array = element.getAsJsonArray();
        for (int i = 0; i < array.size(); i++) requireString(array.get(i), path + "[" + i + "]");
    }

    private static void stringProperties(JsonObject object, String path, String... keys) {
        for (String key : keys) if (object.has(key) && !object.get(key).isJsonNull()) requireString(object.get(key), path + "." + key);
    }

    private static void integerProperties(JsonObject object, String path, String... keys) {
        for (String key : keys) if (object.has(key) && !object.get(key).isJsonNull()) requireInteger(object.get(key), path + "." + key);
    }

    private static void booleanProperties(JsonObject object, String path, String... keys) {
        for (String key : keys) if (object.has(key) && !object.get(key).isJsonNull()) requireBoolean(object.get(key), path + "." + key);
    }

    private static void stringFields(JsonObject object, String path, String... keys) {
        stringProperties(object, path, keys);
    }

    private static void intFields(JsonObject object, String path, String... keys) {
        integerProperties(object, path, keys);
    }

    private static void boolFields(JsonObject object, String path, String... keys) {
        booleanProperties(object, path, keys);
    }

    private static void requireString(JsonElement value, String path) {
        require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString(), path + " doit être une chaîne.");
    }

    private static void requireInteger(JsonElement value, String path) {
        require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(), path + " doit être un entier.");
        try {
            String raw = value.getAsString();
            require(raw.matches("-?(0|[1-9][0-9]*)"), path + " doit être un entier sans fraction.");
            Long.parseLong(raw);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(path + " dépasse la plage d'entiers.");
        }
    }

    private static void requireBoolean(JsonElement value, String path) {
        require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean(), path + " doit être un booléen.");
    }

    private static void checkKeys(JsonObject object, Set<String> allowed, String path) {
        for (String key : object.keySet()) require(allowed.contains(key), path + " contient une propriété inconnue « " + key + " ».");
    }

    private static void requireKeys(JsonObject object, String... keys) {
        for (String key : keys) require(object.has(key) && !object.get(key).isJsonNull(), "Propriété requise manquante : " + key + ".");
    }

    private static void validateTextList(List<String> values, String path, int minimum, int maximum, int maxLength) {
        require(values != null && values.size() >= minimum && values.size() <= maximum,
            path + " doit contenir entre " + minimum + " et " + maximum + " entrées.");
        for (String item : values) requireText(item, path + "[]", maxLength);
    }

    private void validateModulesList(List<String> values, String path, int minimum, int maximum, String label) {
        validateTextList(values, path, minimum, maximum, 80);
        Set<String> allowed = moduleIds();
        Set<String> seen = new HashSet<>();
        for (String value : values) {
            requireModule(value, label);
            require(allowed.contains(value), label + " référence un module absent de modules : " + value + ".");
            require(seen.add(value), label + " contient le module en double : " + value + ".");
        }
    }

    private Set<String> moduleIds() {
        Set<String> ids = new LinkedHashSet<>();
        if (modules != null) for (ModuleParticipation item : modules) if (item != null) ids.add(item.code);
        return ids;
    }

    private void requireDeclaredModule(String code, String path) {
        require(moduleIds().contains(code), path + " doit référencer un module déclaré dans modules.");
    }

    private static void requireModule(String code, String path) {
        String canonical = ModuleCatalog.canonicalCode(code);
        require(canonical != null && canonical.equals(code), path + " doit être un slug canonique de module, pas un ancien code PC.");
    }

    private static void requireModuleOptional(String code, String path) {
        if (code != null && !code.isBlank()) requireModule(code, path);
    }

    private static void addId(Set<String> ids, String value, String kind) {
        require(ENTITY_ID.matcher(text(value)).matches(), kind + ".id doit contenir 2 à 32 caractères minuscules, chiffres ou tirets.");
        require(ids.add(value), "Identifiant de scénario en double : " + value + ".");
    }

    private static void requireText(String value, String name, int max) {
        String text = text(value).trim();
        require(!text.isEmpty() && text.length() <= max, name + " est obligatoire (1 à " + max + " caractères).");
    }

    private static void requireOptional(String value, String name, int max) {
        require(text(value).length() <= max, name + " dépasse " + max + " caractères.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }

    private static String text(String value) { return value == null ? "" : value; }

    private static String concise(String value) {
        String message = Objects.toString(value, "syntaxe non reconnue").replace('\n', ' ').trim();
        return message.length() > 180 ? message.substring(0, 180) : message;
    }

    public String operationalRecordId(String kind, String templateId) {
        String kindCode = switch (kind) {
            case "REPORT" -> "SIG";
            case "EVENT" -> "EVT";
            case "MISSION" -> "MIS";
            case "PATIENT" -> "VIC";
            case "TEAM" -> "EQ";
            case "PERSON" -> "PER";
            case "RESOURCE" -> "RES";
            case "FACILITY" -> "SAN";
            case "SHELTER" -> "CTR";
            default -> throw new IllegalArgumentException("Type de dossier de scénario non pris en charge.");
        };
        String recordId = "SIM-" + id + "-" + kindCode + "-" + templateId;
        if (recordId.length() > 80) throw new IllegalArgumentException("Référence opérationnelle trop longue.");
        return recordId;
    }

    public ReportTemplate report(String templateId) {
        return reports.stream().filter(item -> item.id.equals(templateId)).findFirst().orElse(null);
    }

    public EventTemplate event(String templateId) {
        return events.stream().filter(item -> item.id.equals(templateId)).findFirst().orElse(null);
    }

    public MissionTemplate mission(String templateId) {
        return missions.stream().filter(item -> item.id.equals(templateId)).findFirst().orElse(null);
    }

    public List<CasualtyDraft> casualtyDrafts() {
        List<CasualtyDraft> result = new ArrayList<>();
        for (PopulationGroup group : populationGroups) {
            if (!group.kind.equals("casualty")) continue;
            for (int i = 1; i <= group.count; i++) {
                result.add(new CasualtyDraft(group, i, operationalRecordId("PATIENT", group.id + "-" + String.format(Locale.ROOT, "%02d", i))));
            }
        }
        return List.copyOf(result);
    }

    public State seed() {
        validate();
        State state = new State();
        for (TeamTemplate item : teams) {
            if (item.people == null) continue;
            String owner = ModuleCatalog.executionContext(item.module).name();
            String teamId = operationalRecordId("TEAM", item.id);
            Record team = Record.of(teamId, "TEAM", item.name, owner, "DISPONIBLE",
                item.notes, area, item.people, 0)
                .put("module", item.module).put("scenarioId", id)
                .put("area", area).put("specialty", item.specialty).put("responsible", "Responsable fictif · à confirmer")
                .put("contact", "Canal d'exercice · à confirmer");
            state.records.put(teamId, team);
            for (int i = 1; i <= item.people; i++) {
                String personId = operationalRecordId("PERSON", item.id + "-" + String.format(Locale.ROOT, "%03d", i));
                Record person = Record.of(personId, "PERSON", "Intervenant fictif " + item.name + " " + i,
                    owner, "DISPONIBLE", "Fiche synthétique générée pour l'exercice uniquement.", area, 0, 0)
                    .put("module", item.module).put("scenarioId", id)
                    .put("teamId", team.id).put("function", i == 1 ? "Chef d'équipe · fictif" : "Intervenant · fictif")
                    .put("qualification", item.specialty);
                state.records.put(person.id, person);
            }
        }
        for (ResourceTemplate item : resources) {
            if (item.quantity == null) continue;
            String owner = ModuleCatalog.executionContext(item.module).name();
            Record resource = Record.of(operationalRecordId("RESOURCE", item.id), "RESOURCE", item.title,
                owner, "DISPONIBLE", item.notes, area, 0, item.quantity)
                .put("module", item.module).put("scenarioId", id)
                .put("area", area).put("category", item.category).put("unit", item.unit);
            state.records.put(resource.id, resource);
        }
        for (FacilityTemplate item : facilities) {
            if (item.capacity == null) continue;
            String owner = ModuleCatalog.executionContext(item.module).name();
            int occupied = item.occupied == null ? 0 : item.occupied;
            Record facility = Record.of(operationalRecordId("FACILITY", item.id), "FACILITY", item.title,
                owner, "OUVERT", item.notes, area, occupied, item.capacity)
                .put("module", item.module).put("scenarioId", id)
                .put("area", area).put("specialty", "À confirmer").put("responsible", "Responsable fictif · à confirmer");
            state.records.put(facility.id, facility);
        }
        for (ShelterTemplate item : shelters) {
            if (item.capacity == null) continue;
            String owner = ModuleCatalog.executionContext(item.module).name();
            int occupied = item.occupied == null ? 0 : item.occupied;
            Record shelter = Record.of(operationalRecordId("SHELTER", item.id), "SHELTER", item.title,
                owner, "PRÊT", item.notes, area, occupied, item.capacity)
                .put("module", item.module).put("scenarioId", id)
                .put("area", area).put("beds", item.capacity).put("responsible", "Responsable fictif · à confirmer");
            state.records.put(shelter.id, shelter);
        }
        state.log("SYSTEM", "SCÉNARIO FICTIF PRÉPARÉ", title + " · " + reports.size() + " signalement(s) à saisir · "
            + events.size() + " événement(s) à ouvrir · " + missions.size() + " mission(s) à créer");
        return state;
    }

    public boolean criterionMet(CompletionCriterion criterion, State state, String run) {
        if (criterion == null || state == null) return false;
        return switch (criterion.type) {
            case "manual" -> true;
            case "participants-ready" -> modules.stream().filter(item -> item.required)
                .allMatch(item -> state.get(Exercise.readyIdForRun(run, item.code)) != null);
            case "all" -> criterion.rules.stream().allMatch(item -> criterionMet(item, state, run));
            case "any" -> criterion.rules.stream().anyMatch(item -> criterionMet(item, state, run));
            case "record-count" -> records(state, criterion).size() >= criterion.minimum;
            case "record-status-count" -> records(state, criterion).stream()
                .filter(record -> record.status.equals(criterion.status)).count() >= criterion.minimum;
            case "field-match-count" -> records(state, criterion).stream()
                .filter(record -> record.f(criterion.field).equals(criterion.equals)).count() >= criterion.minimum;
            case "event-activated" -> state.byKind("EVENT").stream()
                .filter(record -> record.f("orsec").equals("Oui") || Set.of("ACTIVE", "ACTIVÉE").contains(record.f("orsecState")))
                .count() >= criterion.minimum;
            case "missions-complete" -> state.byKind("MISSION").stream()
                .filter(record -> record.status.equals("TERMINÉE")).count() >= criterion.minimum;
            case "evacuation-count" -> state.byKind("EVACUATION").stream()
                .filter(record -> !record.status.equals("ANNULÉE")).mapToInt(record -> record.number).sum() >= criterion.minimum;
            case "admission-count" -> state.byKind("ADMISSION").stream()
                .filter(record -> record.status.equals("CONFIRMÉE")).mapToInt(record -> record.number).sum() >= criterion.minimum;
            case "orsec-lifted" -> state.byKind("EVENT").stream()
                .anyMatch(record -> record.f("orsecState").equals("LEVÉE"));
            default -> false;
        };
    }

    private List<Record> records(State state, CompletionCriterion criterion) {
        return state.byKind(criterion.kind).stream().filter(record -> {
            if (criterion.module.isBlank()) return true;
            String actual = ModuleCatalog.canonicalCode(record.f("module"));
            if (actual == null) actual = ModuleCatalog.moduleOwner(record.owner);
            return criterion.module.equals(actual);
        }).toList();
    }

    public Set<String> requiredModules() {
        Set<String> result = new LinkedHashSet<>();
        modules.stream().filter(item -> item.required).forEach(item -> result.add(item.code));
        return Set.copyOf(result);
    }

    public String moduleResponsibility(String code) {
        return modules.stream().filter(item -> item.code.equals(code)).map(item -> item.responsibility).findFirst().orElse("");
    }

    public String summary() {
        return title + "\n" + hazardType + " · " + durationLabel(durationMinutes) + " · " + area + "\n\n"
            + description + "\n\nMétéo : " + nonBlank(weather.summary, "non précisée")
            + (weather.wind.isBlank() ? "" : "\nVent : " + weather.wind)
            + (weather.temperature.isBlank() ? "" : "\nTempérature : " + weather.temperature)
            + (weather.conditions.isBlank() ? "" : "\nConditions : " + weather.conditions)
            + "\n\nModules participants (" + modules.size() + ")\n"
            + bullets(modules.stream().map(item -> (item.required ? "Requis · " : "Appui · ")
                + ModuleCatalog.label(item.code) + " — " + item.responsibility).toList())
            + "\n\nObjectifs\n" + bullets(objectives)
            + "\n\nZones / secteurs (" + zones.size() + ")\n"
            + bullets(zones.stream().map(item -> item.name + " · " + item.posture + " · " + item.location + "\n  Objectif : " + item.objective
                + (item.notes.isBlank() ? "" : "\n  Note : " + item.notes)).toList())
            + "\n\nPopulation cible\n" + bullets(populationGroups.stream().map(item -> item.count + " · " + item.label
                + (item.triage.isBlank() ? "" : " · triage " + item.triage)
                + (item.needs.isBlank() ? "" : " · besoins " + item.needs)
                + (item.notes.isBlank() ? "" : "\n  " + item.notes)).toList())
            + "\n\nÉquipes / moyens à préparer\n" + bullets(teams.stream().map(item -> item.name + " · " + ModuleCatalog.label(item.module)
                + " · effectif " + (item.people == null ? "à confirmer" : item.people)
                + (item.notes.isBlank() ? "" : "\n  " + item.notes)).toList())
            + bullets(resources.stream().map(item -> item.title + " · " + ModuleCatalog.label(item.module)
                + " · quantité " + (item.quantity == null ? "à confirmer" : item.quantity + " " + item.unit)
                + (item.notes.isBlank() ? "" : "\n  " + item.notes)).toList())
            + "\n\nSignalements prévus (" + reports.size() + ")\n"
            + bullets(reports.stream().map(item -> item.id + " · T+" + durationLabel(item.minutesFromStart) + " · " + item.title
                + "\n  " + item.detail + (item.reliability.isBlank() ? "" : "\n  Fiabilité : " + item.reliability)).toList())
            + "\n\nÉvénements à ouvrir (" + events.size() + ")\n"
            + bullets(events.stream().map(item -> item.id + " · " + item.title + " · " + item.type + " · gravité " + item.severity + "/5"
                + "\n  " + item.detail + (item.activationPlans.isEmpty() ? "" : "\n  Plans : " + String.join("; ", item.activationPlans))).toList())
            + "\n\nMissions à créer (" + missions.size() + ")\n"
            + bullets(missions.stream().map(item -> item.id + " · " + ModuleCatalog.label(item.module) + " · " + item.title
                + "\n  " + item.objective
                + (item.resourceRequirements.isBlank() ? "" : "\n  Moyens : " + item.resourceRequirements)
                + (item.expectedOutcome.isBlank() ? "" : "\n  Résultat attendu : " + item.expectedOutcome)).toList())
            + "\n\nChronologie (" + timeline.size() + " étapes)\n"
            + bullets(timeline.stream().map(item -> "T+" + durationLabel(item.minutesFromStart) + " · " + item.title
                + "\n  " + item.instruction
                + "\n  Modules : " + moduleLabels(item.participantModules)
                + "\n  Actions : " + String.join("; ", item.expectedActions)
                + (item.simulatedOfflineModules.isEmpty() ? "" : "\n  Coupure simulée : " + moduleLabels(item.simulatedOfflineModules))).toList())
            + "\n\nCritères de réussite\n" + bullets(successCriteria)
            + (debriefQuestions.isEmpty() ? "" : "\n\nRetour d'expérience\n" + bullets(debriefQuestions))
            + (facilitatorNotes.isEmpty() ? "" : "\n\nNotes du facilitateur\n" + bullets(facilitatorNotes))
            + "\n\nGARDE-FOU : " + safetyNotice;
    }

    public static String durationLabel(int minutes) {
        return String.format(Locale.ROOT, "%02d:%02d", Math.max(0, minutes) / 60, Math.max(0, minutes) % 60);
    }

    private static String moduleLabels(List<String> codes) {
        return codes.stream().map(ModuleCatalog::label).reduce((a, b) -> a + ", " + b).orElse("—");
    }

    private static String bullets(List<String> lines) {
        if (lines.isEmpty()) return "  (aucun élément défini)\n";
        return lines.stream().map(line -> "  • " + line + "\n").reduce("", String::concat);
    }

    private static String nonBlank(String value, String fallback) { return value == null || value.isBlank() ? fallback : value; }
}
