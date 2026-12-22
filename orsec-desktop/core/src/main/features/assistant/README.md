# Assistants ORSEC

L’entrée de navigation **Assistant IA** est disponible dans les 14 modules et ouvre l’onglet RAG documentaire. Les onglets Questions, Simulation, Missions et moyens et Rechercher dans le plan restent disponibles; les outils locaux utilisent le contexte et les permissions du module actif.

| Fichiers | Responsabilité |
|---|---|
| AssistantPane.java | Interface documentaire, question, historique en mémoire par session de rôle, statut, annulation, sources/extraits et avertissements. Aucun accès aux écritures opérationnelles. |
| OrsecAiClient.java | Façade publique compatible; l'ancienne méthode ask(String) renvoie le texte du vrai RAG. L'interface utilise le résultat typé ask(question, region). |
| TichyAssistantPane.java | Onglet RAG chargé à sa sélection; les outils locaux existants sont conservés. |
| TichyAnswers / TichyKnowledge | Réponses déterministes et extraits locaux inchangés. |
| EditorialAiClient.java | Appels asynchrones au modèle local pour l’analyse du plan et l’aide rédactionnelle structurée. Les réponses sont validées contre les locations/faits fournis; cette classe ne lit ni n’écrit dans RAG. |
| core/src/main/java/dz/orsec/assistant/rag/ | DocumentAssistant, HttpRagClient, RagConfig, DocumentAnswer et BackendHealth. JDK HttpClient + Gson déjà déclaré. |

DesktopApp porte AssistantPane.Session et la remet à zéro à l'ouverture d'une nouvelle session de rôle. Aucune conversation n'est écrite sur disque ni ajoutée implicitement à la question envoyée au backend. Les callbacks HTTP reviennent sur le thread JavaFX; ne pas ajouter get()/join() dans l'interface.

Configuration : ai.properties.example; guide : docs/RAG_INTEGRATION_GUIDE.md à la racine du dépôt. Dépendances locales historiques : missions, plan, plateforme et simulation. L'API locale conserve /api/ask pour le RAG et expose /api/scenario/generate pour une génération sans retrieval, avec hôtes de boucle locale uniquement et redirections interdites. Le bouton « Préparer l’IA avec des exemples » lit `orsec-desktop/scenario-examples`, rejette tout fichier refusé par `SimulationScenario.parse` et envoie les JSON acceptés comme contexte, jamais pour du fine-tuning. Le backend local résume ces exemples et ne reçoit aucun dossier opérationnel. `SimulationScenario.parse` valide ensuite la réponse avant l'activation de l'export; l'import DEMO reste une action distincte. L'ancien client de transport et son test ont été retirés; aucun ancien backend Python ne doit être restauré.

Les endpoints éditoriaux `/api/editorial/analyze` et `/api/editorial/suggest` sont distincts : ils reçoivent seulement le snapshot structuré fourni par le bureau SG, interrogent Ollama localement sans retrieval ni accès Qdrant, et renvoient des résultats `unverified`. Le client Java n’accepte que des constats rattachés aux emplacements et faits transmis; il ne transforme pas une sortie modèle en donnée officielle. La revue et les résultats du laboratoire restent dans l’espace local dédié et ne sont pas synchronisés.

Tests ciblés depuis orsec-desktop : python scripts/run-tests.py RagClientIntegrationTest RagAssistantUiTest ScenarioGenerationUiTest. Pour les outils locaux : TichySprint6Test, TichySprint6UiTest, TichyUpgradeTest et CoreSmokeTest. Un environnement JavaFX sans écran nécessite le JAR Monocle compatible indiqué dans la matrice de tests.
