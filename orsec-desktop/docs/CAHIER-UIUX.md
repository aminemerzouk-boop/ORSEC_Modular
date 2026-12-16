# MASTER PROMPT — ORSEC JavaFX Application (UX, UI, and Workflow)

You are a senior product designer, public-sector service designer, accessibility specialist, JavaFX desktop UI architect, and workflow designer. Redesign our ORSEC JavaFX desktop application as a polished, production-minded tool for **creating, reviewing, validating, approving, distributing, and exercising one traceable ORSEC plan**. Focus particularly on the **rédaction / révision** workflow. Treat the following 12-step operational process as the source of truth; do not substitute a generic project-management dashboard or a text editor with tabs.

## 1. The non-negotiable objective

The user's principal objective must remain visible and understandable everywhere:

**« Transformer les contributions vérifiables des 13 services en une version unique du plan ORSEC, prête à être examinée, approuvée et utilisée sur le terrain. »**

Design an **objective-led, guided workflow**. Every page must answer: **Where am I? What is already done? What is missing? What must I do next? Who owns the next action? What prevents finalization?** Always show a prominent, meaningful **Next recommended action**. Users must never have to guess which screen to open next. Permit drafts and parallel service work, while explicitly marking dependencies and publication blockers; do not make the entire system an inflexible linear wizard.

## 2. Users and product constraints

- Primary coordinator: **Secrétaire général**, who launches the revision, assigns work, resolves cross-service conflicts, prepares meetings, assembles and exports the plan, records validation, and starts simulations.
- Contributors: **13 service/module responsables**, their designated **suppléants**, and authorized staff, who review their teams, means, procedures, dependencies, and submitted evidence.
- Additional configurable roles: read-only observers, meeting participants, designated verifiers, APC/Daïra approval administrators. Permissions must be explicit and auditable; do not presume the software itself supplies any legal signature.
- Design for **older, infrequent, and nontechnical administrative users**: exceptionally clear French language, calm and legible screens, large controls, strong contrast, low cognitive load, accessible icons always paired with text, helpful guidance, confirmation for destructive actions, keyboard navigation, visible focus, and forgiving validation.
- This is a **JavaFX desktop app** (FXML + CSS + Java controllers / services), not a web mockup. Design responsive desktop layouts that remain usable around 1366×768 and scale gracefully. Prefer persistent left navigation, a horizontal context/progress banner, clear content surfaces, and a stable bottom action area.
- Default UI language: **French administrative terminology**; support Arabic only as an optional localization with correct RTL behavior. Never randomly mix Arabic and French within controls.
- Use Tichy as the concrete example municipality; allow Sétif and future communes/locations to be configured. Maps and map layers must be replaceable/importable, not hard-coded.

## 3. Product information architecture

Provide these connected, role-aware sections: **Tableau de bord**, **Révisions et versions**, **Contributions des services**, **Équipes et suppléants**, **Moyens / disponibilités**, **Rédaction des modules**, **Dépendances interservices**, **Carte et observations**, **Réunions / décisions / PV**, **Vérification et preuves**, **Documents / exports**, **Approbations / diffusion**, **Simulation / actions de révision**, **Notifications / échéances**, **Historique / traçabilité**, and **Paramètres / droits**.

Keep the same plan version, municipality, module, risk, and phase context visible across screens. Offer search, filters, and direct links to specific problem records. Use the same record identifiers so that a route observation on the map opens the same issue in the agenda, meeting decision, verification, document, and simulation.

## 4. Twelve-stage workflow — all functional requirements mandatory

**01 — Ouvrir une révision.** The coordinator selects the previous Tichy ORSEC plan, specifies why it is being revised, sets the deadline and revision scope, and creates a new draft version. Pre-populate reusable fields but preserve each item's **source, author, prior verification date, and current confidence state**. Clearly distinguish *importé de la version précédente* from *reconfirmé aujourd'hui*; no automatic validation merely because a record was copied.

**02 — Solliciter les contributions.** Send structured requests to each of the 13 modules/services with expected deliverables, responsible person, alternate, due date, and message. Track **envoyé / reçu / ouvert / en cours / répondu / relance nécessaire / en retard**, with reminders and an accountability timeline. Provide a contributor's **Mes demandes** view and one-click navigation to the requested work.

**03 — Vérifier équipes et personnes.** Each service lists teams, individuals, skills, locations, availability, leader, and **suppléant for every required phase**. Detect missing alternates, unassigned phases, and conflicting assignments of a person/team to simultaneous actions. Display warnings with precise owners and correction actions.

**04 — Vérifier les moyens.** Inventory vehicles, equipment, quantities, condition, location, owner/custodian, last inspection, supporting document, and date. Do **not** collapse different concepts into a single status: record **documented in previous plan / declared / independently confirmed** as source-confirmation states, and **available / reserved / out of service (en panne)** as operational availability. Show what is assumed, what is confirmed, what is booked, and what cannot be used; identify resource conflicts between modules.

**05 — Rédiger chaque module de manière guidée.** Provide structured templates **by risk and intervention phase**. Ask explicitly: activation trigger, authority, whom to call, team and alternate, meeting point (*point de rassemblement*), available means, routes/location, interservice needs, action order, report recipient (*destinataire du compte rendu*), fallback, evidence/source, and last verification. Use one field group at a time with concise contextual examples. If a team is entered but the assembly point is missing, show: **« Vous avez affecté une équipe. Où est son point de rassemblement ? »** Offer a manual narrative preview that regenerates from structured records; avoid duplicate text entry.

**06 — Relier les services.** Allow a module to request support or confirmation from another module: requester, provider, resource/service needed, location/route, quantity, deadline, acceptance status, and proof. Show dependencies both as a clear table and an optional understandable graph. Example: Health asks Transport for a driver and vehicle and Public Works for route confirmation; if Health assumes a bus that Transport has not confirmed, surface one shared discrepancy to all concerned and to the coordinator.

**07 — Préparer la réunion.** Build a draft **ordre du jour** directly from unresolved material issues: disputed road, unconfirmed asset, unverified reception center, unanswered contributor, conflicting allocation, or missing alternate. Provide priority, affected services, owner, impact, proposed participants, and links to underlying evidence. Allow the coordinator to edit order and invite participants; distinguish automatically suggested agenda entries from coordinator-approved agenda items.

**08 — Tenir la réunion et décider.** For every issue, capture **constat / problème**, options, **décision**, **motif**, responsible person, due date, **preuve attendue**, and affected records/route/paragraph. Produce a linked **procès-verbal (PV)** with attendees and action list. A meeting note is not evidence that field verification occurred.

**09 — Corriger, vérifier, consolider.** Each assigned service submits results and evidence. Track **À faire / En cours / À vérifier / Confirmé / Rejeté / Bloquant** with timestamps and reviewer. Provide a readiness screen with all unresolved issues, evidence requests, required owner actions, and blocking reasons. Only authorized human verifiers can mark factual data confirmed. Explain exactly why export/finalization is blocked when critical information is unresolved.

**10 — Générer le plan.** Provide a structured **document preview** assembled from the same approved/verified source data: module sheets, responsibilities, teams, means, procedures, maps, selected routes, meeting decisions, provenance, dates, and fallback procedures. Offer **Word (.docx) export** and clear editorial checks. Unverified values must remain visibly tagged **« À confirmer »** or **« Nombre à confirmer »**, never be silently rewritten as facts. Define the local policy for draft exports versus publishable controlled versions and show that distinction.

**11 — Approbation et diffusion.** Model the Tichy-reported sequence **APC → Daïra** as a **configurable local workflow**, subject to confirmation of official practice. Record approving body, decision reference, approver, date, attachments, and result. Lock the issued version; maintain its immutable identifier, distribution audience, acknowledgments, and revision history. Service users must always know the exact approved version they are reading.

**12 — Simulation et boucle de révision.** Launch a simulation against a specifically selected plan version, scenario, and module. Participants read the **same validated procedures and decisions** as the published plan, mark events, record gaps and outcomes, and create improvement actions linked to the exact module, paragraph, resource, map object, or route. Those items become candidates for the next revision instead of disappearing after the exercise.

## 5. Essential cross-screen case: route A / route B

Implement this exact traceable story end to end:
1. Route A appears in a draft; an ambulance driver marks the exact problematic segment on the **map**, saying the vehicle might not pass.
2. The observation is linked to one issue visible to the coordinator, Health, and Public Works; it enters the proposed **meeting agenda**.
3. The meeting proposes Route B and records two verification tasks: Public Works checks B; Health checks vehicle accessibility.
4. Until evidence is accepted, B stays **« À vérifier »**. The coordinator then records the final route choice, rationale, verification date, source, and fallback.
5. The exported Word plan references the chosen route, its justification, verification source and date, and the alternative if blocked.
6. The simulation opens the identical approved route decision and logs any observed failure into the next revision backlog.

On the map, show distinct **layers, legend, route geometry, selection/highlight, linked observation sidebar, statuses, map coordinates/reference**, and a non-map fallback table. Do not fabricate geographic positions or measured travel times; use actual provided Tichy / Sétif maps and verified data when available.

## 6. Layout and interaction standards

- **Orientation:** stable app shell → current plan/version → 12-stage progress trail → current task → form/table/map → contextual details/validation → bottom actions.
- **Guidance:** large **« Continuer là où je me suis arrêté »** CTA; task checklist per stage; contextual microcopy; progress measured by verified outcomes, not just filled fields.
- **Navigation:** left main menu (consistent); workflow breadcrumb; stage list with **Terminé / En cours / Bloqué / À faire**; direct return to dashboard and issue records; unsaved changes prompt; autosave with timestamp when available.
- **Screens:** strong headings and one clear primary action each; use concise labels and realistic French sample data; use 2-column forms at most; keep long forms divided into small logical subsections; no overwhelming 13-service grid as the default view.
- **Accessibility:** aim for WCAG 2.2 AA-level contrast and interaction behavior where applicable; text normally 15–17 px or larger, zoomable; controls with comfortable 44 px targets where possible; errors stated in text, not color alone; high-contrast status labels; Tab/Shift+Tab, Enter, Space, and Esc behavior; screen-reader labels / accessible descriptions where supported; adjustable density and font size.
- **Status semantics:** neutral = not started, blue = in progress, amber = declared/pending verification, red = blocking/late/unavailable, green = human-confirmed. Never make 'copied', 'declared', 'confirmed', 'reserved', and 'broken' synonyms.
- **Trust:** every important datum supports source, editor, timestamp, verification owner, and history. Show conflicts inline and enable resolving them from their actual records.
- **Validation and safety:** preserve drafts; never delete a service's work silently; prevent concurrent overwrite through conflict handling; log approvals and changes; require human action for factual confirmation.

## 7. AI assistant — strictly limited to support

The AI may **summarize service contributions**, highlight contradictions, prepare **questions for meetings**, and propose a **French paragraph draft** from cited structured records. Label content **« Proposition IA — à relire »** and provide editable accept/reject controls. It must not invent counts, teams, route clearance, signatures, dates, approvals, or verification. When an ambulance count is unknown, display **« Nombre à confirmer »**, identify the Health official who must confirm it, and keep the verification task open. Every generated sentence must be traceable to its actual underlying fields and sources.

## 8. Required screens and deliverables

Design at minimum the following **18 views**: (1) revision dashboard; (2) 12-stage journey; (3) launch revision; (4) contribution request + tracking; (5) teams and alternates; (6) assets inventory; (7) guided module editor; (8) cross-service dependencies; (9) agenda builder; (10) decision capture / PV; (11) evidence and blockers; (12) document preview / Word export; (13) APC–Daïra approval / distribution; (14) simulation and improvement; (15) map with Route A/B issue; (16) contributor “My Tasks”; (17) record provenance / version history; (18) notification and action center.

For each view, deliver:
1. **Annotated desktop wireframe** (simple layout pictures with exact location of each UI element), along with at least one realistic example and empty/error/blocked states where relevant.
2. User goal, user role, displayed information, primary/secondary actions, fields, validation conditions, and transition to the next task.
3. Data links and events that connect this screen to other screens, especially the route A/B case.
4. JavaFX-oriented implementation mapping (containers, controls, FXML views, CSS tokens, view-model/controller separation, route/state handling, reusable components).
5. Required data model, status transition diagram, role-permission matrix, traceability/audit requirements, and acceptance criteria for every workflow stage.

Provide one **coherent design system** with neutral light surfaces, accessible dark-navy typography, restrained teal highlights, caution amber, error red, and confirmed green; no decorative gradients, glossy 3D, tiny icons, or generic web-style dashboard clutter. Screens should feel like a reliable finished public-sector desktop product.

## 9. Output and quality bar

Before finalizing, walk through the entire 12-stage scenario from launch to simulation for BOTH the coordinator and a service responsible. Find broken transitions, dead-end screens, duplicate input, hidden responsibilities, confusing status labels, and contradictory source data. Revise until every actionable issue has a clear owner, next action, and outcome. Output a **PDF containing simple readable pictures of the UI element placement for all screens**, plus concise annotations; separately present the implementation-ready master specification. Be rigorous, not merely aesthetic: the interface must actively lead the user toward a verifiable, approved and operational ORSEC plan.
