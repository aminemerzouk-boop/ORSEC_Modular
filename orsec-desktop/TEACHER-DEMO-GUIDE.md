# Quick ORSEC presentation guide (Windows)

## What the presentation loads

`windows\START-TEACHER-DEMO.bat` starts the shared ORSEC service with an isolated **presentation dataset** and opens the Information du public module. The fictional Tichy flood-exercise data includes reports, an active incident, teams and personnel, resources, missions, map items, health and shelter records, messages, and 120 synthetic case records. It contains no real operational or patient data.

The presentation profile is `%USERPROFILE%\.orsec-tichy-presentation-v7`, separate from the normal ORSEC profile. Choose **R** to reset only that presentation profile (including its accounts and TLS pin), or **K** to keep its previous changes. Close all ORSEC windows before resetting.

## One-time setup

1. Install JDK 21 and Maven, then build the shared core and module launchers:
   ```bat
   cd orsec-desktop
   windows\BUILD-MAVEN-WINDOWS.bat
   ```
   `windows\BUILD-OFFLINE-WINDOWS.bat` can be used after dependencies have been prepared.
2. Double-click `windows\START-TEACHER-DEMO.bat`. Choose **R** and confirm **Y** for a pristine presentation profile, or choose **K** to keep the last run.
3. The shared service and Information du public interface start separately. Connect to `127.0.0.1`. Compare the TLS fingerprint shown by the service with the client’s first-use prompt, then pin it.
4. On a clean profile, create the first administrator during bootstrap. Choose your own username, display name, and a unique password of at least 12 characters. There is no preset username or password.

## Optional module windows

The initial administrator is assigned all modules in the isolated presentation profile. Keep the service window running, then open any additional interface from `orsec-desktop`, for example:

```bat
windows\RUN-SECRETARIAT-GENERAL.bat -Presentation
windows\RUN-SECOURS-EVACUATION.bat -Presentation
windows\RUN-EXPERTISE-BILAN.bat -Presentation
```

Sign in with the administrator account created during bootstrap. The Secrétariat général module contains account administration and the shared incident coordination pages. Expertise et bilan contains the security audit and exercise history. Each module is a separate client; all use the same presentation service and data.

## Photo gallery: presentation simulation

In the isolated presentation profile, selecting a photo saves a local copy and makes it available for preview. The progress animation is **simulated**: it does not upload the image to the service, and the item stays local. The gallery displays this warning while presentation mode is active. Do not describe the animation as a successful upload or service confirmation. Normal profiles use the authenticated shared media service.

## Ready-to-say presentation (about 2 minutes)

> Good morning. I prepared this ORSEC demonstration so I can present a realistic workflow without manually entering lots of records before class.
>
> `windows\START-TEACHER-DEMO.bat` opens a separate presentation profile with fictional Tichy flood-exercise data: reports and an incident, teams and personnel, resources, missions, map items, health and shelter records, messages, and 120 synthetic case records. These are examples only; they are not real people or dispatch instructions.
>
> The launcher lets me keep presentation changes or reset only the presentation profile. My normal ORSEC profile is not erased. There is no shared demo password: I create the presentation administrator myself.
>
> The application is divided into standalone modules that use the same ORSEC service. I can move from Information du public to the Secrétariat général for incident coordination, then open Secours et évacuation, Santé et salubrité, or Hébergement provisoire to show the related operational records. Accounts receive module assignments rather than PC posts.
>
> The goal is to show how work areas connect while access follows each account’s security profile and assigned modules. All data is fictional and for classroom demonstration only. Thank you.

## Live demonstration (about 3 minutes)

1. Start `windows\START-TEACHER-DEMO.bat` and choose **K** to keep the data. Keep the shared service running.
2. In Information du public, show the fictional report and the separate incident-photo gallery.
3. Open `windows\RUN-SECRETARIAT-GENERAL.bat -Presentation`. Show the shared dashboard, reports, incident/event coordination, and missions.
4. Open `windows\RUN-SECOURS-EVACUATION.bat -Presentation` or `windows\RUN-TRANSPORT.bat -Presentation` to show module-scoped missions, maps, teams, or routes.
5. Open `windows\RUN-SANTE-SALUBRITE.bat -Presentation` and `windows\RUN-HEBERGEMENT-PROVISOIRE.bat -Presentation` to show synthetic care and shelter records. Explain that declared capacity is not necessarily verified usable capacity.
6. Open `windows\RUN-EXPERTISE-BILAN.bat -Presentation` to show the audit/exercise area. Close by reminding the audience that the dataset is fictitious.

The shared service seeds the presentation data automatically; do not manually create it or describe it as a live operational situation. If you reset, bootstrap the presentation administrator again.
