package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the shelter interface. */
public final class TemporaryShelterBackend extends AbstractModuleBackend {
    public TemporaryShelterBackend() { super(ModuleCatalog.SHELTER); }
}
