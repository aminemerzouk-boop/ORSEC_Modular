# Quick ORSEC presentation guide (Windows)

## What this demo loads

`START-TEACHER-DEMO.bat` starts PC07 with the built-in **presentation dataset**. On a fresh presentation profile, PC07 creates a separate data store and seeds it with fictitious Tichy exercise records: an active flood incident, reports, teams and personnel, resources, missions, map items, health/shelter records, messages, and population cases. It includes 120 synthetic case records and contains no real operational or patient data.

The presentation profile is `%USERPROFILE%\.orsec-tichy-presentation-v7`. It is separate from the normal `%USERPROFILE%\.orsec-sprint3-v31` profile. The script's **R** option deletes only the presentation profile; it also removes its presentation accounts and saved certificate pin. It does not erase your normal profile. Close all ORSEC windows before choosing **R**.

## One-time setup

1. If you are using a checkout, update the branch and rebuild after source changes:
   ```bat
   git pull origin arena/4cbe2288-orsec-modular
   cd orsec-desktop
   BUILD-MAVEN-WINDOWS.bat
   ```
   JDK 21 and Maven are recommended. Once dependencies are prepared, `BUILD-OFFLINE-WINDOWS.bat` is another build option.
2. Double-click `START-TEACHER-DEMO.bat`. Choose **R** then confirm **Y** for a pristine presentation profile, or **K** to keep the presentation data from the last session. On the very first run, either choice works.
3. PC07 starts with the synthetic data. Enter `127.0.0.1` and click **Vérifier le certificat et continuer**. Compare the displayed certificate fingerprint with the local PC07 fingerprint, then pin it when prompted. The presentation profile is separate, so this may be a first-time certificate check even if you already used the regular profile.
4. On the first clean run, create a presentation-only admin account when asked. Choose your own username, display name, and a unique password of at least 12 characters (enter it twice). **There is no preset username or password.** Keep the PC07 window open; it hosts the local server.

## Recommended two-window presentation

For a broad coordination view, create a separate PC01 user from PC07:

1. In PC07, open **Gestion des comptes** → **Nouveau compte**.
2. Enter a username such as `demo.pc01`, a display name, and a unique password (12+ characters) twice.
3. Select **Responsable de crise**, select post **PC01**, leave the default PC01 modules selected, then click **Créer le compte**.
4. Leave PC07 running. Open `RUN-PRESENTATION-PC01.bat` in another window. Connect to `127.0.0.1` and sign in with the PC01 account you just created.

The initial admin is only for the isolated presentation profile. Do not put passwords in this guide or in the batch file. If you only want to demonstrate PC07, skip the PC01 account and second window.

## Five-minute talk track

1. **Introduce the scenario** — “This is a training dataset; every person, capacity, message, and incident shown is fictional.”
2. **Dashboard → Signalements → Événements** — show the sample Tichy flood report and the linked active incident; explain how an initial report becomes a coordinated event.
3. **Atlas Tichy / map → Missions → Équipes / Ressources** — show locations, assigned response missions, participating teams, and available means.
4. **Victimes / Santé / Hébergement** — show the anonymized exercise cases and the distinction between a listed center or facility and capacity verified for use.
5. **Communications** — show the mock coordination messages from the PC01 window. Switch back to the PC07 admin window for **Journal / Audit** and account/security administration; these pages are restricted by role.
6. **Close** — summarize that PC07 hosts the service while PC01 coordinates the operational view, and that the demonstration data must not be treated as real dispatch information.

The seeded records are already present after PC07 starts; you do not need to enter them manually or start a new scenario. Use **K** on later runs to keep your changes. To restore the clean demo, close every ORSEC window, run `START-TEACHER-DEMO.bat`, and choose **R** followed by **Y**; create the presentation admin (and optional PC01 account) again.
