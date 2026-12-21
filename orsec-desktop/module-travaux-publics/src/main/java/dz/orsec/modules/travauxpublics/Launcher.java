package dz.orsec.modules.travauxpublics;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Travaux publics interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("travaux-publics", args); }
}
