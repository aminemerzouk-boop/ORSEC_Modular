package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the energy interface. */
public final class EnergyBackend extends AbstractModuleBackend {
    public EnergyBackend() { super(ModuleCatalog.ENERGY); }
}
