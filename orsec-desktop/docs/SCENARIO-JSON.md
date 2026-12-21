# ORSEC simulation scenarios (JSON, schema version 1)

The DEMO **Simulation** page accepts a versioned, data-only JSON file. The instructor can load the bundled Protection civile example or import an AI-generated file. It is validated once on import and again by the shared service before the session is created. The file is not executable: Java, JavaScript, expressions, URLs, arbitrary record fields, and unknown JSON properties are not accepted.

## Start and scope

1. Start the ORSEC service and the separate DEMO profile; do not point the exercise at an operational service.
2. In **Expertise et bilan**, open **Simulation** and choose **Charger le scénario Protection civile** or **Importer un scénario JSON**.
3. Review the scenario preview and confirm. Every module assigned to the exercise opens its own **Simulation** page to acknowledge attendance and follow the active instructions.
4. Use the timeline and completion criteria as a facilitation guide. A manual step requires an explicit facilitator advance; an automatic criterion is evaluated against authoritative server state.

The bundled scenario is `core/src/main/resources/dz/orsec/core/simulation/scenarios/protection-civile-feux-foret.json`. Its content is explicitly fictional exercise data. Starting a session does not create reports, incidents, patients, missions, alerts, or plans; the scenario's report, event, mission, and casualty entries are facilitator templates. A template only seeds a DEMO team, resource, facility, or shelter record when its numeric `people`, `quantity`, or `capacity` is explicitly supplied. Omitted or `null` quantities remain unknown; generated records carry the scenario ID and are not operational inventory.

## Machine-readable schema

`SCENARIO-JSON.schema.json` is a JSON Schema draft 2020-12 authoring aid. Application validation is stricter for cross-references and runtime rules: IDs must be unique across all scenario collections; every report/event/mission/zone/team/resource reference must resolve; all participant, template-owner, and completion-filter module slugs must be declared; referenced teams and resources must belong to the mission's responsible module; timeline entries must be chronological; and mission ownership must use a module that can receive a mission in the current ORSEC build.

## Main shape

A scenario contains:

- `schemaVersion`, `id`, `title`, `language`, `source`, `exerciseOnly`;
- `hazardType`, `description`, `area`, `durationMinutes`, `safetyNotice`, `weather`;
- canonical `modules` with a `required` flag and responsibility statement;
- `objectives`, `successCriteria`, `debriefQuestions`, and `facilitatorNotes`;
- `zones` / sectors and aggregated `populationGroups`;
- optional team, resource, facility, and shelter templates;
- `reports`, `events`, `missions`, and an ordered `timeline`;
- timeline completion rules chosen from the fixed vocabulary in the JSON Schema (for example `participants-ready`, `record-count`, `event-activated`, `missions-complete`, `orsec-lifted`, `all`, and `any`).

Completion rules are declarative and bounded; they are not a general-purpose rule language. Imported scenarios are limited to **48 KiB**, 14 canonical modules, 60 timeline steps, 50 zones, 50 reports, 20 events, 50 missions, 1,000 explicitly generated personnel records across all teams, and bounded nested completion rules. Counts and text lengths are also capped.

## Canonical module slugs

Use these exact strings in `modules`, team/resource ownership, mission ownership, step participants, support modules, and simulated outages. Do not use legacy `PC01`–`PC07` values as participant identities.

- `secours-evacuation`
- `securite-publique`
- `sante-salubrite`
- `information-public`
- `solidarite-ravitaillement`
- `energie`
- `hebergement-provisoire`
- `travaux-publics`
- `eau-potable`
- `equipements-materiels`
- `liaison-telecommunications`
- `transport`
- `expertise-bilan`
- `secretariat-general`

## Authoring notes

- Keep scenario names, signalements, victim counts, locations, sectors, and decisions marked as exercise content. Do not place real personal data or unverified operational instructions in an AI-generated file.
- Use `null` or omit optional team staffing, stock quantities, and capacity when the source does not state them. The import does not infer availability.
- `fatality` population groups are aggregate context only and never create patient records. `casualtyDrafts()` can describe anonymous demo patient drafts for a facilitator, but session start does not persist them; the combined casualty/fatality count is capped at 100.
- Event and mission templates describe what a facilitator and participants should create; starting a session does not auto-create operational records.
- `simulatedOfflineModules` names canonical module slugs whose clients will be isolated at that step. The operations remain in each module's local cache until the user reconnects.
- Treat scenario text as a prompt, not authority. Confirm any local plans, authorities, services, destination capacities, routes, and procedures outside the exercise before real-world use.
