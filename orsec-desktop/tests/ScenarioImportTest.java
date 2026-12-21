package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Import safety, canonical participation, and server-authoritative DEMO session checks. */
public final class ScenarioImportTest {
    private static int checks;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("PASS " + (++checks) + ": " + message);
    }

    private static AccountSession session(String module) {
        return new AccountSession("scenario-import-test-token-0123456789abcdef", UUID.randomUUID().toString(),
            "scenario.coordinator", "Scenario Coordinator", SecurityProfile.COORDINATEUR,
            List.of(module), "", "", System.currentTimeMillis() + 60_000).withModuleContext(module);
    }

    private static Operation authenticatedCreate(String module, Record record) {
        Operation operation = Operation.create(module, record);
        // ServerHost maps the authenticated module slug to its legacy domain actor before engine validation.
        operation.actor = ModuleCatalog.executionContext(module).name();
        return operation;
    }

    private static HttpResponse<byte[]> post(HttpClient http, AccountSession session, String module,
                                              String path, String run, String contentType, byte[] body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://127.0.0.1:4178" + path))
            .timeout(Duration.ofSeconds(10)).header("Authorization", "Bearer " + session.token())
            .header("X-ORSEC-MODULE", module).header("X-ORSEC-RUN", run)
            .header("Content-Type", contentType).POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        return http.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("orsec.demo", "true");
        System.setProperty("user.home", Files.createTempDirectory("orsec-scenario-import-").toString());

        SimulationScenario sample = SimulationScenario.protectionCivil();
        check(sample.schemaVersion == SimulationScenario.SCHEMA_VERSION, "bundled Protection civile scenario validates at current schema version");
        check(sample.durationMinutes == 1440 && sample.timeline.size() == 10, "24-hour scenario has a complete, bounded facilitator timeline");
        check(sample.zones.size() == 5 && sample.zones.stream().filter(z -> z.posture.startsWith("Offensive")).count() == 3,
            "five supplied sectors preserve the three-offensive / two-protection split");
        check(sample.modules.size() == ModuleCatalog.modules().size()
                && sample.modules.stream().allMatch(m -> ModuleCatalog.isModule(m.code)),
            "all participant identities are canonical modules, not PC posts");
        check(ModuleCatalog.modules().stream().allMatch(m -> ModuleCatalog.canOpenPage(session(m.code()), "Simulation"))
                && ModuleCatalog.routeModule("Simulation").equals(ModuleCatalog.EXPERTISE),
            "all assigned modules can open shared simulation instructions while Expertise owns the facilitator route");
        SimulationScenario authoringTemplate = SimulationScenario.authoringTemplate();
        check(authoringTemplate.modules.size() == 14 && authoringTemplate.timeline.size() == 2
                && authoringTemplate.timeline.stream().flatMap(step -> step.participantModules.stream()).allMatch(ModuleCatalog::isModule),
            "scenario creator starts from a valid editable template with all 14 canonical modules");
        List<String> classicParticipants = Exercise.participantModules(Exercise.STEPS.get(0));
        check(classicParticipants.size() == 13
                && classicParticipants.containsAll(ModuleCatalog.modules().stream().map(ModuleCatalog.Module::code)
                    .filter(module -> !module.equals(ModuleCatalog.EXPERTISE)).toList())
                && !classicParticipants.contains(ModuleCatalog.EXPERTISE)
                && classicParticipants.stream().allMatch(ModuleCatalog::isModule)
                && classicParticipants.stream().map(ModuleCatalog::label).noneMatch(label -> label.matches("PC0?[1-7]")),
            "classic exercise exposes all 13 operational modules by name while Expertise and bilan facilitates");
        check(Exercise.participantModules(Exercise.STEPS.get(15)).equals(List.of(ModuleCatalog.EXPERTISE)),
            "the classic return-of-experience step is assigned to Expertise et bilan rather than a legacy post");
        check(Exercise.SCENARIOS.equals(List.of("Incendie", "Inondation", "Séisme")),
            "the classic Incendie, Inondation, and Séisme exercise choices remain separate from JSON scenarios");
        ServerEngine classicEngine = new ServerEngine(AppPaths.data().resolve("classic-scenario-state.bin"));
        var classicStart = classicEngine.exercise("start", "Incendie", "");
        State classicState = classicEngine.snapshot();
        Record classicRun = Exercise.current(classicState);
        check(classicStart.ok() && classicRun != null, "classic exercise can start in isolated DEMO mode");
        String supportingModule = ModuleCatalog.TRANSPORT;
        Record supportingAck = Record.of(Exercise.readyId(classicState, supportingModule), "EXERCISE_ACK",
                "Présence · " + ModuleCatalog.label(supportingModule), ModuleCatalog.executionContext(supportingModule).name(),
                "PRÊT", "Démo", classicRun.location, 0, 0)
            .put("module", supportingModule).put("run", Exercise.run(classicState));
        check(classicEngine.applyAuthenticated(authenticatedCreate(supportingModule, supportingAck),
                session(supportingModule)).ok()
                && Exercise.moduleReady(classicEngine.snapshot(), supportingModule)
                && !Exercise.done(classicEngine.snapshot()),
            "classic attendance uses independent canonical module IDs and does not bypass its public-information start gate");
        State beforeStartGate = classicEngine.snapshot();
        String startModule = ModuleCatalog.PUBLIC_INFORMATION;
        Record startAck = Record.of(Exercise.readyId(beforeStartGate, startModule), "EXERCISE_ACK",
                "Présence · " + ModuleCatalog.label(startModule), ModuleCatalog.executionContext(startModule).name(),
                "PRÊT", "Démo", classicRun.location, 0, 0)
            .put("module", startModule).put("run", Exercise.run(beforeStartGate));
        boolean startAckAccepted = classicEngine.applyAuthenticated(authenticatedCreate(startModule, startAck),
            session(startModule)).ok();
        check(startAckAccepted && Exercise.done(classicEngine.snapshot())
                && classicEngine.exercise("next", "", Exercise.run(classicEngine.snapshot())).ok()
                && Exercise.current(classicEngine.snapshot()).number == 1,
            "Information du public confirms classic exercise start; module participation advances through the existing workflow");
        check(sample.casualtyDrafts().size() == 8
                && sample.populationGroups.stream().filter(g -> g.kind.equals("fatality")).mapToInt(g -> g.count).sum() == 2,
            "only eight injured-person drafts are generated; the two aggregate fatalities remain non-patient data");
        check(sample.populationGroups.stream().filter(g -> g.kind.equals("evacuees")).mapToInt(g -> g.count).sum() == 30,
            "the source's thirty people moved to safety remain an aggregate scenario target");
        check(sample.missions.stream().allMatch(m -> m.peopleRequired == null),
            "unspecified mission staffing stays unknown rather than being converted to zero");

        String normalized = sample.toJson();
        SimulationScenario roundTrip = SimulationScenario.parse(normalized);
        check(roundTrip.id.equals(sample.id) && roundTrip.missions.size() == sample.missions.size(),
            "strict JSON round-trip retains scenario structure and mission references");
        check(sample.seed().records.isEmpty(), "scenario seed does not create real-looking reports, events, patients, or missions");
        SimulationScenario withExplicitInventory = SimulationScenario.parse(normalized);
        withExplicitInventory.teams.get(0).people = 2;
        withExplicitInventory.resources.get(0).quantity = 3;
        withExplicitInventory.shelters.get(0).capacity = 40;
        State seeded = withExplicitInventory.seed();
        String teamId = withExplicitInventory.operationalRecordId("TEAM", withExplicitInventory.teams.get(0).id);
        String resourceId = withExplicitInventory.operationalRecordId("RESOURCE", withExplicitInventory.resources.get(0).id);
        String shelterId = withExplicitInventory.operationalRecordId("SHELTER", withExplicitInventory.shelters.get(0).id);
        Record seededTeam = seeded.get(teamId);
        check(seededTeam != null && teamId.equals(seededTeam.id),
            "explicitly staffed demo teams are stored under their generated record IDs");
        check(seeded.byKind("PERSON").size() == 2 && seeded.get(resourceId).capacity == 3
                && seeded.get(shelterId).capacity == 40,
            "only explicit inventory counts seed fictional personnel, resources, and shelter capacity");
        check(seededTeam.f("exerciseId").isBlank() && seededTeam.f("scenarioId").equals(sample.id),
            "custom scenario inventory is tagged by scenario without contaminating legacy Tichy exercise scope");
        boolean staffingCapRejected = false;
        try {
            SimulationScenario tooManyPeople = SimulationScenario.parse(normalized);
            tooManyPeople.teams.forEach(team -> team.people = 500);
            tooManyPeople.seed();
        } catch (IllegalArgumentException expected) { staffingCapRejected = true; }
        check(staffingCapRejected, "scenario seeding caps generated personnel to prevent inventory expansion abuse");

        boolean legacyRejected = false;
        try { SimulationScenario.parse(normalized.replace("\"code\":\"secours-evacuation\"", "\"code\":\"PC02\"")); }
        catch (IllegalArgumentException expected) { legacyRejected = true; }
        check(legacyRejected, "legacy PC identity is rejected as a scenario participant module");

        boolean unknownRejected = false;
        try { SimulationScenario.parse(normalized.replaceFirst("\\{", "{\"exec\":\"java.lang.Runtime\",")); }
        catch (IllegalArgumentException expected) { unknownRejected = true; }
        check(unknownRejected, "unknown root fields and executable-code-shaped payloads are rejected");

        boolean badReferenceRejected = false;
        try { SimulationScenario.parse(normalized.replace("\"eventRef\":\"evenement-feu-foret\"", "\"eventRef\":\"missing-event\"")); }
        catch (IllegalArgumentException expected) { badReferenceRejected = true; }
        check(badReferenceRejected, "dangling template references are rejected before the scenario is used");

        boolean crossOwnerRejected = false;
        try {
            SimulationScenario invalidAssignment = SimulationScenario.parse(normalized);
            invalidAssignment.mission("mission-protection-evacuation").resourceRefs.add("transport-personnes-simule");
            invalidAssignment.validate();
        } catch (IllegalArgumentException expected) { crossOwnerRejected = true; }
        check(crossOwnerRejected, "mission resource references cannot cross canonical module ownership");

        boolean tooDeepRejected = false;
        try {
            String nested = "[".repeat(40) + "0" + "]".repeat(40);
            SimulationScenario.parse(nested);
        } catch (IllegalArgumentException expected) { tooDeepRejected = true; }
        check(tooDeepRejected, "pathological JSON nesting is rejected before recursive parsing");

        boolean tooLargeRejected = false;
        try { SimulationScenario.parse(" ".repeat(SimulationScenario.MAX_JSON_BYTES + 1)); }
        catch (IllegalArgumentException expected) { tooLargeRejected = true; }
        check(tooLargeRejected, "scenario byte limit is enforced before parsing");

        Path fixture = AppPaths.data().resolve("scenario-state.bin");
        ServerEngine engine = new ServerEngine(fixture);
        var start = engine.exercise("start-json", normalized, "");
        check(start.ok(), "server accepts the same validated structured scenario in isolated DEMO mode: " + start.detail);
        State started = engine.snapshotWithExerciseProgress();
        Record run = Exercise.current(started);
        check(run != null && Exercise.custom(run) && run.capacity == sample.timeline.size()
                && Exercise.scenario(run).id.equals(sample.id),
            "shared session persists bounded validated JSON and exposes dynamic step count");
        check(Exercise.participantModules(run).stream().allMatch(ModuleCatalog::isModule)
                && Exercise.participantModules(run).stream().noneMatch(x -> x.startsWith("PC")),
            "active step participants resolve only to canonical module slugs");
        check(!Exercise.done(started) && Exercise.stepTitle(run).equals(sample.timeline.get(0).title),
            "progress criteria are evaluated on the authoritative server state");

        String participant = ModuleCatalog.PUBLIC_SAFETY;
        Record ready = Record.of(Exercise.readyId(started, participant), "EXERCISE_ACK",
                "Presence confirmed · Security", ModuleCatalog.executionContext(participant).name(), "PRÊT",
                "Demo only", run.location, 0, 0)
            .put("module", participant).put("run", Exercise.run(started)).put("scenarioId", sample.id);
        AccountSession member = session(participant);
        check(engine.applyAuthenticated(authenticatedCreate(participant, ready), member).ok(),
            "a required canonical module can confirm attendance with server-bound identity");
        State sharedAttendance = PermissionPolicy.filterSnapshot(session(ModuleCatalog.ENERGY), engine.snapshot());
        check(sharedAttendance.get(ready.id) != null,
            "all assigned exercise modules can see shared attendance progress without gaining write access");

        String optional = ModuleCatalog.GENERAL_SECRETARIAT;
        Record forbidden = Record.of(Exercise.readyId(engine.snapshot(), optional), "EXERCISE_ACK",
                "Presence · optional", ModuleCatalog.executionContext(optional).name(), "PRÊT", "", run.location, 0, 0)
            .put("module", optional).put("run", Exercise.run(engine.snapshot())).put("scenarioId", sample.id);
        check(!engine.applyAuthenticated(authenticatedCreate(optional, forbidden), session(optional)).ok(),
            "an optional module cannot satisfy a required-participant acknowledgement gate");

        Record crossModule = ready.copy();
        crossModule.id = "READY-" + Exercise.run(engine.snapshot()) + "-forged-module";
        check(!engine.applyAuthenticated(authenticatedCreate(ModuleCatalog.EXPERTISE, crossModule), session(ModuleCatalog.EXPERTISE)).ok(),
            "an instructor module cannot forge another module's attendance record");

        String staleRun = "000000000000";
        check(!engine.exercise("next", "", staleRun).ok(), "stale scenario clients cannot advance the shared run");
        check(engine.snapshot().verifyJournal(), "scenario import and participation preserve the journal chain");

        ServerHost api = new ServerHost(fixture);
        ClientService outageClient = null;
        ClientService reloadedClient = null;
        try {
            api.start(4178);
            AccountSession apiAdmin = api.accountService().bootstrap("scenario-api-admin", "Scenario API admin",
                "Scenario-only-password-42".toCharArray(), InetAddress.getLoopbackAddress());
            HttpClient apiHttp = HttpClient.newBuilder()
                .sslContext(TlsSupport.pinnedClientContext(api.fingerprint()))
                .sslParameters(TlsSupport.pinnedClientParameters())
                .connectTimeout(Duration.ofSeconds(5)).version(HttpClient.Version.HTTP_1_1).build();
            String currentRun = Exercise.run(api.engine().snapshot());
            HttpResponse<byte[]> apiImport = post(apiHttp, apiAdmin, ModuleCatalog.EXPERTISE,
                "/api/exercise?action=start-json", currentRun, "application/json; charset=utf-8",
                normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            check(apiImport.statusCode() == 200 && Codec.result(apiImport.body()).ok()
                    && Exercise.custom(Exercise.current(api.engine().snapshot())),
                "authenticated TLS API imports the bounded JSON body into a shared DEMO session");

            String apiRun = Exercise.run(api.engine().snapshot());
            HttpResponse<byte[]> wrongModuleStart = post(apiHttp, apiAdmin, ModuleCatalog.GENERAL_SECRETARIAT,
                "/api/exercise?action=start-json", apiRun, "application/json", normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            check(wrongModuleStart.statusCode() == 403 && Exercise.run(api.engine().snapshot()).equals(apiRun),
                "the shared exercise API rejects control requests outside the Expertise module");

            System.setProperty("orsec.demo", "false");
            try {
                HttpResponse<byte[]> productionStart = post(apiHttp, apiAdmin, ModuleCatalog.EXPERTISE,
                    "/api/exercise?action=start-json", apiRun, "application/json", normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                check(productionStart.statusCode() == 403 && Exercise.run(api.engine().snapshot()).equals(apiRun),
                    "the HTTP import endpoint fails closed outside the isolated DEMO profile");
            } finally { System.setProperty("orsec.demo", "true"); }

            String participantModule = ModuleCatalog.PUBLIC_SAFETY;
            State apiState = api.engine().snapshot();
            Record apiReady = Record.of(Exercise.readyId(apiState, participantModule), "EXERCISE_ACK",
                    "Presence · " + ModuleCatalog.label(participantModule), ModuleCatalog.executionContext(participantModule).name(),
                    "PRÊT", "", Exercise.current(apiState).location, 0, 0)
                .put("module", participantModule).put("run", Exercise.run(apiState)).put("scenarioId", sample.id);
            HttpResponse<byte[]> acceptedAck = post(apiHttp, apiAdmin, participantModule, "/api/apply", apiRun,
                "application/octet-stream", Codec.operation(Operation.create(participantModule, apiReady)));
            check(acceptedAck.statusCode() == 200 && Codec.result(acceptedAck.body()).ok()
                    && api.engine().snapshot().get(apiReady.id) != null,
                "the authenticated records API accepts a required module attendance acknowledgement");

            String optionalModule = ModuleCatalog.GENERAL_SECRETARIAT;
            State current = api.engine().snapshot();
            Record optionalAck = Record.of(Exercise.readyId(current, optionalModule), "EXERCISE_ACK",
                    "Presence · optional", ModuleCatalog.executionContext(optionalModule).name(), "PRÊT", "",
                    Exercise.current(current).location, 0, 0)
                .put("module", optionalModule).put("run", Exercise.run(current)).put("scenarioId", sample.id);
            HttpResponse<byte[]> rejectedAck = post(apiHttp, apiAdmin, optionalModule, "/api/apply", apiRun,
                "application/octet-stream", Codec.operation(Operation.create(optionalModule, optionalAck)));
            check(rejectedAck.statusCode() == 200 && "FORBIDDEN".equals(Codec.result(rejectedAck.body()).code),
                "the server rejects an optional module attendance acknowledgement even for an administrator");

            HttpResponse<byte[]> jump = post(apiHttp, apiAdmin, ModuleCatalog.EXPERTISE,
                "/api/exercise?action=jump&scenario=6", apiRun, "application/octet-stream", new byte[0]);
            check(jump.statusCode() == 200 && Codec.result(jump.body()).ok()
                    && Exercise.current(api.engine().snapshot()).number == 5,
                "the shared API updates dynamic scenario progress without creating operational records");
            outageClient = new ClientService(apiAdmin, ModuleCatalog.TELECOMMUNICATIONS,
                "127.0.0.1", api.fingerprint());
            String outageStatus = outageClient.sync();
            check(outageClient.forcedOffline() && !outageClient.connected() && outageStatus.contains("Coupure d’exercice"),
                "a declared step outage isolates only the assigned module client");
            reloadedClient = new ClientService(apiAdmin, ModuleCatalog.TELECOMMUNICATIONS,
                "127.0.0.1", api.fingerprint());
            Record restored = Exercise.current(reloadedClient.getState());
            check(reloadedClient.forcedOffline() && Exercise.custom(restored) && restored.number == 5,
                "the module restores its last shared scenario snapshot and outage marker from its private cache");
            reloadedClient.forceOffline(false);
            reloadedClient.sync();
            check(reloadedClient.connected() && !reloadedClient.forcedOffline(),
                "the module reconnects after its simulated outage without repeating the same cut");
            check(api.engine().snapshot().verifyJournal(), "HTTP scenario control and acknowledgements preserve the journal chain");
        } finally {
            if (reloadedClient != null) { reloadedClient.forceOffline(false); reloadedClient.logout(); }
            if (outageClient != null) { outageClient.forceOffline(false); outageClient.logout(); }
            api.stop();
        }
        System.out.println("ALL " + checks + " SCENARIO IMPORT CHECKS PASSED");
    }
}
