package dz.orsec.modules.equipementsmateriels;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Équipements et matériels interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("equipements-materiels", args); }
}
