# Vérification du Sprint 6

| Suite | Résultat | Périmètre |
| --- | ---: | --- |
| TichySprint6Test | 53 réussies | Fiches, versionnage, rôles, lancement et levée, atlas, pénuries, capacité, journaux, cache SQLite et reprise après coupure. |
| TichySprint6UiTest | 10 réussies | Création d’un exercice, boutons d’injection, rendu du SIG et de la planche d’inondation, plan, alertes et population. |
| CoreSmokeTest | 72 réussies | Règles de base, API locale, cache et conflits. |
| Sprint4RulesTest | 19 réussies | Règles des exercices historiques, messages et levée. |
| Sprint4IntegrationTest | 314 réussies | Trois scénarios historiques, isolation des sessions, redémarrage et resynchronisation. |
| SimulationFixTest / SimulationFixUiTest | 27 / 9 réussies | Validation des étapes historiques et interface partagée. |
| DemoChoiceTest | 55 réussies | Choix et préremplissages historiques. |
| WorkspaceFlowTest / MapIntegrationTest | 54 / 21 réussies | Missions, admissions, réservations et cartographie historique. |
| Sprint4UiTest | 17 réussies | Pages PC, messages, paramètres et exercices historiques. |

Les essais ont utilisé Java 21 et les bibliothèques JavaFX 21.0.2 Linux x86-64. Les tests d’interface ont tourné avec un affichage virtuel. La démonstration physique sur sept PC Windows connectés au Wi-Fi de la salle reste à effectuer.

Le test historique FireFormLayoutTest exige l’affichage de la fiche Signalement sans défilement. Dans l’affichage virtuel utilisé, cette fiche nécessite 26 px de défilement. Le même écart a été reproduit avec l’archive d’origine.

## Mise à jour de la gestion du plan

Le 17 novembre 2026, 63 contrôles métier et 16 contrôles JavaFX ont réussi. Les nouveaux contrôles couvrent la complétude des affectations par phase, le rejet d’un dossier modifié après examen, les transitions jusqu’au visa de la daïra, le déverrouillage avant le visa APC et la structure du dossier Word. La saisie du responsable et du suppléant dans la fenêtre organisée par phase a été testée. Les suites CoreSmokeTest, Sprint4RulesTest et SimulationFixUiTest ont aussi réussi (100 contrôles au total). Les essais JavaFX ont été réalisés sous Linux avec affichage virtuel.
