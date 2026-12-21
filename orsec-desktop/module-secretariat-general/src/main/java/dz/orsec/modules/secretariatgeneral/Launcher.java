package dz.orsec.modules.secretariatgeneral;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Secrétariat général — rédaction interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("secretariat-general", args); }
}
