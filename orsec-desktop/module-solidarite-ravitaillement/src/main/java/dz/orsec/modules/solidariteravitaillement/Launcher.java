package dz.orsec.modules.solidariteravitaillement;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Solidarité et ravitaillement interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("solidarite-ravitaillement", args); }
}
