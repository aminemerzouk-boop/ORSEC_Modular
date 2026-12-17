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

/** Assignment, routing, authorization and compatibility checks for humanitarian module M19. */
public final class HumanitarianModuleTest {
    private static int checks;

    private static void yes(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("PASS " + (++checks) + ": " + message);
    }

    private static AccountSession session(SecurityProfile profile, Role post, List<String> modules, String organization) {
        return new AccountSession("t".repeat(48), UUID.randomUUID().toString(), "demo.user", "Demo User",
            profile, post, modules, organization, "", System.currentTimeMillis() + 60_000);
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
        ModuleCatalog.Module humanitarian = ModuleCatalog.modules().stream()
            .filter(module -> module.code().equals(ModuleCatalog.HUMANITARIAN_MODULE)).findFirst()
            .orElseThrow(() -> new AssertionError("Humanitarian module M19 is missing"));
        yes(humanitarian.label().equals("Coordination humanitaire")
            && humanitarian.pages().contains("Espace humanitaire"), "M19 is a named, routable standalone module");
        yes(ModuleCatalog.allowedFor(Role.PC01).contains(ModuleCatalog.HUMANITARIAN_MODULE)
            && ModuleCatalog.allowedFor(Role.PC06).contains(ModuleCatalog.HUMANITARIAN_MODULE)
            && !ModuleCatalog.allowedFor(Role.PC02).contains(ModuleCatalog.HUMANITARIAN_MODULE),
            "M19 appears only in PC01/PC06 module assignment choices");
        yes(ModuleCatalog.routeModule("Espace humanitaire").equals(ModuleCatalog.HUMANITARIAN_MODULE),
            "Humanitarian route resolves to M19");
        yes(ModuleCatalog.defaultFor(SecurityProfile.PARTENAIRE_HUMANITAIRE, Role.PC06)
                .equals(Set.of(ModuleCatalog.HUMANITARIAN_MODULE))
            && ModuleCatalog.assignmentValid(SecurityProfile.PARTENAIRE_HUMANITAIRE, Role.PC06,
                List.of(ModuleCatalog.HUMANITARIAN_MODULE))
            && !ModuleCatalog.assignmentValid(SecurityProfile.PARTENAIRE_HUMANITAIRE, Role.PC06,
                List.of("TICHY_MEASURE_05"))
            && !ModuleCatalog.assignmentValid(SecurityProfile.PARTENAIRE_HUMANITAIRE, Role.PC01,
                List.of(ModuleCatalog.HUMANITARIAN_MODULE))
            && ModuleCatalog.allowedFor(SecurityProfile.RESPONSABLE_CRISE, Role.PC01)
                .contains(ModuleCatalog.HUMANITARIAN_MODULE)
            && !ModuleCatalog.allowedFor(SecurityProfile.OPERATEUR, Role.PC06)
                .contains(ModuleCatalog.HUMANITARIAN_MODULE),
            "Account administration assigns M19 to crisis command and humanitarian partners, not Measure 05");

        AccountSession partner = session(SecurityProfile.PARTENAIRE_HUMANITAIRE, Role.PC06,
            List.of(ModuleCatalog.HUMANITARIAN_MODULE), AccountService.PARTNER_ORGANIZATION);
        AccountSession misplacedPartner = session(SecurityProfile.PARTENAIRE_HUMANITAIRE, Role.PC01,
            List.of(ModuleCatalog.HUMANITARIAN_MODULE), AccountService.PARTNER_ORGANIZATION);
        AccountSession command = session(SecurityProfile.RESPONSABLE_CRISE, Role.PC01,
            List.of(ModuleCatalog.HUMANITARIAN_MODULE), "");
        AccountSession legacyMeasureOnly = session(SecurityProfile.RESPONSABLE_CRISE, Role.PC01,
            List.of("TICHY_MEASURE_05"), "");
        AccountSession unrelatedProfile = session(SecurityProfile.OPERATEUR, Role.PC06,
            List.of(ModuleCatalog.HUMANITARIAN_MODULE), "");
        AccountService.Account commandAccount = new AccountService.Account();
        commandAccount.profile = SecurityProfile.RESPONSABLE_CRISE;
        commandAccount.post = Role.PC01;
        commandAccount.modules = List.of(ModuleCatalog.HUMANITARIAN_MODULE);
        AccountService.Account partnerAccount = new AccountService.Account();
        partnerAccount.profile = SecurityProfile.PARTENAIRE_HUMANITAIRE;
        partnerAccount.post = Role.PC06;
        partnerAccount.modules = List.of(ModuleCatalog.HUMANITARIAN_MODULE);
        yes(ModuleCatalog.canOpenPage(partner, "Espace humanitaire")
            && ModuleCatalog.canOpenPage(command, "Espace humanitaire")
            && ModuleCatalog.canOpenPage(commandAccount, "Espace humanitaire")
            && ModuleCatalog.canOpenPage(partnerAccount, "Espace humanitaire")
            && !ModuleCatalog.canOpenPage(misplacedPartner, "Espace humanitaire")
            && !ModuleCatalog.canOpenPage(legacyMeasureOnly, "Espace humanitaire")
            && !ModuleCatalog.canOpenPage(unrelatedProfile, "Espace humanitaire"),
            "Humanitarian routing requires M19 and the permitted profile/post");

        State state = new State();
        Record assigned = task("HUM-TASK-TEST").put("measureCode", "05");
        state.records.put(assigned.id, assigned);
        yes(ModuleCatalog.moduleForRecord(assigned).equals(ModuleCatalog.HUMANITARIAN_MODULE)
            && PermissionPolicy.canRead(command, assigned) && PermissionPolicy.canRead(partner, assigned)
            && !PermissionPolicy.canRead(legacyMeasureOnly, assigned),
            "Task visibility is governed by M19 rather than Measure 05");
        Operation create = Operation.create(Role.PC01, task("HUM-TASK-NEW"));
        yes(PermissionPolicy.canWrite(command, create, state), "PC01 can assign tasks with M19 without a measureCode field");
        AccountSession wrongPostCommand = session(SecurityProfile.RESPONSABLE_CRISE, Role.PC02,
            List.of(ModuleCatalog.HUMANITARIAN_MODULE), "");
        yes(!PermissionPolicy.canWrite(wrongPostCommand,
            Operation.create(Role.PC02, task("HUM-TASK-WRONG-POST")), state),
            "M19 task writes are denied to command accounts outside PC01/PC06");
        HumanitarianModule.validate(state, Role.PC01, create.record, null, command);

        Record update = Record.of("HUM-UPD-TEST", HumanitarianModule.UPDATE_KIND,
            "Disponibilité · journée", Role.PC06.name(), "ENREGISTRÉ", "Compte rendu fictif", "Tichy", 0, 0)
            .put("taskId", assigned.id).put("partnerOrg", AccountService.PARTNER_ORGANIZATION)
            .put("reportType", "DISPONIBILITÉ").put("teamsAvailable", 2).put("volunteersAvailable", 8)
            .put("stockName", "").put("stockQuantity", 0).put("stockUnit", "unité")
            .put("distributedQuantity", 0).put("reportedByAccount", partner.accountId());
        yes(HumanitarianModule.validPartnerUpdate(update, state, partner.organization(), partner.accountId())
            && PermissionPolicy.canWrite(partner, Operation.create(Role.PC06, update), state),
            "Partner reports validate and save without a Measure 05 field");
        Record accepted = assigned.copy();
        accepted.status = "ACCEPTÉE";
        yes(PermissionPolicy.canWrite(partner, Operation.edit(Role.PC06, accepted, assigned.version), state)
            && accepted.f("measureCode").equals("05"),
            "M19 partner can transition a historical Measure 05 task without rewriting its legacy field");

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
            yes(partnerModules.size() == 1 && partnerModules.get(0).getAsString().equals(ModuleCatalog.HUMANITARIAN_MODULE),
                "Existing partner Measure 05 assignment migrates to M19 and is persisted");
            yes(commandModules.toString().contains("TICHY_MEASURE_05")
                && commandModules.toString().contains(ModuleCatalog.HUMANITARIAN_MODULE),
                "Existing PC01 measure assignment is preserved while M19 restores humanitarian access");
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
        System.out.println("ALL " + checks + " HUMANITARIAN MODULE CHECKS PASSED");
    }
}
