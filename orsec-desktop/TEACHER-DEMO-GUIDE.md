# Quick ORSEC presentation guide (Windows)

## What this demo loads

`START-TEACHER-DEMO.bat` starts PC07 with the built-in **presentation dataset**. On a fresh presentation profile, PC07 creates a separate data store and seeds it with fictitious Tichy exercise records: an active flood incident, reports, teams and personnel, resources, missions, map items, health/shelter records, messages, and population cases. It includes 120 synthetic case records and contains no real operational or patient data.

The presentation profile is `%USERPROFILE%\.orsec-tichy-presentation-v7`. It is separate from the normal `%USERPROFILE%\.orsec-sprint3-v31` profile. The script's **R** option deletes only the presentation profile; it also removes its presentation accounts and saved certificate pin. It does not erase your normal profile. Close all ORSEC windows before choosing **R**.

## Photo gallery: presentation simulation

In the isolated presentation profile, selecting a photo saves a local copy and makes it available for preview. The progress animation is **simulated**: it does not send the photo to PC07, and the item stays local. The gallery displays this warning while presentation mode is active. Do not describe the animation as a successful upload or a PC07 confirmation. Normal profiles use the real authenticated upload path.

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

## Ready-to-say presentation (about 2 minutes)

> Good morning. I prepared this ORSEC demonstration so I can present a realistic workflow without manually entering lots of records before class.
>
> I use `START-TEACHER-DEMO.bat` to open PC07 with a separate presentation profile. On a clean profile, the application loads fictional Tichy flood-exercise data: reports and an incident, teams and personnel, resources, missions, map items, health and shelter records, messages, and 120 synthetic case records. These are examples only; they are not real people or real dispatch instructions.
>
> The launcher lets me keep my previous presentation changes or reset only the presentation profile and load the original mock dataset again. My normal ORSEC profile is not erased. There is no shared demo password: on the first run, I create a presentation admin account myself.
>
> In the live demo, PC07 hosts the service and manages accounts. I can also open PC01 with a separate coordination account to show the operational view. I will follow one incident from its initial report, through the event and map, to missions, teams and resources, then show the population and shelter information and the coordination messages.
>
> The purpose is to show how the different work areas connect and how access depends on a user's post and assigned modules. All the data is fictional and is for classroom demonstration only. Thank you.

## Live demonstration steps (about 3 minutes)

1. If your presentation account is already set up, run `START-TEACHER-DEMO.bat` and choose **K** to keep the data. Choose **R** then **Y** only if you want a clean reset; that removes the presentation admin and certificate pin too. Keep PC07 running during the demo.
2. In the PC01 window, open **Tableau de bord**, then **Signalements** and **Événements**. Point out the fictional Tichy flood report and linked active incident.
3. Open **Atlas Tichy**, then **Missions**, **Équipes**, and **Ressources**. Explain how the map, assigned response work, teams, and means relate to the incident.
4. Open **Victimes**, **Santé**, and **Hébergement** to show synthetic cases and sample facilities/centers. Explain that listed capacity is not automatically the same as verified usable capacity.
5. Open **Communications** in PC01. Switch to the PC07 admin window for **Journal / Audit** and account administration; those pages are role-restricted.
6. Close by reminding the audience that the data is fictitious. Do not describe it as a live operational situation.

The records are seeded automatically when PC07 starts in presentation mode; you do not need to enter them manually or start a new scenario. For the optional two-window setup, follow the PC01 account steps earlier in this guide. If you reset, create the presentation admin and optional PC01 account again.
