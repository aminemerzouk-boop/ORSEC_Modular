package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;
import dz.orsec.core.ModuleCatalog.Module;

abstract class AbstractModuleBackend implements ModuleBackend {
    private final Module descriptor;

    AbstractModuleBackend(String moduleCode) {
        this.descriptor = ModuleCatalog.require(moduleCode);
    }

    @Override public final String moduleCode() { return descriptor.code(); }
    @Override public final Module descriptor() { return descriptor; }
}
