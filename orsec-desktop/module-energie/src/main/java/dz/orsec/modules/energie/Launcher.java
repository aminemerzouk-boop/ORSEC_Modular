package dz.orsec.modules.energie;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Énergie interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("energie", args); }
}
