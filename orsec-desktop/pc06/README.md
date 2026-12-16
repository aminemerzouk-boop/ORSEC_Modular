# PC06 — Commune / Hébergement

Existing Maven launcher: `src/main/java/dz/orsec/pc06/Launcher.java`.
Depends on orsec-core; calls DesktopApp.launchWorkstation("PC06", args).
Role access/navigation live in Domain.Role and DesktopApp; thirteen service spaces are defined separately by Portal.
From the desktop root: `bash RUN-LINUX.sh PC06` or `RUN-PC06-LOCAL.bat` after building/preparing dependencies. Maven alternative: `mvn -pl pc06 -am install` then `mvn -pl pc06 javafx:run` (dependencies must be locally installed).
Validate with InfrastructureCompatibilityTest, CoreSmokeTest and the role's workflow tests in docs/TEST_MATRIX.md. A class-load check is not an interactive launch check.
