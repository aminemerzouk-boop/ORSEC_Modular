package dz.orsec.modules.liaisontelecommunications;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Liaison et télécommunications interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("liaison-telecommunications", args); }
}
