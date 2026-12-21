package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the rescue interface. */
public final class RescueEvacuationBackend extends AbstractModuleBackend {
    public RescueEvacuationBackend() { super(ModuleCatalog.RESCUE); }
}
