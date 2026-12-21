package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;
import java.util.*;

/** Resolves exactly one module backend for each standalone module launcher. */
public final class ModuleBackendRegistry {
    private static final Map<String, ModuleBackend> BACKENDS;

    static {
        List<ModuleBackend> backends = List.of(
            new RescueEvacuationBackend(), new PublicSafetyBackend(), new HealthSanitationBackend(),
            new PublicInformationBackend(), new SolidaritySupplyBackend(), new EnergyBackend(),
            new TemporaryShelterBackend(), new PublicWorksBackend(), new DrinkingWaterBackend(),
            new EquipmentMaterialsBackend(), new TelecommunicationsBackend(), new TransportBackend(),
            new ExpertiseAssessmentBackend(), new GeneralSecretariatBackend());
        LinkedHashMap<String, ModuleBackend> byCode = new LinkedHashMap<>();
        backends.forEach(backend -> byCode.put(backend.moduleCode(), backend));
        if (!byCode.keySet().equals(ModuleCatalog.moduleCodes())) {
            throw new ExceptionInInitializerError("Chaque module ORSEC doit avoir exactement un backend dédié.");
        }
        BACKENDS = Collections.unmodifiableMap(byCode);
    }

    private ModuleBackendRegistry() { }

    public static List<ModuleBackend> all() { return List.copyOf(BACKENDS.values()); }
    public static ModuleBackend require(String moduleCode) {
        String canonical = ModuleCatalog.canonicalCode(moduleCode);
        ModuleBackend backend = BACKENDS.get(canonical);
        if (backend == null) throw new IllegalArgumentException("Backend de module inconnu.");
        return backend;
    }
}
