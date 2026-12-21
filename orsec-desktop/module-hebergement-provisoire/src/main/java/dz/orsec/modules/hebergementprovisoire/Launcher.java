package dz.orsec.modules.hebergementprovisoire;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Hébergement provisoire interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("hebergement-provisoire", args); }
}
