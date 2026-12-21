package dz.orsec.modules.expertisebilan;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Expertise et bilan interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("expertise-bilan", args); }
}
