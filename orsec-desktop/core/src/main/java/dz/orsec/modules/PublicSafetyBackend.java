package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the public safety interface. */
public final class PublicSafetyBackend extends AbstractModuleBackend {
    public PublicSafetyBackend() { super(ModuleCatalog.PUBLIC_SAFETY); }
}
