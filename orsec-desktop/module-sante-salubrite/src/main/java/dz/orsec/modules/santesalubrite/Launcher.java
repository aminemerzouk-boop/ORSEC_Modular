package dz.orsec.modules.santesalubrite;

import dz.orsec.core.DesktopApp;

/** Starts the standalone Santé et salubrité interface on the shared ORSEC platform. */
public final class Launcher {
    private Launcher() { }
    public static void main(String[] args) { DesktopApp.launchModule("sante-salubrite", args); }
}
