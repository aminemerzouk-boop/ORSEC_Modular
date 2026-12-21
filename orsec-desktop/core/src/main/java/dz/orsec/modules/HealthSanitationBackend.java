package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the health interface. */
public final class HealthSanitationBackend extends AbstractModuleBackend {
    public HealthSanitationBackend() { super(ModuleCatalog.HEALTH); }
}
