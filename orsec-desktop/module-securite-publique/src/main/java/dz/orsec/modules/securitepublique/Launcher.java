package dz.orsec.modules.securitepublique;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Sécurité publique interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("securite-publique", args); }
}
