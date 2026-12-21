package dz.orsec.modules.secoursetevacuation;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Secours et évacuation interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("secours-evacuation", args); }
}
