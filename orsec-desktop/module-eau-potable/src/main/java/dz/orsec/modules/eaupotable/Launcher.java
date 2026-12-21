package dz.orsec.modules.eaupotable;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Eau potable interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("eau-potable", args); }
}
