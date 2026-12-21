package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Canonical module ownership and legacy plan/register compatibility checks. */
public final class ModuleIdentityTest {
    private static int checks;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("PASS " + (++checks) + ": " + message);
    }

    private static AccountSession session(SecurityProfile profile, String module) {
        return new AccountSession("t".repeat(48), UUID.randomUUID().toString(), "module.user", "Module User",
            profile, List.of(module), "", "", System.currentTimeMillis() + 60_000).withModuleContext(module);
    }

    public static void main(String[] args) {
        List<String> measureModules = List.of(ModuleCatalog.RESCUE, ModuleCatalog.PUBLIC_SAFETY,
            ModuleCatalog.HEALTH, ModuleCatalog.PUBLIC_INFORMATION, ModuleCatalog.SOLIDARITY,
            ModuleCatalog.ENERGY, ModuleCatalog.SHELTER, ModuleCatalog.PUBLIC_WORKS,
            ModuleCatalog.WATER, ModuleCatalog.EQUIPMENT, ModuleCatalog.TELECOMMUNICATIONS,
            ModuleCatalog.TRANSPORT, ModuleCatalog.EXPERTISE);

        for (ModuleCatalog.Module module : ModuleCatalog.modules()) {
            AccountSession assistantUser = session(SecurityProfile.ADMINISTRATEUR, module.code());
            check(module.pages().contains("Assistant IA")
                    && ModuleCatalog.canOpenPage(assistantUser, "Assistant IA"),
                module.code() + " accounts can open the shared Assistant IA page");
        }
        check(ModuleCatalog.routeModule("Assistant IA").equals(ModuleCatalog.EXPERTISE),
            "The shared Assistant IA page retains its canonical Expertise et bilan route");

        for (int index = 1; index <= measureModules.size(); index++) {
            String expected = measureModules.get(index - 1);
            Record seeded = TichyPlan.baseMeasure("IDENTITY-PLAN", index);
            Record legacy = seeded.copy();
            legacy.fields.remove("module");
            check(ModuleCatalog.measureModule(index).equals(expected)
                    && ModuleCatalog.measureIndex(expected) == index
                    && ModuleCatalog.moduleForLegacyMeasure(Integer.toString(index)).equals(expected)
                    && ModuleCatalog.moduleForLegacyMeasure(ModuleCatalog.measureCode(index)).equals(expected)
                    && ModuleCatalog.moduleForMeasure(seeded).equals(expected)
                    && ModuleCatalog.moduleForMeasure(legacy).equals(expected),
                "Measure " + index + " resolves to its canonical module in new and legacy records");
        }

        check(measureModules.stream().allMatch(code -> {
                var backend = dz.orsec.modules.ModuleBackendRegistry.require(code);
                return backend.supportsRecord("TICHY_MEASURE") && backend.supportsRecord("SERVICE_ENTRY");
            }), "All 13 service backends expose their module-owned plan measures and registers");

        Record legacyPostInventory = Record.of("OLD-TEAM", "TEAM", "Équipe historique", Role.PC06.name(),
            "DISPONIBLE", "", "Tichy", 4, 0);
        Record explicitModuleInventory = legacyPostInventory.copy().put("module", ModuleCatalog.WATER);
        State inventoryState = new State();
        Record waterAsset = Record.of("WATER-ASSET", "RESOURCE", "Citerne réservée à l’eau", Role.PC06.name(),
            "DISPONIBLE", "", "Tichy", 0, 2).put("module", ModuleCatalog.WATER).put("exerciseId", "identity-test");
        inventoryState.records.put(waterAsset.id, waterAsset);
        String waterInventory = PlanWorkshop.inventory(inventoryState, ModuleCatalog.WATER, "identity-test");
        String shelterInventory = PlanWorkshop.inventory(inventoryState, ModuleCatalog.SHELTER, "identity-test");
        Record legacyDecision = new Record().put("decision9", "Continuer après contrôle");
        Record canonicalDecision = new Record().put(PlanWorkshop.moduleField("decision", ModuleCatalog.WATER), "Poursuivre après vérification");
        Record createdForLegacyIdentity = PlanWorkshop.message(TichyPlan.reference(), Role.PC06,
            PlanWorkshop.SHEET, "9", "PC01", "Fiche héritée à convertir");
        check(ModuleCatalog.recordBelongsToModule(legacyPostInventory, ModuleCatalog.WATER)
                && ModuleCatalog.recordBelongsToModule(legacyPostInventory, ModuleCatalog.SHELTER)
                && !ModuleCatalog.recordBelongsToModule(legacyPostInventory, ModuleCatalog.EXPERTISE)
                && ModuleCatalog.recordBelongsToModule(explicitModuleInventory, ModuleCatalog.WATER)
                && !ModuleCatalog.recordBelongsToModule(explicitModuleInventory, ModuleCatalog.SHELTER)
                && waterInventory.contains("Citerne réservée à l’eau")
                && !shelterInventory.contains("Citerne réservée à l’eau")
                && PlanWorkshop.moduleFieldValue(legacyDecision, "decision", ModuleCatalog.WATER).equals("Continuer après contrôle")
                && PlanWorkshop.moduleFieldValue(canonicalDecision, "decision", ModuleCatalog.WATER).equals("Poursuivre après vérification")
                && PlanWorkshop.moduleField("decision", ModuleCatalog.WATER).equals("decision."+ModuleCatalog.WATER)
                && createdForLegacyIdentity.f("module").equals(ModuleCatalog.WATER)
                && createdForLegacyIdentity.f("recipients").equals(ModuleCatalog.GENERAL_SECRETARIAT)
                && RevisionFlow.recipientMatches("PC06", ModuleCatalog.PUBLIC_INFORMATION),
            "New revision records store canonical module identities while legacy roles and numeric fields remain readable");
        check(ModuleCatalog.reachesAllMeasureModules("PC01,PC02,PC03,PC04,PC05,PC06,PC07")
                && ModuleCatalog.planRecipientModules(PlanWorkshop.LEGACY_ALL).containsAll(measureModules),
            "Historical full-workshop role recipients and legacy all-contributor alias resolve to every measure module");

        Record water = TichyPlan.baseMeasure("IDENTITY-PLAN", 9).put("lead0", "Chef de module Eau");
        Record oldWater = water.copy();
        oldWater.fields.remove("module");
        State plans = new State();
        plans.records.put(water.id, water);
        AccountSession waterOwner = session(SecurityProfile.COORDINATEUR, ModuleCatalog.WATER);
        AccountSession worksOwner = session(SecurityProfile.COORDINATEUR, ModuleCatalog.PUBLIC_WORKS);
        check(ModuleCatalog.modulesForRecord(oldWater).contains(ModuleCatalog.WATER)
                && ModuleCatalog.writableModulesForRecord(oldWater).contains(ModuleCatalog.WATER)
                && PermissionPolicy.canRead(waterOwner, water)
                && PermissionPolicy.canWrite(waterOwner,
                    Operation.edit(ModuleCatalog.WATER, water, water.version), plans)
                && !PermissionPolicy.canRead(worksOwner, water)
                && !PermissionPolicy.canWrite(worksOwner,
                    Operation.edit(ModuleCatalog.PUBLIC_WORKS, water, water.version), plans)
                && PermissionPolicy.filterSnapshot(waterOwner, plans).get(water.id).f("lead0").equals("Chef de module Eau")
                && ModuleCatalog.canOpenPage(waterOwner, "Mon service")
                && ModuleCatalog.canOpenPage(waterOwner, "Rédaction du plan"),
            "Plan-measure access, edits, contacts, and routes follow assigned module identity");

        Record plan = PlanWorkshop.draft("Essai de module", TichyPlan.HAZARDS.get(1));
        plan.id = "PLAN-MODULE-IDENTITY";
        plans.records.put(plan.id, plan);
        Record sheet = PlanWorkshop.message(plan, Role.PC06, PlanWorkshop.SHEET, ModuleCatalog.WATER,
            ModuleCatalog.GENERAL_SECRETARIAT, "Contribution du module Eau potable").put("inventory", "Registre Eau")
            .put("means", "1 citerne");
        for (int phase = 0; phase < 3; phase++) sheet.put("lead" + phase, "Titulaire")
            .put("deputy" + phase, "Suppléant").put("contact" + phase, "Canal vérifié")
            .put("procedure" + phase, "Consigne vérifiée");
        PlanWorkshop.validate(plans, Role.PC06, sheet, ModuleCatalog.WATER);
        Set<String> sheetAudience = ModuleCatalog.modulesForRecord(sheet);
        AccountSession informationOwner = session(SecurityProfile.COORDINATEUR, ModuleCatalog.PUBLIC_INFORMATION);
        check(sheetAudience.equals(Set.of(ModuleCatalog.GENERAL_SECRETARIAT, ModuleCatalog.WATER))
                && PermissionPolicy.canRead(waterOwner, sheet)
                && !PermissionPolicy.canRead(informationOwner, sheet),
            "A module sheet is visible only to its assigned module and the General Secretariat");

        Record support = PlanWorkshop.message(plan, Role.PC06, RevisionFlow.SUPPORT, ModuleCatalog.WATER,
            String.join(",", ModuleCatalog.GENERAL_SECRETARIAT, ModuleCatalog.TRANSPORT, ModuleCatalog.WATER),
            "Appui demandé").put("provider", ModuleCatalog.TRANSPORT).put("quantity", "1")
            .put("place", "Tichy").put("due", "2026-12-20");
        PlanWorkshop.validate(plans, Role.PC06, support, ModuleCatalog.WATER);
        check(ModuleCatalog.modulesForRecord(support).containsAll(Set.of(ModuleCatalog.GENERAL_SECRETARIAT,
                ModuleCatalog.WATER, ModuleCatalog.TRANSPORT))
                && !ModuleCatalog.modulesForRecord(support).contains(ModuleCatalog.PUBLIC_INFORMATION),
            "Interservice requests are visible to their requester, provider, and the General Secretariat");

        Record meeting = PlanWorkshop.message(plan, Role.PC01, PlanWorkshop.MEETING, "", PlanWorkshop.ALL,
            "Réunion des responsables").put("date", "2026-12-20T09:00");
        PlanWorkshop.validate(plans, Role.PC01, meeting, ModuleCatalog.GENERAL_SECRETARIAT);
        check(ModuleCatalog.modulesForRecord(meeting).containsAll(measureModules)
                && ModuleCatalog.modulesForRecord(meeting).contains(ModuleCatalog.GENERAL_SECRETARIAT),
            "Plan-wide meetings reach all 13 contributor modules through canonical module recipients");
        Record legacyAllMeeting=PlanWorkshop.message(plan,Role.PC01,PlanWorkshop.MEETING,"",PlanWorkshop.LEGACY_ALL,
            "Réunion historique des contributeurs").put("date","2026-12-20T09:00");
        check(ModuleCatalog.modulesForRecord(legacyAllMeeting).containsAll(measureModules),
            "The historical PC02–PC06 all-contributor alias still exposes the full workshop audience");
        Record historicMeeting=meeting.copy().put("recipients","PC01,PC02,PC03,PC04,PC05,PC06,PC07");
        PlanWorkshop.validate(plans,Role.PC01,historicMeeting,ModuleCatalog.GENERAL_SECRETARIAT);
        check(ModuleCatalog.modulesForRecord(historicMeeting).containsAll(measureModules)
                && ModuleCatalog.hasFullLegacyPlanAudience(historicMeeting.f("recipients")),
            "Historical PC-role plan messages retain all legacy measure modules and broadcast validation");

        boolean wrongModuleRejected = false;
        try { PlanWorkshop.validate(plans, Role.PC06, sheet, ModuleCatalog.PUBLIC_WORKS); }
        catch (IllegalArgumentException expected) { wrongModuleRejected = true; }
        check(wrongModuleRejected,
            "Revision workflow accepts the owning module and rejects a different module even when roles overlap");

        Record legacyRegister = Record.of("REG-OLD-WATER", ServiceRegister.KIND, "Point d’eau", Role.PC05.name(),
            "Déclaré", "", "Tichy", 0, 0).put("module", "9").put("first", "Site").put("second", "Volume");
        Record canonicalRegister = Record.of("REG-WATER", ServiceRegister.KIND, "Point d’eau", Role.PC06.name(),
            "Déclaré", "", "Tichy", 0, 0).put("module", ModuleCatalog.WATER)
            .put("first", "Site").put("second", "Volume");
        State empty = new State();
        check(ModuleCatalog.moduleForServiceRegister(legacyRegister).equals(ModuleCatalog.WATER)
                && ModuleCatalog.writableModulesForRecord(legacyRegister).contains(ModuleCatalog.WATER),
            "Legacy numeric service-register entries migrate to module ownership");
        ServiceRegister.validate(legacyRegister, Role.PC05, null);
        ServiceRegister.validate(canonicalRegister, Role.PC06, null, ModuleCatalog.WATER);
        check(legacyRegister.f("module").equals(ModuleCatalog.WATER)
                && PermissionPolicy.canWrite(waterOwner,
                    Operation.create(ModuleCatalog.WATER, canonicalRegister), empty)
                && !PermissionPolicy.canWrite(worksOwner,
                    Operation.create(ModuleCatalog.WATER, canonicalRegister), empty),
            "Service-register writes are module-scoped and persist canonical slugs");
        check(Portal.service(ModuleCatalog.WATER).shortName().equals("Eau potable"),
            "Module slugs resolve to their service register presentation");

        System.out.println("ALL " + checks + " MODULE IDENTITY CHECKS PASSED");
    }
}
