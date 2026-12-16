# Rapport du jalon — intégration du RAG Llama dans ORSEC

## Résultat livré

La navigation **Assistant IA** ouvre un onglet **RAG documentaire** connecté au véritable contrat FastAPI `/api/ask`. Le client conserve réponse, références, sections, extraits et statuts de vérification. La fenêtre reste utilisable pendant les appels, et les outils locaux de questions, calculs, plans et simulations sont conservés. Le backend Python expérimental supprimé n'est pas restauré.

L'implémentation est vérifiée avec un serveur HTTP simulant le contrat réel. Une inférence Llama réelle n'a pas pu être exécutée ici, faute de Docker, modèles, documents et index disponibles. Ce rapport ne certifie donc pas encore la chaîne réelle modèle/index ni le déploiement PC07.

## Carte des dépendances de l'intégration

DesktopApp (navigation et session de rôle) → TichyAssistantPane (onglets conservés) → AssistantPane (interface documentaire) → DocumentAssistant / OrsecAiClient → HttpRagClient + RagConfig + DTO → FastAPI `/api/ask` et `/health` → implémentation existante de recherche, Ollama et Qdrant.

Le package HTTP utilise JDK HttpClient et Gson 2.11.0 déjà présent. Aucun POM, dépendance, schéma, protocole opérationnel, identifiant de record, modèle, embedding, collection ou algorithme RAG n'a été changé. Le client documentaire n'a pas accès aux écritures opérationnelles Java/PostgreSQL.

## Changements ciblés

| Élément | Changement |
|---|---|
| OrsecAiClient | Nom et ancienne méthode texte conservés; délégation uniquement au RAG; nouvelle interface typée et santé |
| assistant.rag | Client HTTP asynchrone, configuration, réponse/source/santé typées et erreurs maîtrisées |
| AssistantPane | Question, historique de session en mémoire, attente, annulation, santé, réponse, sources et avertissements |
| TichyAssistantPane | Ajout d'un onglet RAG chargé à sa sélection; onglets déterministes inchangés |
| DesktopApp | Ouverture de l'onglet documentaire; historique partagé entre pages, remis à zéro à la nouvelle session de rôle; ancienne route expérimentale retirée |
| Ancien transport/test | LegacyChatClient et LegacyChatCompatibilityTest retirés; aucun backend supprimé n'est recréé |
| Configuration | ai.properties.example, priorités JVM/environnement/fichier; URL locale, région et délais configurables |
| Tests | Deux suites Java RAG, vérification de la navigation des sept rôles, conservation du test de façade compatible |
| Documentation | Guides de lancement, contrat réel, index/navigation et exigences PC07/LAN actualisés |

Le backend Python ne nécessite aucun changement. Le code, les fichiers Docker, le Compose, les données OCR et les tests Python reçus sont byte-identiques; seuls ses documents d'orientation README/AGENTS sont actualisés. Les scripts de lancement existants ne référencent pas le backend supprimé et restent inchangés.

## Comportement et provenance

Les appels réseau et la lecture JSON s'exécutent sans attente bloquante du thread JavaFX. Les commandes sont réactivées après erreur/délai/annulation; la question est conservée en cas d'échec. Aucun POST n'est réessayé automatiquement. Les réponses tardives annulées ne remplacent pas l'historique. L'annulation côté Java ne garantit pas l'arrêt du calcul serveur.

Les données de source viennent du JSON du backend; aucune référence, page ou approbation officielle n'est inventée. Le score reste un score de récupération. Une réponse sans preuve doit utiliser le contrat explicite no_retrieved_evidence; un JSON incohérent ou une citation absente des sources est rejeté. Les questions/réponses ne sont pas journalisées par l'adaptateur. Aucun historique ni dossier opérationnel n'est ajouté implicitement à la requête.

GET /health indique l'accès aux services selon les contrôles existants; il ne certifie pas le modèle, l'index ou les documents. Une API joignable peut encore renvoyer 503 lorsqu'un modèle ou la recherche est indisponible. L'application traite ce cas sans générer une réponse de remplacement.

## Statut de vérification

| Statut | Périmètre |
|---|---|
| Implémenté et vérifié | Compilation propre, contrat HTTP simulé (46 contrôles), interface JavaFX réelle avec HTTP simulé (43 contrôles), sept navigations de rôle, sept démarrages Linux headless, tests locaux ORSEC et 15 tests Python |
| Implémenté mais non vérifié de bout en bout réel | Réponse du vrai Llama utilisant les modèles/documents/vecteurs de l'installation; exécution native Windows |
| Tâches restantes | Restaurer/vérifier les dépendances externes existantes, faire une vraie question avec sources dans ORSEC, mesurer le matériel PC07, sécuriser et tester le déploiement distant avant de l'activer |

La suite finale comprend **20 suites Java réussies**, deux échecs UI identiques à la référence et un test PostgreSQL non exécuté. Détails et preuves : RAG_INTEGRATION_TEST_REPORT.md et validation-rag-integration/. Les deux échecs existants ne sont pas masqués par la compilation réussie.

## Déploiement

Le Compose conserve les publications localhost d'origine. Java refuse les hôtes distants et redirections; aucune clé de démonstration ORSEC n'est réutilisée comme authentification RAG. Ni Ollama ni Qdrant n'est exposé aux autres postes. Aucun volume n'est effacé, créé pour remplacer les données attendues, restauré ou réindexé automatiquement.

Guide court : RAG_INTEGRATION_GUIDE.md. Exigences d'identité, autorisation, TLS, réseau et capacité matérielle : architecture/PC07_RAG_DEPLOYMENT.md. Le LAN reste désactivé dans cette livraison.

## Archive et traçabilité

Entrée préservée : ORSEC_Modular.rar, 97595815 octets, SHA-256 `f433858b8d7d675bd39c29e0498df23977288cf33cad73d54d40fc67439b5d71`. Les fichiers source/configuration/documentation touchés sont listés dans RAG_INTEGRATION_CHANGES.csv avec leurs SHA-256 avant/après.

Le ZIP conserve le même dossier racine ORSEC_Modular et la même organisation des deux applications. Il contient les bibliothèques Windows reçues, les ressources et des classes fraîchement compilées dans orsec-desktop/build/classes pour les lanceurs existants. Les anciennes sorties Maven target sont remplacées par cette sortie de lancement récente et restent régénérables par Maven. Les dépendances Linux utilisées pour les essais, Monocle, les outils locaux et grandes captures/journaux de test ne sont pas empaquetés. Utiliser le script Maven Linux existant pour préparer cet environnement.

Aucun modèle Ollama, document d'origine ou volume Qdrant manquant n'est fabriqué dans l'archive. Le paquet inclut l'intégration et ses instructions; les données/runtime externes doivent provenir de l'installation existante.
