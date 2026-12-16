package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.util.*;

/** Server-side profile × post × module policy, applied before domain validation. */
public final class PermissionPolicy {
    private static final Set<String> VICTIM_KINDS = Set.of("PATIENT", "ADMISSION", CaseAssignments.KIND);
    private static final Set<String> DIRECTOR_EVENT_FIELDS = Set.of(
        "severityReason", "severityValidatedBy", "severityValidatedAt", "severityPrevious", "severityCurrent");

    private PermissionPolicy() { }

    public static boolean canRead(AccountService.Account account, Record record) {
        if (account == null || record == null) return false;
        if (account.profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            return canReadHumanitarian(account, record);
        }
        if (VICTIM_KINDS.contains(record.kind) && !canReadVictims(account)) return false;
        if (record.kind.equals(HumanitarianWorkspace.TASK_KIND) || record.kind.equals(HumanitarianWorkspace.UPDATE_KIND)) {
            return (account.post == Role.PC01 || account.post == Role.PC06)
                && ModuleCatalog.hasModule(account, ModuleCatalog.HUMANITARIAN_MEASURE_05);
        }
        if (record.kind.equals("EVENT")) return ModuleCatalog.hasModule(account, "M02") || ModuleCatalog.hasModule(account, "M03");
        if (record.kind.equals("AUDIT_CORRECTION")) return account.profile == SecurityProfile.AUDITEUR
            && ModuleCatalog.hasModule(account, "M13");
        String module = ModuleCatalog.moduleForRecord(record);
        return module != null && ModuleCatalog.hasModule(account, module);
    }

    public static boolean canRead(AccountSession session, Record record) {
        if (session == null || record == null) return false;
        if (session.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            return canReadHumanitarian(session, record);
        }
        if (VICTIM_KINDS.contains(record.kind) && !canReadVictims(session)) return false;
        if (record.kind.equals(HumanitarianWorkspace.TASK_KIND) || record.kind.equals(HumanitarianWorkspace.UPDATE_KIND)) {
            return (session.post() == Role.PC01 || session.post() == Role.PC06)
                && ModuleCatalog.hasModule(session, ModuleCatalog.HUMANITARIAN_MEASURE_05);
        }
        if (record.kind.equals("EVENT")) return ModuleCatalog.hasModule(session, "M02") || ModuleCatalog.hasModule(session, "M03");
        if (record.kind.equals("AUDIT_CORRECTION")) return session.profile() == SecurityProfile.AUDITEUR
            && ModuleCatalog.hasModule(session, "M13");
        String module = ModuleCatalog.moduleForRecord(record);
        return module != null && ModuleCatalog.hasModule(session, module);
    }

    public static State filterSnapshot(AccountService.Account account, State state) {
        Objects.requireNonNull(state, "state");
        State filtered = state.copy();
        filtered.records.values().removeIf(record -> !canRead(account, record));
        if (!canReadOperationalJournal(account)) filtered.journal.clear();
        if (!ModuleCatalog.hasModule(account, "M03")) {
            for (Record event : filtered.byKind("EVENT")) {
                event.number = 0;
                for (String field : List.of("severityReason", "severityValidatedBy", "severityValidatedAt",
                    "severityPrevious", "severityCurrent")) event.fields.remove(field);
            }
        }
        return filtered;
    }

    public static State filterSnapshot(AccountSession session, State state) {
        Objects.requireNonNull(state, "state");
        State filtered = state.copy();
        filtered.records.values().removeIf(record -> !canRead(session, record));
        if (!canReadOperationalJournal(session)) filtered.journal.clear();
        if (!ModuleCatalog.hasModule(session, "M03")) {
            for (Record event : filtered.byKind("EVENT")) {
                event.number = 0;
                for (String field : List.of("severityReason", "severityValidatedBy", "severityValidatedAt",
                    "severityPrevious", "severityCurrent")) event.fields.remove(field);
            }
        }
        return filtered;
    }

    public static boolean canWrite(AccountSession session, Operation operation, State state) {
        if (session == null) return false;
        AccountService.Account account = new AccountService.Account();
        account.id = session.accountId(); account.username = session.username(); account.displayName = session.displayName();
        account.profile = session.profile(); account.post = session.post(); account.modules = new ArrayList<>(session.modules());
        account.organization = session.organization(); account.personnelId = session.personnelId(); account.active = true;
        return canWrite(account, operation, state);
    }

    public static boolean canWrite(AccountService.Account account, Operation operation, State state) {
        if (account == null || operation == null || operation.record == null) return false;
        Role post = account.post;
        Record proposed = operation.record;
        String kind = proposed.kind;
        Record existing = state.get(proposed.id);
        String module = ModuleCatalog.moduleForRecord(proposed);
        if (module == null || !ModuleCatalog.hasModule(account, module)) return false;
        if (operation.actor != null && !operation.actor.equals(post.name())) return false;

        if (account.profile == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            return canWriteHumanitarian(account, operation, state, existing);
        }
        if (kind.equals(HumanitarianWorkspace.TASK_KIND) || kind.equals(HumanitarianWorkspace.UPDATE_KIND)) {
            return kind.equals(HumanitarianWorkspace.TASK_KIND)
                && account.profile == SecurityProfile.RESPONSABLE_CRISE
                && Set.of(Role.PC01, Role.PC06).contains(post)
                && ServerEngine.allowed(post, kind);
        }
        if (kind.equals("AUDIT_CORRECTION")) {
            return account.profile == SecurityProfile.AUDITEUR && operation.mode.equals("CREATE")
                && ServerEngine.allowed(post, kind);
        }
        if (!ServerEngine.allowed(post, kind)) return false;

        return switch (account.profile) {
            case ADMINISTRATEUR, OBSERVATEUR -> false;
            case AUDITEUR -> false;
            case DIRECTEUR -> mayValidateSeverity(account, operation, existing);
            case RESPONSABLE_CRISE -> mayManageIncident(account, operation, existing);
            case COORDINATEUR -> mayCoordinate(operation, existing);
            case OPERATEUR -> mayOperate(account, operation, existing, state);
            case PARTENAIRE_HUMANITAIRE -> false;
        };
    }

    public static boolean canUploadMedia(AccountSession actor, Record incident, State state) {
        if (actor == null || incident == null || !Set.of("REPORT", "EVENT").contains(incident.kind)
            || !canRead(actor, incident)
            || !ModuleCatalog.hasModule(actor, "M02")
            || !ServerEngine.allowed(actor.post(), "REPORT")) return false;
        return Set.of(SecurityProfile.RESPONSABLE_CRISE, SecurityProfile.OPERATEUR).contains(actor.profile());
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
        if (account == null || !Set.of(Role.PC02, Role.PC04).contains(account.post)) return false;
        if (account.profile == SecurityProfile.RESPONSABLE_CRISE) return true;
        return account.profile == SecurityProfile.OPERATEUR && !account.personnelId.isBlank();
    }

    public static boolean canReadVictims(AccountSession session) {
        if (session == null || !Set.of(Role.PC02, Role.PC04).contains(session.post())) return false;
        if (session.profile() == SecurityProfile.RESPONSABLE_CRISE) return true;
        return session.profile() == SecurityProfile.OPERATEUR && !session.personnelId().isBlank();
    }

    private static boolean canReadOperationalJournal(AccountService.Account account) {
        return account != null && ModuleCatalog.hasModule(account, "M13")
            && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR, SecurityProfile.AUDITEUR).contains(account.profile);
    }

    private static boolean canReadOperationalJournal(AccountSession session) {
        return session != null && ModuleCatalog.hasModule(session, "M13")
            && Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR, SecurityProfile.AUDITEUR).contains(session.profile());
    }

    private static boolean mayValidateSeverity(AccountService.Account account, Operation operation, Record existing) {
        if (account.post != Role.PC01 || !operation.mode.equals("EDIT") || existing == null
            || !existing.kind.equals("EVENT") || operation.record.number < 0 || operation.record.number > 5
            || !ModuleCatalog.hasModule(account, "M02") || !ModuleCatalog.hasModule(account, "M03")) return false;
        Record next = operation.record;
        if (!sameExceptSeverity(existing, next) || next.f("severityReason").isBlank()) return false;
        for (String key : List.of("severityValidatedBy", "severityValidatedAt", "severityPrevious", "severityCurrent")) {
            if (!existing.f(key).equals(next.f(key))) return false;
        }
        return !existing.f("severityReason").equals(next.f("severityReason"));
    }

    private static boolean mayManageIncident(AccountService.Account account, Operation operation, Record existing) {
        if (!operation.record.kind.equals("EVENT") || existing == null) return true;
        Record next = operation.record;
        boolean levelChanged = existing.number != next.number;
        boolean reasonChanged = !existing.f("severityReason").equals(next.f("severityReason"));
        if (!levelChanged && !reasonChanged) {
            for (String key : List.of("severityValidatedBy", "severityValidatedAt", "severityPrevious", "severityCurrent")) {
                if (!existing.f(key).equals(next.f(key))) return false;
            }
            return true;
        }
        return account.post == Role.PC01 && ModuleCatalog.hasModule(account, "M03")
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

    private static boolean mayCoordinate(Operation operation, Record existing) {
        String kind = operation.record.kind;
        if (!Set.of("MISSION", "TEAM", "PERSON", "RESOURCE", "SERVICE_ENTRY", "MESSAGE", "PIN", "RECEIPT").contains(kind)) return false;
        if (kind.equals("MISSION") && operation.mode.equals("CREATE") && !operation.actor.equals(Role.PC01.name())) return false;
        return existing == null || existing.owner.equals(operation.actor) || operation.actor.equals(Role.PC01.name());
    }

    private static boolean mayOperate(AccountService.Account account, Operation operation, Record existing, State state) {
        String kind = operation.record.kind;
        if (kind.equals("EVENT") && existing != null) {
            if (existing.number != operation.record.number) return false;
            for (String key : List.of("severityReason", "severityValidatedBy", "severityValidatedAt", "severityPrevious", "severityCurrent")) {
                if (!existing.f(key).equals(operation.record.f(key))) return false;
            }
            return true;
        }
        if (Set.of("REPORT", "EVENT", "SERVICE_ENTRY", "MESSAGE", "PIN", "RECEIPT").contains(kind)) return true;
        if (!VICTIM_KINDS.contains(kind) || account.personnelId.isBlank()) return false;
        if (!Set.of(Role.PC02, Role.PC04).contains(account.post)) return false;
        Record linkedPerson = state.get(account.personnelId);
        if (linkedPerson == null || !linkedPerson.kind.equals("PERSON") || !linkedPerson.owner.equals(account.post.name())) return false;
        if (kind.equals("PATIENT")) operation.record.put("evaluatedBy", linkedPerson.id);
        return kind.equals("PATIENT") || kind.equals(CaseAssignments.KIND);
    }

    private static boolean canReadHumanitarian(AccountService.Account account, Record record) {
        if (account.post != Role.PC06 || !ModuleCatalog.hasModule(account, ModuleCatalog.HUMANITARIAN_MEASURE_05)) return false;
        if (record.kind.equals(HumanitarianWorkspace.TASK_KIND)) {
            return AccountService.PARTNER_ORGANIZATION.equals(record.f("partnerOrg"));
        }
        if (record.kind.equals(HumanitarianWorkspace.UPDATE_KIND)) {
            return AccountService.PARTNER_ORGANIZATION.equals(record.f("partnerOrg"));
        }
        return false;
    }

    private static boolean canReadHumanitarian(AccountSession session, Record record) {
        if (session.post() != Role.PC06 || !ModuleCatalog.hasModule(session, ModuleCatalog.HUMANITARIAN_MEASURE_05)) return false;
        if (record.kind.equals(HumanitarianWorkspace.TASK_KIND) || record.kind.equals(HumanitarianWorkspace.UPDATE_KIND)) {
            return AccountService.PARTNER_ORGANIZATION.equals(record.f("partnerOrg"));
        }
        return false;
    }

    private static boolean canWriteHumanitarian(AccountService.Account account, Operation operation,
                                                State state, Record existing) {
        if (account.post != Role.PC06 || !ModuleCatalog.hasModule(account, ModuleCatalog.HUMANITARIAN_MEASURE_05)) return false;
        Record proposed = operation.record;
        if (proposed.kind.equals(HumanitarianWorkspace.UPDATE_KIND)) {
            return operation.mode.equals("CREATE") && existing == null
                && HumanitarianWorkspace.validPartnerUpdate(proposed, state, account.organization, account.id);
        }
        if (!proposed.kind.equals(HumanitarianWorkspace.TASK_KIND) || !operation.mode.equals("EDIT") || existing == null
            || !AccountService.PARTNER_ORGANIZATION.equals(existing.f("partnerOrg"))) return false;
        if (!HumanitarianWorkspace.validPartnerTransition(existing, proposed, account.organization)) return false;
        return true;
    }
}
