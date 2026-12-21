package dz.orsec.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Module assignment, authorization, and migration checks for shared humanitarian workflows. */
public final class HumanitarianModuleTest {
    private static int checks;

    private static void yes(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("PASS " + (++checks) + ": " + message);
    }

    private static AccountSession session(SecurityProfile profile, List<String> modules, String organization) {
        return new AccountSession("t".repeat(48), UUID.randomUUID().toString(), "demo.user", "Demo User",
            profile, modules, organization, "", System.currentTimeMillis() + 60_000);
    }

    private static Record task(String id) {
        return Record.of(id, HumanitarianModule.TASK_KIND, "Distribuer des kits", Role.PC06.name(),
            "AFFECTÉE", "Point de distribution fictif", "Tichy", 0, 0)
            .put("partnerOrg", AccountService.PARTNER_ORGANIZATION)
            .put("taskCategory", "Distribution").put("area", "Secteur A");
    }

    private static String accountJson(String id, String username, String profile, String post,
                                      String module, String organization) {
        return "{\"id\":\"" + id + "\",\"username\":\"" + username + "\",\"displayName\":\"Demo\","
            + "\"profile\":\"" + profile + "\",\"post\":\"" + post + "\",\"modules\":[\"" + module + "\"],"
            + "\"organization\":\"" + organization + "\",\"personnelId\":\"\",\"active\":true,"
            + "\"passwordSalt\":\"c2FsdA==\",\"passwordVerifier\":\"dmVyaWZpZXI=\",\"sessionVersion\":1}";
    }

    public static void main(String[] args) throws Exception {
        ModuleCatalog.Module solidarity = ModuleCatalog.modules().stream()
            .filter(module -> module.code().equals(ModuleCatalog.SOLIDARITY)).findFirst()
            .orElseThrow(() -> new AssertionError("Solidarity module is missing"));
        yes(ModuleCatalog.modules().size() == 14 && solidarity.label().equals("Solidarité et ravitaillement")
            && solidarity.pages().contains("Espace humanitaire"),
            "Humanitarian coordination is routed through one of the 14 authoritative standalone modules");
        yes(ModuleCatalog.allowedFor(SecurityProfile.RESPONSABLE_CRISE).contains(ModuleCatalog.SOLIDARITY)
            && ModuleCatalog.allowedFor(SecurityProfile.PARTENAIRE_HUMANITAIRE).equals(Set.of(ModuleCatalog.SOLIDARITY))
            && !ModuleCatalog.assignmentValid(SecurityProfile.PARTENAIRE_HUMANITAIRE, List.of(ModuleCatalog.EXPERTISE)),
            "Partner assignments are restricted to the Solidarity module");
        yes(ModuleCatalog.routeModule("Espace humanitaire").equals(ModuleCatalog.SOLIDARITY),
            "The humanitarian route resolves to the Solidarity module");
        yes(ModuleCatalog.defaultFor(SecurityProfile.PARTENAIRE_HUMANITAIRE).equals(Set.of(ModuleCatalog.SOLIDARITY))
            && ModuleCatalog.assignmentValid(SecurityProfile.PARTENAIRE_HUMANITAIRE, List.of(ModuleCatalog.SOLIDARITY))
            && !ModuleCatalog.assignmentValid(SecurityProfile.PARTENAIRE_HUMANITAIRE, List.of("TICHY_MEASURE_05")),
            "Account assignment stores module codes only and excludes legacy measure identifiers");

        AccountSession partner = session(SecurityProfile.PARTENAIRE_HUMANITAIRE,
            List.of(ModuleCatalog.HUMANITARIAN_MODULE), AccountService.PARTNER_ORGANIZATION);
        AccountSession misplacedPartner = session(SecurityProfile.PARTENAIRE_HUMANITAIRE,
            List.of(ModuleCatalog.EXPERTISE), AccountService.PARTNER_ORGANIZATION);
        AccountSession command = session(SecurityProfile.RESPONSABLE_CRISE,
            List.of(ModuleCatalog.HUMANITARIAN_MODULE), "");
        AccountSession legacyMeasureOnly = session(SecurityProfile.RESPONSABLE_CRISE,
            List.of("TICHY_MEASURE_05"), "");
        AccountSession unrelatedProfile = session(SecurityProfile.OPERATEUR,
            List.of(ModuleCatalog.HUMANITARIAN_MODULE), "");
        AccountService.Account commandAccount = new AccountService.Account();
        commandAccount.profile = SecurityProfile.RESPONSABLE_CRISE;
        commandAccount.modules = List.of(ModuleCatalog.HUMANITARIAN_MODULE);
        AccountService.Account partnerAccount = new AccountService.Account();
        partnerAccount.profile = SecurityProfile.PARTENAIRE_HUMANITAIRE;
        partnerAccount.modules = List.of(ModuleCatalog.HUMANITARIAN_MODULE);
        yes(ModuleCatalog.canOpenPage(partner, "Espace humanitaire")
            && ModuleCatalog.canOpenPage(command, "Espace humanitaire")
            && ModuleCatalog.canOpenPage(commandAccount, "Espace humanitaire")
            && ModuleCatalog.canOpenPage(partnerAccount, "Espace humanitaire")
            && !ModuleCatalog.canOpenPage(misplacedPartner, "Espace humanitaire")
            && !ModuleCatalog.canOpenPage(legacyMeasureOnly, "Espace humanitaire")
            && !ModuleCatalog.canOpenPage(unrelatedProfile, "Espace humanitaire"),
            "Humanitarian routing requires the assigned module and permitted account profile");

        State state = new State();
        Record assigned = task("HUM-TASK-TEST").put("measureCode", "05");
        state.records.put(assigned.id, assigned);
        yes(ModuleCatalog.moduleForRecord(assigned).equals(ModuleCatalog.HUMANITARIAN_MODULE)
            && PermissionPolicy.canRead(command, assigned) && PermissionPolicy.canRead(partner, assigned)
            && !PermissionPolicy.canRead(legacyMeasureOnly, assigned),
            "Task visibility is governed by the Solidarity module rather than a legacy Tichy measure");
        Operation create = Operation.create(ModuleCatalog.SOLIDARITY, task("HUM-TASK-NEW"));
        yes(PermissionPolicy.canWrite(command, create, state), "The assigned Solidarity module can create humanitarian tasks");
        yes(!PermissionPolicy.canWrite(command,
            Operation.create(ModuleCatalog.RESCUE, task("HUM-TASK-WRONG-MODULE")), state),
            "A task cannot be submitted under a different module identity");
        HumanitarianModule.validate(state, Role.PC06, create.record, null, command);

        Record update = Record.of("HUM-UPD-TEST", HumanitarianModule.UPDATE_KIND,
            "Disponibilité · journée", Role.PC06.name(), "ENREGISTRÉ", "Compte rendu fictif", "Tichy", 0, 0)
            .put("taskId", assigned.id).put("partnerOrg", AccountService.PARTNER_ORGANIZATION)
            .put("reportType", "DISPONIBILITÉ").put("teamsAvailable", 2).put("volunteersAvailable", 8)
            .put("stockName", "").put("stockQuantity", 0).put("stockUnit", "unité")
            .put("distributedQuantity", 0).put("reportedByAccount", partner.accountId());
        yes(HumanitarianModule.validPartnerUpdate(update, state, partner.organization(), partner.accountId())
            && PermissionPolicy.canWrite(partner, Operation.create(ModuleCatalog.SOLIDARITY, update), state),
            "Partner reports validate and save without a Measure 05 field");
        Record accepted = assigned.copy();
        accepted.status = "ACCEPTÉE";
        yes(PermissionPolicy.canWrite(partner, Operation.edit(ModuleCatalog.SOLIDARITY, accepted, assigned.version), state)
            && accepted.f("measureCode").equals("05"),
            "Solidarity partner can transition a historical task without rewriting its legacy field");

        Path directory = Files.createTempDirectory("orsec-humanitarian-module-");
        try {
            Path accountFile = directory.resolve("accounts.json");
            String partnerId = "123e4567-e89b-12d3-a456-426614174000";
            String commandId = "223e4567-e89b-12d3-a456-426614174000";
            String json = "[" + accountJson(partnerId, "partner.demo", "PARTENAIRE_HUMANITAIRE", "PC06",
                "TICHY_MEASURE_05", AccountService.PARTNER_ORGANIZATION) + ","
                + accountJson(commandId, "command.demo", "RESPONSABLE_CRISE", "PC01", "TICHY_MEASURE_05", "") + "]";
            Files.writeString(accountFile, json);
            new AccountService(directory);
            JsonArray accounts = JsonParser.parseString(Files.readString(accountFile)).getAsJsonArray();
            JsonArray partnerModules = accounts.get(0).getAsJsonObject().getAsJsonArray("modules");
            JsonArray commandModules = accounts.get(1).getAsJsonObject().getAsJsonArray("modules");
            yes(partnerModules.size() == 1 && partnerModules.get(0).getAsString().equals(ModuleCatalog.HUMANITARIAN_MODULE)
                && accounts.get(0).getAsJsonObject().get("sessionVersion").getAsInt() == 2,
                "Existing partner Measure 05 assignment migrates to Solidarity, revokes old sessions, and is persisted");
            yes(commandModules.contains(ModuleCatalog.GENERAL_SECRETARIAT)
                && commandModules.contains(ModuleCatalog.EXPERTISE)
                && commandModules.contains(ModuleCatalog.SOLIDARITY)
                && !commandModules.toString().contains("TICHY_MEASURE_05")
                && !accounts.get(1).getAsJsonObject().has("post")
                && accounts.get(1).getAsJsonObject().get("sessionVersion").getAsInt() == 2,
                "Legacy command assignments migrate to canonical modules, preserve humanitarian access, revoke old sessions, and discard the post field");
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
        System.out.println("ALL " + checks + " MODULE MIGRATION CHECKS PASSED");
    }
}
