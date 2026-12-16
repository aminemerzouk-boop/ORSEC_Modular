# Inventaire ciblé du jalon RAG

| Zone | Fichiers principaux / dépendance |
|---|---|
| Interface | AssistantPane, TichyAssistantPane; accès par DesktopApp → Assistant IA |
| Façade | OrsecAiClient, signature texte compatible et accès typé |
| Transport/configuration | core/src/main/java/dz/orsec/assistant/rag/ : DocumentAssistant, HttpRagClient, RagConfig, DocumentAnswer, BackendHealth |
| Fonctions conservées | TichyAnswers, TichyKnowledge, simulations, calculs et consultation de plans inchangés |
| Backend | orsec-ai/backend/app/main.py → hybrid/answering/common/keyword_rank; code et configuration reçus inchangés |
| Tests d'intégration | RagClientIntegrationTest (46 contrôles); RagAssistantUiTest (43 contrôles) |
| Déploiement | ai.properties.example; Compose existant, localhost seulement |

Les 60 classes Java de compatibilité restent dans leurs onze racines de fonctionnalités. Les paquets extraits sont platform.config, platform.network, platform.cache et assistant.rag. Le backend supprimé et le transport expérimental ne sont pas présents. MODULE_INDEX.md guide les modifications futures; RAG_INTEGRATION_CHANGES.csv liste les changements de ce jalon. Les anciens rapports/cartes de refactoring sont conservés comme historique.
