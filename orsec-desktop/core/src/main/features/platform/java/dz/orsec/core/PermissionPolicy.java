package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.util.*;

/** Profile × module authorization. The Role enum is confined to a legacy domain adapter. */
public final class PermissionPolicy {
    private static final Set<String> VICTIM_KINDS = Set.of("PATIENT", "ADMISSION", CaseAssignments.KIND);
    private static final Set<String> DIRECTOR_EVENT_FIELDS = Set.of(
        "severityReason", "severityValidatedBy", "severityValidatedAt", "severityPrevious", "severityCurrent");

    private PermissionPolicy() { }

    public static boolean canRead(AccountService.Account account, Record record) {
        if (account == null || record == null) return false;
        if (account.profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) return canReadHumanitarian(account, record);
        if (VICTIM_KINDS.contains(record.kind) && !canReadVictims(account)) return false;
        if (record.kind.equals(HumanitarianModule.TASK_KIND) || record.kind.equals(HumanitarianModule.UPDATE_KIND)) {
            return ModuleCatalog.hasModule(account, ModuleCatalog.SOLIDARITY);
        }
        if (record.kind.equals("EVENT")) return ModuleCatalog.modulesForRecord(record).stream()
            .anyMatch(module -> ModuleCatalog.hasModule(account, module));
        if (record.kind.equals("AUDIT_CORRECTION")) return account.profile == SecurityProfile.AUDITEUR
            && ModuleCatalog.hasModule(account, ModuleCatalog.EXPERTISE);
        return ModuleCatalog.modulesForRecord(record).stream().anyMatch(module -> ModuleCatalog.hasModule(account, module));
    }

    public static boolean canRead(AccountSession session, Record record) {
        if (session == null || record == null) return false;
        if (session.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE) return canReadHumanitarian(session, record);
        if (VICTIM_KINDS.contains(record.kind) && !canReadVictims(session)) return false;
        if (record.kind.equals(HumanitarianModule.TASK_KIND) || record.kind.equals(HumanitarianModule.UPDATE_KIND)) {
            return ModuleCatalog.hasModule(session, ModuleCatalog.SOLIDARITY);
        }
        if (record.kind.equals("EVENT")) return ModuleCatalog.modulesForRecord(record).stream()
            .anyMatch(module -> ModuleCatalog.hasModule(session, module));
        if (record.kind.equals("AUDIT_CORRECTION")) return session.profile() == SecurityProfile.AUDITEUR
            && ModuleCatalog.hasModule(session, ModuleCatalog.EXPERTISE);
        return ModuleCatalog.modulesForRecord(record).stream().anyMatch(module -> ModuleCatalog.hasModule(session, module));
    }

    public static State filterSnapshot(AccountService.Account account, State state) {
        Objects.requireNonNull(state, "state");
        State filtered = state.copy();
        filtered.records.values().removeIf(record -> !canRead(account, record));
        if (!canReadOperationalJournal(account)) filtered.journal.clear();
        if (!ModuleCatalog.hasModule(account, ModuleCatalog.EXPERTISE)) maskSeverity(filtered);
        filterLegacyRecipients(filtered, account.modules);
        redactVictimDetails(account, filtered);
        return filtered;
    }

    public static State filterSnapshot(AccountSession session, State state) {
        Objects.requireNonNull(state, "state");
        State filtered = state.copy();
        filtered.records.values().removeIf(record -> !canRead(session, record));
        if (!canReadOperationalJournal(session)) filtered.journal.clear();
        if (!ModuleCatalog.hasModule(session, ModuleCatalog.EXPERTISE)) maskSeverity(filtered);
        filterLegacyRecipients(filtered, session.modules());
        redactVictimDetails(session, filtered);
        return filtered;
    }

    private static void maskSeverity(State filtered) {
        for (Record event : filtered.byKind("EVENT")) {
            event.number = 0;
            for (String field : DIRECTOR_EVENT_FIELDS) event.fields.remove(field);
        }
    }

    public static boolean canWrite(AccountSession session, Operation operation, State state) {
        if (session == null) return false;
        String module = operationModule(operation, session.activeModule());
        if (module == null || !ModuleCatalog.canOpenModule(session, module)
            || !session.activeModule().isBlank() && !session.activeModule().equals(module)) return false;
        Role actor = ModuleCatalog.executionContext(module);
        AccountService.Account account = accountView(session);
        return canWriteAs(account, actor, module, operation, state);
    }

    /** Compatibility/domain-fixture entry point; production account records never contain a post. */
    public static boolean canWrite(AccountService.Account account, Operation operation, State state) {
        if (account == null || operation == null) return false;
        String module = operationModule(operation, "");
        if (module == null || !ModuleCatalog.hasModule(account, module)) return false;
        return canWriteAs(account, ModuleCatalog.executionContext(module), module, operation, state);
    }

    private static boolean canWriteAs(AccountService.Account account, Role actor, String module,
                                      Operation operation, State state) {
        if (account == null || operation == null || operation.record == null || state == null) return false;
        Record proposed = operation.record;
        if (!ModuleCatalog.writableModulesForRecord(proposed).contains(module)) return false;
        String suppliedActor = Objects.toString(operation.actor, "");
        if (!suppliedActor.isBlank() && !suppliedActor.equals(module) && !suppliedActor.equals(actor.name())) return false;
        Record existing = state.get(proposed.id);
        Operation domainOperation = domainOperation(operation, actor);

        if (account.profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            return canWriteHumanitarian(account, domainOperation, state, existing, module);
        }
        if (proposed.kind.equals(HumanitarianModule.TASK_KIND) || proposed.kind.equals(HumanitarianModule.UPDATE_KIND)) {
            return proposed.kind.equals(HumanitarianModule.TASK_KIND)
                && account.profile == SecurityProfile.RESPONSABLE_CRISE
                && module.equals(ModuleCatalog.SOLIDARITY);
        }
        if (proposed.kind.equals("AUDIT_CORRECTION")) {
            return account.profile == SecurityProfile.AUDITEUR && operation.mode.equals("CREATE")
                && module.equals(ModuleCatalog.EXPERTISE);
        }
        if (proposed.kind.equals("EXERCISE_ACK")) {
            Record exercise=Exercise.current(state);
            String participant=ModuleCatalog.canonicalCode(proposed.f("module"));
            boolean profileAllowed=Set.of(SecurityProfile.ADMINISTRATEUR,SecurityProfile.DIRECTEUR,
                SecurityProfile.RESPONSABLE_CRISE,SecurityProfile.COORDINATEUR,SecurityProfile.OPERATEUR).contains(account.profile);
            boolean personAllowed=account.profile!=SecurityProfile.OPERATEUR
                ||!Objects.toString(account.personnelId,"").isBlank();
            if(Exercise.custom(exercise)){
                return operation.mode.equals("CREATE")&&module.equals(participant)
                    &&Exercise.isRequiredModule(exercise,participant)&&profileAllowed&&personAllowed;
            }
            if(exercise!=null&&participant!=null){
                return operation.mode.equals("CREATE")&&module.equals(participant)
                    &&Exercise.participantModules(exercise).contains(participant)&&profileAllowed&&personAllowed;
            }
            return operation.mode.equals("CREATE") && module.equals(ModuleCatalog.EXPERTISE)
                && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.RESPONSABLE_CRISE).contains(account.profile);
        }
        if (Set.of("PLAN", TichyPlan.PLAN, TichyPlan.DECISION).contains(proposed.kind)) {
            return mayEditPlanCommand(account, operation, module);
        }
        if (proposed.kind.equals(TichyPlan.MEASURE)) {
            return mayEditPlanMeasure(account, operation, existing, module);
        }
        if (proposed.kind.equals(ServiceRegister.KIND)) {
            return mayEditServiceRegister(account, operation, existing, module);
        }
        if (proposed.kind.equals("MESSAGE") && !proposed.f("workPlan").isBlank()) {
            return mayEditPlanMessage(account, operation, module);
        }
        if (proposed.kind.equals("MISSION") && operation.mode.equals("CREATE")
            && !module.equals(ModuleCatalog.GENERAL_SECRETARIAT)) return false;

        return switch (account.profile) {
            case ADMINISTRATEUR, OBSERVATEUR, AUDITEUR -> false;
            case DIRECTEUR -> mayValidateSeverity(account, domainOperation, existing, module);
            case RESPONSABLE_CRISE -> mayManageIncident(account, domainOperation, existing, module);
            case COORDINATEUR -> mayCoordinate(domainOperation, existing, module);
            case OPERATEUR -> mayOperate(account, domainOperation, existing, state, module);
            case PARTENAIRE_HUMANITAIRE -> false;
        };
    }

    private static boolean mayEditPlanMessage(AccountService.Account account, Operation operation, String module) {
        String owner = ModuleCatalog.moduleForLegacyMeasure(operation.record.f("module"));
        if (module.equals(ModuleCatalog.GENERAL_SECRETARIAT)) {
            return Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR,
                SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.COORDINATEUR).contains(account.profile);
        }
        return owner != null && module.equals(owner)
            && Set.of(SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.COORDINATEUR,
                SecurityProfile.OPERATEUR).contains(account.profile);
    }

    private static boolean mayEditPlanCommand(AccountService.Account account, Operation operation, String module) {
        return module.equals(ModuleCatalog.GENERAL_SECRETARIAT)
            && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR,
                SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.COORDINATEUR).contains(account.profile)
            && (!operation.record.kind.equals(TichyPlan.DECISION) || operation.mode.equals("CREATE"));
    }

    private static boolean mayEditPlanMeasure(AccountService.Account account, Operation operation,
                                              Record existing, String module) {
        String owner = ModuleCatalog.moduleForMeasure(operation.record);
        if (owner == null || !owner.equals(module)) return false;
        if (existing != null && !owner.equals(ModuleCatalog.moduleForMeasure(existing))) return false;
        if (!Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR,
            SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.COORDINATEUR, SecurityProfile.OPERATEUR)
            .contains(account.profile)) return false;
        return operation.mode.equals("CREATE") ? existing == null : operation.mode.equals("EDIT") && existing != null;
    }

    private static boolean mayEditServiceRegister(AccountService.Account account, Operation operation,
                                                  Record existing, String module) {
        String owner = ModuleCatalog.moduleForServiceRegister(operation.record);
        if (owner == null || !owner.equals(module)) return false;
        if (existing != null && !owner.equals(ModuleCatalog.moduleForServiceRegister(existing))) return false;
        if (!Set.of(SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.COORDINATEUR,
            SecurityProfile.OPERATEUR).contains(account.profile)) return false;
        return operation.mode.equals("CREATE") ? existing == null : operation.mode.equals("EDIT") && existing != null;
    }

    private static String operationModule(Operation operation, String activeModule) {
        if (operation == null) return null;
        String module = ModuleCatalog.canonicalCode(operation.module);
        if (module != null) return module;
        module = ModuleCatalog.canonicalCode(activeModule);
        if (module != null) return module;
        try { return ModuleCatalog.legacyModuleFor(Role.valueOf(operation.actor)); }
        catch (RuntimeException ignored) { return null; }
    }

    private static Operation domainOperation(Operation operation, Role actor) {
        Operation normalized = new Operation();
        normalized.opId = operation.opId; normalized.actor = actor.name(); normalized.module = operation.module;
        normalized.mode = operation.mode; normalized.subject = operation.subject;
        normalized.baseVersion = operation.baseVersion; normalized.record = operation.record;
        normalized.time = operation.time;
        return normalized;
    }

    private static AccountService.Account accountView(AccountSession session) {
        AccountService.Account account = new AccountService.Account();
        account.id = session.accountId(); account.username = session.username(); account.displayName = session.displayName();
        account.profile = session.profile(); account.modules = new ArrayList<>(session.modules());
        account.organization = session.organization(); account.personnelId = session.personnelId(); account.active = true;
        return account;
    }

    public static boolean canUploadMedia(AccountSession actor, Record incident, State state) {
        if (actor == null || incident == null || !Set.of("REPORT", "EVENT").contains(incident.kind)
            || !canRead(actor, incident) || !ModuleCatalog.hasModule(actor, ModuleCatalog.PUBLIC_INFORMATION)
            || !activeContextMatches(actor, ModuleCatalog.PUBLIC_INFORMATION)) return false;
        return Set.of(SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.OPERATEUR).contains(actor.profile());
    }

    public static boolean canReadMedia(AccountSession actor, Record incident) {
        return actor != null && incident != null && Set.of("REPORT", "EVENT").contains(incident.kind)
            && ModuleCatalog.hasModule(actor, ModuleCatalog.PUBLIC_INFORMATION)
            && activeContextMatches(actor, ModuleCatalog.PUBLIC_INFORMATION) && canRead(actor, incident);
    }

    private static boolean activeContextMatches(AccountSession actor, String expectedModule) {
        return actor.activeModule().isBlank() || actor.activeModule().equals(expectedModule);
    }

    public static boolean canReadVictimDetails(AccountSession session) {
        if (session == null || !canReadVictims(session)) return false;
        String active = session.activeModule();
        return active.isBlank() || Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH).contains(active);
    }

    private static boolean canReadVictimDetails(AccountService.Account account) {
        return account != null && canReadVictims(account)
            && (ModuleCatalog.hasModule(account, ModuleCatalog.RESCUE)
                || ModuleCatalog.hasModule(account, ModuleCatalog.HEALTH));
    }

    public static void redactVictimDetails(AccountSession session, State state) {
        if (state != null && !canReadVictimDetails(session)) redactVictimDetails(state);
    }

    private static void redactVictimDetails(AccountService.Account account, State state) {
        if (state != null && !canReadVictimDetails(account)) redactVictimDetails(state);
    }

    private static void redactVictimDetails(State state) {
        for (Record patient : state.byKind("PATIENT")) {
            patient.title = "Prise en charge anonymisée";
            patient.detail = "";
            String event = patient.f("eventId"), mission = patient.f("missionId");
            String needs = patient.f("needs"), destination = patient.f("destinationId");
            String exercise = patient.f("exerciseId"), training = patient.f("training");
            patient.fields.clear();
            patient.put("eventId", event).put("missionId", mission).put("needs", needs)
                .put("destinationId", destination).put("exerciseId", exercise).put("training", training);
        }
    }

    /**
     * Old records encode message recipients and case ownership as PC names. Interpret those
     * values at the module boundary; they are not account assignments or authorization claims.
     */
    private static void filterLegacyRecipients(State state, Collection<String> modules) {
        Set<String> assigned = new LinkedHashSet<>();
        if (modules != null) modules.stream().map(ModuleCatalog::canonicalCode).filter(Objects::nonNull).forEach(assigned::add);
        state.records.values().removeIf(record -> {
            if (record.kind.equals("MESSAGE") && !messageVisibleToModules(record, assigned)) return true;
            if (TichyAlerts.tracked(record)) {
                boolean command = assigned.contains(ModuleCatalog.GENERAL_SECRETARIAT);
                boolean addressed = assigned.stream().filter(module -> !module.equals(ModuleCatalog.EXPERTISE))
                    .anyMatch(module -> Communications.recipients(record)
                        .contains(ModuleCatalog.executionContext(module).name()));
                if (!command && (record.status.equals(TichyAlerts.DRAFT) || !addressed)) return true;
            }
            if (record.kind.equals(CaseAssignments.KIND)) {
                String ownerModule = ModuleCatalog.moduleOwner(record.owner);
                if (!assigned.contains(ModuleCatalog.GENERAL_SECRETARIAT) && !assigned.contains(ownerModule)) return true;
            }
            if (record.kind.equals(TichyAlerts.CONTACT)) {
                String recipient = record.f("recipient");
                String recipientModule = ModuleCatalog.moduleOwner(recipient);
                if (!assigned.contains(ModuleCatalog.GENERAL_SECRETARIAT) && !assigned.contains(recipientModule)) return true;
            }
            if (record.kind.equals(TichyPlan.MEASURE) && !assigned.contains(ModuleCatalog.GENERAL_SECRETARIAT)
                && !assigned.contains(ModuleCatalog.moduleForMeasure(record))) {
                record.fields.keySet().removeIf(key -> key.startsWith("contact") || key.startsWith("lead") || key.startsWith("deputy"));
            }
            return false;
        });
    }

    private static boolean messageVisibleToModules(Record message, Set<String> assigned) {
        if (assigned.contains(ModuleCatalog.GENERAL_SECRETARIAT)) return true;
        if (!message.f("workPlan").isBlank())
            return ModuleCatalog.modulesForRecord(message).stream().anyMatch(assigned::contains);
        Set<Role> contexts = new HashSet<>();
        assigned.stream().filter(module -> !module.equals(ModuleCatalog.EXPERTISE))
            .map(ModuleCatalog::executionContext).forEach(contexts::add);
        try {
            if (contexts.contains(Role.valueOf(message.owner))) return true;
        } catch (RuntimeException ignored) { }
        return Communications.recipients(message).stream().anyMatch(recipient -> {
            try { return contexts.contains(Role.valueOf(recipient)); }
            catch (RuntimeException ignored) { return false; }
        });
    }

    public static boolean canExport(AccountService.Account account) {
        return account != null && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR,
            SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.AUDITEUR).contains(account.profile);
    }

    public static boolean canExport(AccountSession session) {
        return session != null && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR,
            SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.AUDITEUR).contains(session.profile());
    }

    public static boolean canReadVictims(AccountService.Account account) {
        if (account == null || Collections.disjoint(account.modules, Set.of(ModuleCatalog.RESCUE,
            ModuleCatalog.HEALTH, ModuleCatalog.SHELTER))) return false;
        if (account.profile == SecurityProfile.RESPONSABLE_CRISE) return true;
        return account.profile == SecurityProfile.OPERATEUR && !Objects.toString(account.personnelId, "").isBlank();
    }

    public static boolean canReadVictims(AccountSession session) {
        if (session == null || Collections.disjoint(session.modules(), Set.of(ModuleCatalog.RESCUE,
            ModuleCatalog.HEALTH, ModuleCatalog.SHELTER))) return false;
        String active = session.activeModule();
        if (!active.isBlank() && !Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH, ModuleCatalog.SHELTER).contains(active)) return false;
        if (session.profile() == SecurityProfile.RESPONSABLE_CRISE) return true;
        return session.profile() == SecurityProfile.OPERATEUR && !session.personnelId().isBlank();
    }

    private static boolean canReadOperationalJournal(AccountService.Account account) {
        return account != null && ModuleCatalog.hasModule(account, ModuleCatalog.EXPERTISE)
            && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR, SecurityProfile.AUDITEUR).contains(account.profile);
    }

    private static boolean canReadOperationalJournal(AccountSession session) {
        return session != null && ModuleCatalog.hasModule(session, ModuleCatalog.EXPERTISE)
            && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR, SecurityProfile.AUDITEUR).contains(session.profile());
    }

    private static boolean mayValidateSeverity(AccountService.Account account, Operation operation, Record existing,
                                               String module) {
        if (!module.equals(ModuleCatalog.EXPERTISE) || !operation.mode.equals("EDIT")
            || existing == null || !existing.kind.equals("EVENT") || operation.record.number < 0
            || operation.record.number > 5 || !ModuleCatalog.hasModule(account, ModuleCatalog.PUBLIC_INFORMATION)
            || !ModuleCatalog.hasModule(account, ModuleCatalog.EXPERTISE)) return false;
        Record next = operation.record;
        if (!sameExceptSeverity(existing, next) || next.f("severityReason").isBlank()) return false;
        for (String key : DIRECTOR_EVENT_FIELDS) {
            if (!existing.f(key).equals(next.f(key))) return false;
        }
        return !existing.f("severityReason").equals(next.f("severityReason"));
    }

    private static boolean mayManageIncident(AccountService.Account account, Operation operation, Record existing,
                                             String module) {
        if (!operation.record.kind.equals("EVENT") || existing == null) return true;
        Record next = operation.record;
        boolean levelChanged = existing.number != next.number;
        boolean reasonChanged = !existing.f("severityReason").equals(next.f("severityReason"));
        if (!levelChanged && !reasonChanged) {
            for (String key : DIRECTOR_EVENT_FIELDS) if (!existing.f(key).equals(next.f(key))) return false;
            return true;
        }
        return module.equals(ModuleCatalog.EXPERTISE)
            && !next.f("severityReason").isBlank() && (!levelChanged || reasonChanged);
    }

    private static boolean sameExceptSeverity(Record before, Record after) {
        if (!before.id.equals(after.id) || !before.kind.equals(after.kind) || !before.title.equals(after.title)
            || !before.owner.equals(after.owner) || !before.status.equals(after.status) || !before.detail.equals(after.detail)
            || !before.location.equals(after.location) || before.capacity != after.capacity) return false;
        Set<String> keys = new HashSet<>(before.fields.keySet());
        keys.removeAll(DIRECTOR_EVENT_FIELDS);
        Set<String> nextKeys = new HashSet<>(after.fields.keySet());
        nextKeys.removeAll(DIRECTOR_EVENT_FIELDS);
        if (!keys.equals(nextKeys)) return false;
        for (String key : keys) if (!before.f(key).equals(after.f(key))) return false;
        return true;
    }

    private static boolean mayCoordinate(Operation operation, Record existing, String module) {
        String kind = operation.record.kind;
        if (!Set.of("MISSION", "TEAM", "PERSON", "RESOURCE", "SERVICE_ENTRY", "MESSAGE", "PIN", "RECEIPT").contains(kind)) return false;
        if (kind.equals("MISSION") && operation.mode.equals("CREATE")
            && !module.equals(ModuleCatalog.GENERAL_SECRETARIAT)) return false;
        return existing == null || existing.owner.equals(operation.actor)
            || module.equals(ModuleCatalog.GENERAL_SECRETARIAT);
    }

    private static boolean mayOperate(AccountService.Account account, Operation operation, Record existing,
                                      State state, String module) {
        String kind = operation.record.kind;
        if (kind.equals("EVENT") && existing != null) {
            if (existing.number != operation.record.number) return false;
            for (String key : DIRECTOR_EVENT_FIELDS) if (!existing.f(key).equals(operation.record.f(key))) return false;
            return true;
        }
        if (Set.of("REPORT", "EVENT", "SERVICE_ENTRY", "MESSAGE", "PIN", "RECEIPT").contains(kind)) return true;
        if (!VICTIM_KINDS.contains(kind) || account.personnelId.isBlank()
            || !Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH).contains(module)) return false;
        Record linkedPerson = state.get(account.personnelId);
        String personModule = linkedPerson == null ? "" : ModuleCatalog.moduleOwner(linkedPerson.owner);
        if (linkedPerson == null || !linkedPerson.kind.equals("PERSON")
            || !Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH).contains(personModule)
            || !ModuleCatalog.hasModule(account, personModule)) return false;
        if (kind.equals("PATIENT")) operation.record.put("evaluatedBy", linkedPerson.id);
        return kind.equals("PATIENT") || kind.equals(CaseAssignments.KIND);
    }

    private static boolean canReadHumanitarian(AccountService.Account account, Record record) {
        return account.profile == SecurityProfile.PARTENAIRE_HUMANITAIRE
            && ModuleCatalog.hasModule(account, ModuleCatalog.SOLIDARITY)
            && Set.of(HumanitarianModule.TASK_KIND, HumanitarianModule.UPDATE_KIND).contains(record.kind)
            && AccountService.PARTNER_ORGANIZATION.equals(record.f("partnerOrg"));
    }

    private static boolean canReadHumanitarian(AccountSession session, Record record) {
        return session.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE
            && ModuleCatalog.hasModule(session, ModuleCatalog.SOLIDARITY)
            && Set.of(HumanitarianModule.TASK_KIND, HumanitarianModule.UPDATE_KIND).contains(record.kind)
            && AccountService.PARTNER_ORGANIZATION.equals(record.f("partnerOrg"));
    }

    private static boolean canWriteHumanitarian(AccountService.Account account, Operation operation,
                                                State state, Record existing, String module) {
        if (!module.equals(ModuleCatalog.SOLIDARITY) || !ModuleCatalog.hasModule(account, module)) return false;
        Record proposed = operation.record;
        if (proposed.kind.equals(HumanitarianModule.UPDATE_KIND)) {
            return operation.mode.equals("CREATE") && existing == null
                && HumanitarianModule.validPartnerUpdate(proposed, state, account.organization, account.id);
        }
        if (!proposed.kind.equals(HumanitarianModule.TASK_KIND) || !operation.mode.equals("EDIT") || existing == null
            || !AccountService.PARTNER_ORGANIZATION.equals(existing.f("partnerOrg"))) return false;
        return HumanitarianModule.validPartnerTransition(existing, proposed, account.organization);
    }
}
