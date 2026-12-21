package dz.orsec.modules.transport;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Transport interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("transport", args); }
}
