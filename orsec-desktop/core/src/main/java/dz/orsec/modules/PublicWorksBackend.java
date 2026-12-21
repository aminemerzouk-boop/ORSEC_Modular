package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the public works interface. */
public final class PublicWorksBackend extends AbstractModuleBackend {
    public PublicWorksBackend() { super(ModuleCatalog.PUBLIC_WORKS); }
}
