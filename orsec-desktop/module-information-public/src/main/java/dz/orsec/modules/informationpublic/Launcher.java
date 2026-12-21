package dz.orsec.modules.informationpublic;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Information du public interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("information-public", args); }
}
