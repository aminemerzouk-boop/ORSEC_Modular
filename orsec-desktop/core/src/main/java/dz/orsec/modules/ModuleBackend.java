package dz.orsec.modules;

import dz.orsec.core.ClientService;
import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.State;
import dz.orsec.core.ModuleCatalog;
import dz.orsec.core.ModuleCatalog.Module;

/** Module-owned service boundary over the shared authenticated sync, audit, and storage platform. */
public interface ModuleBackend {
    String moduleCode();
    Module descriptor();

    default boolean supportsRecord(String kind) {
        if (ModuleCatalog.measureIndex(moduleCode()) > 0
            && ("TICHY_MEASURE".equals(kind) || "SERVICE_ENTRY".equals(kind))) return true;
        return ModuleCatalog.writableModulesForRecord(
            dz.orsec.core.Domain.Record.of("", kind, "", "", "", "", "", 0, 0)).contains(moduleCode());
    }

    default State snapshot(ClientService client) {
        if (client == null || !ModuleCatalog.canOpenModule(client.session(), moduleCode())) {
            throw new SecurityException("Compte non affecté au module « " + descriptor().label() + " ».");
        }
        return client.getState();
    }

    default void submit(ClientService client, Operation operation) {
        if (operation == null || operation.record == null || !supportsRecord(operation.record.kind)) {
            throw new SecurityException("Cette interface ne gère pas ce type de dossier.");
        }
        if (client == null || !ModuleCatalog.canOpenModule(client.session(), moduleCode())) {
            throw new SecurityException("Compte non affecté au module « " + descriptor().label() + " ».");
        }
        client.perform(operation);
    }
}
