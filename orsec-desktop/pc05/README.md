# PC05 — Travaux publics

Existing Maven launcher: `src/main/java/dz/orsec/pc05/Launcher.java`.
Depends on orsec-core; calls DesktopApp.launchWorkstation("PC05", args).
Role access/navigation live in Domain.Role and DesktopApp; thirteen service spaces are defined separately by Portal.
From the desktop root: `bash RUN-LINUX.sh PC05` or `RUN-PC05-LOCAL.bat` after building/preparing dependencies. Maven alternative: `mvn -pl pc05 -am install` then `mvn -pl pc05 javafx:run` (dependencies must be locally installed).
Validate with InfrastructureCompatibilityTest, CoreSmokeTest and the role's workflow tests in docs/TEST_MATRIX.md. A class-load check is not an interactive launch check.
