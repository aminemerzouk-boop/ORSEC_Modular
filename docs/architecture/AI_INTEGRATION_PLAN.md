# Intégration RAG — architecture implémentée et suite du déploiement

## Chemin actif

Assistant IA → TichyAssistantPane / onglet RAG documentaire → AssistantPane → DocumentAssistant / OrsecAiClient → HttpRagClient → FastAPI /api/ask et /health → recherche existante → Qdrant et Ollama.

OrsecAiClient conserve son nom et son ancienne signature publique ask(String) pour compatibilité Java; cette méthode appelle désormais le vrai RAG et renvoie son texte. L'interface JavaFX utilise la surcharge typée ask(question, region) afin de conserver la provenance. L'ancien transport et son test sont retirés. Le backend Python expérimental supprimé n'est pas restauré. Le seul backend IA est orsec-ai/.

Les questions locales, calculs de mission/ressources, plans et simulations demeurent des fonctions Java distinctes. AssistantPane et le package assistant.rag n'ont aucun accès à une écriture ClientService/ServerEngine/PostgreSQL. Les sources ne peuvent déclencher d'action opérationnelle.

## Contrat vérifié dans le backend reçu

POST /api/ask reçoit question (1–2000 caractères) et region (tichy). Les régions non prises en charge renvoient HTTP 400; une saisie invalide peut produire 422; l'indisponibilité recherche/génération produit 503. Aucun streaming ou endpoint d'annulation serveur n'existe.

| Champ de réponse | Traitement Java |
|---|---|
| answer | Texte obligatoire affiché en lecture seule. |
| sources | Liste obligatoire, conservée et affichée dans un panneau déroulant. |
| retrieval_method | Métadonnée de recherche conservée. |
| requested_fiche | Présent mais nullable; affiché s'il est renseigné. |
| review_status | Statut brut conservé; avertissement de vérification toujours visible. |
| answer_method | Distingue extraction d'en-têtes, génération provisoire et absence de preuve. |
| citation_refs | Liste de références; chaque référence doit correspondre à une source transmise. |
| citation_status | Explique si les citations sont absentes, extraites d'un en-tête ou seulement issues des passages retrouvés. |

Chaque source peut fournir ref, score numérique ou null, kind, section, excerpt, review_status et retrieval. Les métadonnées absentes restent « Non fourni », sans invention de titre, de page ou d'autorité. Le score n'est pas un pourcentage de confiance. Une référence DOCX TICHY-B…-S… identifie un bloc/segment et non une page.

Le client rejette le JSON invalide, les champs racine manquants, les types incorrects, les citations absentes des sources et les réponses générées sans sources. L'absence explicite d'information (no_retrieved_evidence + citation_status=none + sources vides) est affichée sans réponse de remplacement. L'API actuelle n'établit pas d'approbation officielle d'un document.

GET /health conserve le contrat existant : ready et services.ollama/qdrant. Sa portée est limitée à l'accès aux services et à la collection; la présence du modèle, la complétude de l'index et la qualité des documents restent à vérifier séparément.

## Réseau, erreurs et session

HttpRagClient utilise JDK HttpClient asynchrone et Gson 2.11.0 déjà présent. Les validations et la désérialisation HTTP sont exécutées hors du thread JavaFX. AssistantPane applique les résultats via Platform.runLater. Aucun get()/join() de future ne se trouve dans l'interface.

Délais par défaut : connexion 3 s, question 600 s, santé 20 s. Les valeurs sont configurables via propriétés JVM, environnement ou ai.properties. Les requêtes répétées pendant un envoi sont désactivées. L'annulation libère le poste, annule le transport client et ignore les résultats tardifs; elle ne garantit pas l'arrêt de l'inférence serveur. Il n'y a aucune nouvelle tentative POST automatique.

L'historique reste en mémoire pour une session de module et survit à un changement de page. Seules la question courante et la région sont envoyées; aucun dossier opérationnel ni historique n'est ajouté implicitement. Une erreur conserve la question et laisse l'application utilisable. Aucune question/réponse n'est journalisée par l'adaptateur.

## Déploiement local et clients de module

RagConfig n'autorise que localhost, 127.0.0.1 et ::1. Les identifiants dans l'URL, chemins, requêtes et fragments sont refusés; les redirections HTTP sont désactivées. Le Compose reçu garde API/Ollama/Qdrant sur localhost. Aucune identité LAN de démonstration n'est réutilisée comme authentification IA. Le service ORSEC partagé reste distinct; chaque client module ne peut appeler qu'un backend RAG local sur la même machine.

La marche à suivre locale figure dans ../RAG_INTEGRATION_GUIDE.md. Les essais exécutés et non exécutés sont dans ../RAG_INTEGRATION_TEST_REPORT.md. Les capacités matérielles et les protections nécessaires avant d'autoriser une API RAG distante sont détaillées dans PC07_RAG_DEPLOYMENT.md (document conservé sous son ancien nom de fichier).

L'accès distant reste désactivé tant que ces protections et les tests multi-clients n'ont pas été réalisés. Le backend, ses modèles, embeddings, collections, volumes et algorithmes n'ont pas été modifiés pour cette intégration.
