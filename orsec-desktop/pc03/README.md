# PC03 — Police / Gendarmerie

Existing Maven launcher: `src/main/java/dz/orsec/pc03/Launcher.java`.
Depends on orsec-core; calls DesktopApp.launchWorkstation("PC03", args).
Role access/navigation live in Domain.Role and DesktopApp; thirteen service spaces are defined separately by Portal.
From the desktop root: `bash RUN-LINUX.sh PC03` or `RUN-PC03-LOCAL.bat` after building/preparing dependencies. Maven alternative: `mvn -pl pc03 -am install` then `mvn -pl pc03 javafx:run` (dependencies must be locally installed).
Validate with InfrastructureCompatibilityTest, CoreSmokeTest and the role's workflow tests in docs/TEST_MATRIX.md. A class-load check is not an interactive launch check.
