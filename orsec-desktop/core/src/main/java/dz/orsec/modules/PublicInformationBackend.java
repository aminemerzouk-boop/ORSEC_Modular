package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the public information interface. */
public final class PublicInformationBackend extends AbstractModuleBackend {
    public PublicInformationBackend() { super(ModuleCatalog.PUBLIC_INFORMATION); }
}
