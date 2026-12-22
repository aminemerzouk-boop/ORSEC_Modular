# Module index

Paths are relative to the repository root. The 14 account-assigned application modules are separate Maven launchers over one shared `orsec-core` service/API. The module ownership manifest is [`orsec-desktop/architecture.json`](../orsec-desktop/architecture.json); the structural check is `python3 orsec-desktop/scripts/check-architecture.py`.

## Application modules

| Account module slug | Interface | Maven project / Windows launcher |
|---|---|---|
| `secours-evacuation` | Secours et évacuation | `orsec-desktop/module-secours-evacuation` · `orsec-desktop/windows/RUN-SECOURS-EVACUATION.bat` |
| `securite-publique` | Sécurité publique | `orsec-desktop/module-securite-publique` · `orsec-desktop/windows/RUN-SECURITE-PUBLIQUE.bat` |
| `sante-salubrite` | Santé et salubrité | `orsec-desktop/module-sante-salubrite` · `orsec-desktop/windows/RUN-SANTE-SALUBRITE.bat` |
| `information-public` | Information du public | `orsec-desktop/module-information-public` · `orsec-desktop/windows/RUN-INFORMATION-PUBLIC.bat` |
| `solidarite-ravitaillement` | Solidarité et ravitaillement | `orsec-desktop/module-solidarite-ravitaillement` · `orsec-desktop/windows/RUN-SOLIDARITE-RAVITAILLEMENT.bat` |
| `energie` | Énergie | `orsec-desktop/module-energie` · `orsec-desktop/windows/RUN-ENERGIE.bat` |
| `hebergement-provisoire` | Hébergement provisoire | `orsec-desktop/module-hebergement-provisoire` · `orsec-desktop/windows/RUN-HEBERGEMENT-PROVISOIRE.bat` |
| `travaux-publics` | Travaux publics | `orsec-desktop/module-travaux-publics` · `orsec-desktop/windows/RUN-TRAVAUX-PUBLICS.bat` |
| `eau-potable` | Eau potable | `orsec-desktop/module-eau-potable` · `orsec-desktop/windows/RUN-EAU-POTABLE.bat` |
| `equipements-materiels` | Équipements et matériels | `orsec-desktop/module-equipements-materiels` · `orsec-desktop/windows/RUN-EQUIPEMENTS-MATERIELS.bat` |
| `liaison-telecommunications` | Liaison et télécommunications | `orsec-desktop/module-liaison-telecommunications` · `orsec-desktop/windows/RUN-LIAISON-TELECOMMUNICATIONS.bat` |
| `transport` | Transport | `orsec-desktop/module-transport` · `orsec-desktop/windows/RUN-TRANSPORT.bat` |
| `expertise-bilan` | Expertise et bilan | `orsec-desktop/module-expertise-bilan` · `orsec-desktop/windows/RUN-EXPERTISE-BILAN.bat` |
| `secretariat-general` | Secrétariat général | `orsec-desktop/module-secretariat-general` · `orsec-desktop/windows/RUN-SECRETARIAT-GENERAL.bat` |

Every module navigation includes **Assistant IA**. Its local tools retain the active module’s context and permissions; the documentary RAG tab is also reachable from each module.

An account stores one or more module slugs plus a security profile; it has no PC/post assignment. Existing PC01–PC07 accounts are migrated to module assignments at account-directory load, and their legacy post field is not written back. PC/post labels that remain in historical records and workflow fixtures are compatibility/domain context, not account identity or authorization. New plan-revision correspondence, audience lists, minute/proof keys, and local draft paths use canonical module slugs; historical numeric measure codes, PC recipients/fields, PC-owned inventory rows, and old role-folder drafts are read only for compatibility.

## Shared feature ownership

Java compatibility classes remain in package `dz.orsec.core`, grouped under `orsec-desktop/core/src/main/features/<feature>/java/dz/orsec/core`. New module launchers and the shared module backend API live outside those feature roots.

| Feature | Start here | Implementation / responsibility |
|---|---|---|
| shell | [`README`](../orsec-desktop/core/src/main/features/shell/README.md); `DesktopApp, Portal, RecordEditor, ClosurePane` | `orsec-desktop/core/src/main/features/shell/java` — Authenticated module launch, navigation/lifecycle and shared record forms. |
| plan | [`README`](../orsec-desktop/core/src/main/features/plan/README.md); `TichyPlan, TichyPlanPane, TichyPlanReview` | `orsec-desktop/core/src/main/features/plan/java` — Plan/measure records, activation decisions, validation and export. |
| revision | [`README`](../orsec-desktop/core/src/main/features/revision/README.md); `PlanWorkshop, RevisionFlow, WorkshopPane, EditorialDraftStore, EditorialPlanContext, EditorialRuleChecks, EditorialWorkspaceStore, EditorialEvaluation, PlanMapAnnex` | `orsec-desktop/core/src/main/features/revision/java` — Existing contribution/version workflow plus structured SG drafting, separate local recovery/review/lab history, deterministic editorial checks, isolated evaluation helpers, and document/map annex generation. Plan writes still use the existing ClientService/ServerEngine path. |
| missions | [`README`](../orsec-desktop/core/src/main/features/missions/README.md); `MissionWorkspace, AssignmentPane, TichyInventory` | `orsec-desktop/core/src/main/features/missions/java` — Mission workspaces, team/equipment assignment and stock comparisons. |
| population | [`README`](../orsec-desktop/core/src/main/features/population/README.md); `CaseAssignments, CaseAssignmentPane, TichyPopulationPane` | `orsec-desktop/core/src/main/features/population/java` — Case/team links and population workflow; capacity rules remain authoritative in the shared service. |
| alerts | [`README`](../orsec-desktop/core/src/main/features/alerts/README.md); `Communications, CommunicationPane, TichyAlerts, TichyAlertPane, RgbTimeCrypt` | `orsec-desktop/core/src/main/features/alerts/java` — Messages, receipts, escalation/contact tracking and encrypted communication helpers. |
| maps | [`README`](../orsec-desktop/core/src/main/features/maps/README.md); `TichyMap, TichyMapsPane, TerritoryAtlas, OsmData, TichyData` | `orsec-desktop/core/src/main/features/maps/java` — Offline rendering, GIS layers, spatial catalog, territory data and map annotations. |
| simulation | [`README`](../orsec-desktop/core/src/main/features/simulation/README.md); `Exercise, ExercisePane, TichyExercise, FireDemo, DemoDataset, DemoMode` | `orsec-desktop/core/src/main/features/simulation/java` — Exercises, injections, scoring state, presentation fixtures, scenario JSON validation and in-context example loading. |
| assistant | [`README`](../orsec-desktop/core/src/main/features/assistant/README.md); `TichyAnswers, TichyKnowledge, TichyAssistantPane, AssistantPane, EditorialAiClient, OrsecAiClient` | `orsec-desktop/core/src/main/features/assistant/java` — Local rules/excerpts, documentary RAG, and separate loopback-only editorial analyze/suggest calls that bypass RAG and return unverified, source-addressed drafts/findings. |
| registry | [`README`](../orsec-desktop/core/src/main/features/registry/README.md); `ServiceRegister` | `orsec-desktop/core/src/main/features/registry/java` — Module-owned service inventory/register and its validation. |
| platform | [`README`](../orsec-desktop/core/src/main/features/platform/README.md); `Domain, Codec, ClientService, OrsecBootstrapMain, ModuleCatalog, PermissionPolicy, ServerEngine, ServerHost, PostgresStore, PostgresProjection` | `orsec-desktop/core/src/main/features/platform/java` — Records, module/account migration, authorization, wire formats, synchronization, authoritative validation and storage. |
| shared module API | `dz.orsec.modules.ModuleBackend, ModuleBackendRegistry`, 14 backend adapters | `orsec-desktop/core/src/main/java/dz/orsec/modules` — One shared backend boundary and registry entry per standalone interface. |
| extracted infrastructure | `ProfilePaths, UdpDiscovery, SqliteCache` and `dz.orsec.assistant.rag.*` | `orsec-desktop/core/src/main/java/dz/orsec` — JDK/library adapters isolated from feature code; module backend contracts are tracked separately. |

The optional RAG service remains under `orsec-ai`. See [`RAG_INTEGRATION_GUIDE.md`](RAG_INTEGRATION_GUIDE.md), [`RAG_INTEGRATION_TEST_REPORT.md`](RAG_INTEGRATION_TEST_REPORT.md), and the affected feature README before changing an interface boundary.
