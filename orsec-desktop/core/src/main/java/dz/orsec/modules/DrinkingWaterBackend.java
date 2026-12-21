package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the water interface. */
public final class DrinkingWaterBackend extends AbstractModuleBackend {
    public DrinkingWaterBackend() { super(ModuleCatalog.WATER); }
}
