# ORSEC — assistant documentaire RAG intégré

| Emplacement | Rôle |
|---|---|
| orsec-desktop/ | Application JavaFX, sept postes, fonctions ORSEC et interface RAG. |
| orsec-ai/ | Unique backend IA : FastAPI, Llama 3.2, Ollama, Qdrant et recherche documentaire. |
| docs/RAG_INTEGRATION_GUIDE.md | Démarrer l'API locale, configurer et utiliser Assistant IA. |
| docs/RAG_INTEGRATION_REPORT.md | Changements, périmètre vérifié et limites de ce jalon. |
| docs/RAG_INTEGRATION_TEST_REPORT.md | Tests réellement exécutés, échecs existants et tests non exécutés. |
| docs/RAG_INTEGRATION_CHANGES.csv | Fichiers source/configuration/documentation modifiés, ajoutés ou retirés. |
| docs/MODULE_INDEX.md | Trouver le module concerné sans relire tout le projet. |

Dans l'application, ouvrir **Assistant IA → RAG documentaire**. Les réponses affichent leurs sources et leur statut provisoire. Les outils locaux de calcul, de plan et de simulation restent disponibles dans leurs onglets.

Le client Java utilise /api/ask et /health, sans journaliser les questions/réponses ni modifier les dossiers opérationnels. L'ancien backend expérimental supprimé n'est pas restauré. Les modèles, documents d'origine et volumes vectoriels ne sont pas inclus et ne sont jamais recréés ou réindexés automatiquement.

L'accès distant non sécurisé est désactivé. Le déploiement PC07/LAN nécessite les protections et vérifications indiquées dans docs/architecture/AI_INTEGRATION_PLAN.md. Les anciens rapports de refactoring et leurs cartes de migration sont conservés comme historique du jalon précédent.
