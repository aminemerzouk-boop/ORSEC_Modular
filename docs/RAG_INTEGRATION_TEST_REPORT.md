# Tests de l'intégration RAG ORSEC

Date : 14 décembre 2026. Référence : ORSEC_Modular.rar fourni pour ce jalon. Les résultats antérieurs de refactoring sont historiques.

## Résultats exécutés

| Vérification | Résultat réel |
|---|---|
| Compilation Maven avant modification | Réussie : core et les sept modules PC |
| État de référence ciblé | CoreSmokeTest, InfrastructureCompatibilityTest, ancien test HTTP expérimental : réussis avant migration |
| Suite Java complète reçue | 19 réussies, 2 échecs, 1 non exécuté sur 22 classes exécutables |
| Compilation Maven finale propre | Réussie : clean package; classes de l'ancien transport absentes |
| Suite Java complète intégrée | 20 réussies, 2 échecs, 1 non exécuté sur 23 classes exécutables |
| RagClientIntegrationTest | 46 vérifications réussies contre un serveur HTTP local simulé |
| RagAssistantUiTest | 43 vérifications réussies sur de vrais contrôles JavaFX avec serveur HTTP simulé |
| Tests Python du backend inchangé | 15 tests unittest réussis, avant et après |
| Lanceurs PC01–PC07 | Sept RUN-LINUX.sh réellement lancés; chacun reste actif six secondes sans exception de démarrage, puis est terminé volontairement |
| Navigation des sept rôles | Chaque Assistant IA ouvre le RAG; les onglets/questions locaux restent accessibles; état opérationnel inchangé |
| Architecture et scripts | check-architecture.py réussi; syntaxe bash des scripts Linux vérifiée |
| Comparaison des sources protégées | Code métier hors assistant/navigation, POM, SQL, ressources, lanceurs et bibliothèques Windows reçues inchangés |
| Backend RAG | Code Python, tests, Dockerfiles, Compose, données OCR et configurations de modèle inchangés |

## Scénarios RAG couverts

Le client HTTP vérifie /health et /api/ask, le JSON UTF-8/échappé, les huit champs de réponse, les sept champs de source, les valeurs nulles, l'absence de preuve, les réponses lentes, délais et annulations, les erreurs HTTP 400/401/403/404/422/429/500/503, les redirections non suivies, le JSON/type/contrat invalide, les références sans source, le backend arrêté, la validation locale des questions et l'ordre de priorité de configuration. Les URL distantes ou contenant des identifiants sont refusées.

Les tests JavaFX vérifient l'indicateur d'attente, le blocage des doubles envois, un événement du thread JavaFX traité pendant la requête lente, la réponse Unicode, les références/sections/extraits/statuts affichés, la conservation de l'historique après reconstruction du panneau, l'absence de sources inventées, les erreurs sans réponse de remplacement, la conservation de la saisie, l'annulation et les réponses tardives, les délais, l'état de santé dégradé, la configuration distante invalide et l'API arrêtée. Ils ouvrent ensuite le véritable chemin DesktopApp → Assistant IA pour les sept rôles et comparent les octets de l'état opérationnel avant/après.

La capture validation-rag-integration/RAG_UI_MOCK_PREVIEW.png a été inspectée visuellement : références, extraits, avertissements et commandes restent lisibles dans le thème existant. Ses données sont simulées, sans réponse issue d'un vrai modèle.

## Détail de la suite Java

| Test Java | Référence reçue | Version intégrée |
|---|---|---|
| CompactLayoutTest | PASS | PASS |
| CoreSmokeTest | PASS | PASS |
| dz.orsec.core.DatabaseIntegrationTest | NOT_RUN | NOT_RUN |
| DemoChoiceTest | FAIL | FAIL |
| FireFormLayoutTest | PASS | PASS |
| FirePresentationTest | FAIL | FAIL |
| InfrastructureCompatibilityTest | PASS | PASS |
| MapIntegrationTest | PASS | PASS |
| dz.orsec.core.RagAssistantUiTest | Ajouté | PASS |
| dz.orsec.core.RagClientIntegrationTest | Ajouté | PASS |
| dz.orsec.core.RevisionWorkflowTest | PASS | PASS |
| SimulationFixTest | PASS | PASS |
| SimulationFixUiTest | PASS | PASS |
| Sprint4IntegrationTest | PASS | PASS |
| Sprint4RulesTest | PASS | PASS |
| Sprint4UiTest | PASS | PASS |
| dz.orsec.core.Sprint7WorkshopTest | PASS | PASS |
| dz.orsec.core.TichySprint6Test | PASS | PASS |
| dz.orsec.core.TichySprint6UiTest | PASS | PASS |
| dz.orsec.core.TichyUpgradeTest | PASS | PASS |
| UiRegression | PASS | PASS |
| UxRegression | PASS | PASS |
| WorkspaceFlowTest | PASS | PASS |

L'ancien LegacyChatCompatibilityTest a été exécuté avec succès sur la référence, puis retiré avec le transport supprimé. Il est remplacé par les tests du contrat RAG; il n'y a pas de second backend Python de test ou de production.

## Échecs conservés et non-exécutions

- DemoChoiceTest échoue avant et après au même contrôle : mode control present on landing.
- FirePresentationTest échoue avant et après au même contrôle : complete record in one tab.
- Aucun de ces échecs n'est présenté comme une réussite ou corrigé par une modification hors périmètre.
- DatabaseIntegrationTest compile mais n'est pas exécuté : il écrit dans PostgreSQL et aucune instance jetable compatible n'était disponible. Les autres tests utilisent l'état local, SQLite et HTTP simulé.
- Docker n'est pas disponible et GET http://127.0.0.1:8000/health n'a trouvé aucun service réel. Les images, modèles Ollama, documents source et volumes vectoriels ne sont pas fournis. Aucun test réel FastAPI→Qdrant→Ollama/Llama, build Docker, restauration, ingestion ou réindexation n'a été exécuté.
- Les essais natifs Windows et le déploiement multi-machines/PC07 n'ont pas été exécutés. Le test headless Linux ne remplace pas la validation visuelle et fonctionnelle sur Windows. Les bibliothèques Windows reçues sont conservées sans modification.

## Reproduire

Depuis orsec-desktop : construire avec les scripts Maven existants puis exécuter `python scripts/run-tests.py RagClientIntegrationTest RagAssistantUiTest`, ou `python scripts/run-tests.py` pour toute la suite. En environnement sans affichage, ajouter `--monocle /chemin/openjfx-monocle-21.0.2.jar`. Le runner écrit les résultats JSON et les journaux localement. Ne pas activer son option PostgreSQL sans instance jetable.

Depuis orsec-ai : installer backend/requirements.txt dans un environnement dédié, puis `PYTHONPATH=backend python -m unittest discover -s tests -v` (PowerShell : définir $env:PYTHONPATH='backend').

Outils utilisés : OpenJDK/Javac 21.0.13.1 avec --release 17, Maven 3.9.9, dépendances Java déjà déclarées et Monocle 21.0.2 pour les essais sans écran. Tests Python dans l'environnement isolé créé depuis les requirements reçus; aucune dépendance de l'application n'a été ajoutée. Les réglages de proxy et outils locaux ne sont pas livrés.

La réussite réelle d'une question Llama dans ORSEC reste à confirmer sur l'installation locale équipée du modèle et de l'index. Suivre RAG_INTEGRATION_GUIDE.md. L'accès distant est désactivé tant que les protections de PC07_RAG_DEPLOYMENT.md ne sont pas réalisées et vérifiées.
