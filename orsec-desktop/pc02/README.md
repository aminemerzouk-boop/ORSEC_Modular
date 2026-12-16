# PC02 — Protection Civile

Existing Maven launcher: `src/main/java/dz/orsec/pc02/Launcher.java`.
Depends on orsec-core; calls DesktopApp.launchWorkstation("PC02", args).
Role access/navigation live in Domain.Role and DesktopApp; thirteen service spaces are defined separately by Portal.
From the desktop root: `bash RUN-LINUX.sh PC02` or `RUN-PC02-LOCAL.bat` after building/preparing dependencies. Maven alternative: `mvn -pl pc02 -am install` then `mvn -pl pc02 javafx:run` (dependencies must be locally installed).
Validate with InfrastructureCompatibilityTest, CoreSmokeTest and the role's workflow tests in docs/TEST_MATRIX.md. A class-load check is not an interactive launch check.
