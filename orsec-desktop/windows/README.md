# Windows batch utilities

Run these scripts from any working directory; each helper changes to the `orsec-desktop` project root before using project files. The two user-facing launchers remain at the project root:

- `../START-ORSEC.bat` — normal profile; no preset usernames or passwords. Creates the service window and opens the Secrétariat général client for local administrator bootstrap.
- `../START-ORSEC-SIMULATION.bat` — isolated DEMO simulation; provisions missing module accounts with the first word of each module slug as username. See [`../SIMULATION-LOGINS.txt`](../SIMULATION-LOGINS.txt) for all simulation-only usernames and the `123456789123` password.

## Service and presentation

- `START-ORSEC-SERVICE.bat` — normal shared service only.
- `START-ORSEC-DEMO-SERVICE.bat` — isolated simulation service only, with module-account seeding enabled.
- `START-TEACHER-DEMO.bat` — separate Tichy presentation dataset; it does not use the simulation credentials.
- `DEMARRER-ORSEC.bat` — implementation helper called by the top-level normal launcher.
- `REINITIALISER-DEMO-LOCAL.bat` — resets only the isolated presentation profile.

The server is a shared headless process; an administrator is a user account/profile inside the Secrétariat général interface, not a separate server or Windows service.

## Module clients

The 14 `RUN-<MODULE>.bat` scripts each open one module client. Pass `-Demo` for the isolated simulation or `-Presentation` for the separate presentation profile. Simulation accounts are assigned only to their matching module; the `secretariat` login for `secretariat-general` is the simulation administrator.

## Build and tests

- `BUILD-MAVEN-WINDOWS.bat` — full Maven build and dependency copy.
- `BUILD-OFFLINE-WINDOWS.bat` — build with prepared local dependencies.
- `BUILD-WINDOWS.bat` — legacy Maven build helper.
- `RUN-CORE-TESTS.bat`, `RUN-DEMO-CHOICE-TEST.bat`, `RUN-FIRE-REHEARSAL-TEST.bat`, `RUN-FLOW-TESTS.bat`, `RUN-SPRINT4-TESTS.bat`, and `RUN-UX-TESTS.bat` — focused verification utilities.

## Optional PostgreSQL

`INIT-POSTGRES-WINDOWS.bat` and `SEED-POSTGRES-WINDOWS.bat` initialize or seed the optional database. Follow `../docs/DATABASE_INTEGRATION.md`; never point test or seed commands at operational data.
