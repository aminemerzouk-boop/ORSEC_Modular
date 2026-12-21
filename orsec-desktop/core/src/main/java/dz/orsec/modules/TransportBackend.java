package dz.orsec.modules;

import dz.orsec.core.ModuleCatalog;

/** Dedicated service adapter for the transport interface. */
public final class TransportBackend extends AbstractModuleBackend {
    public TransportBackend() { super(ModuleCatalog.TRANSPORT); }
}
