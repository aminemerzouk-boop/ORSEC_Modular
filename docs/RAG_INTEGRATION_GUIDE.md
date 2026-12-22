# Démarrer et utiliser l'assistant IA local ORSEC

Extraire le ZIP dans un nouveau dossier pour éviter de conserver d'anciennes classes compilées. Garder l'installation Docker et ses données persistantes existantes; aucun déplacement ou effacement de ces données n'est nécessaire.

## 1. Préparer les services existants

Le code ne contient pas les images Docker, les modèles Ollama, les documents d'origine ou le volume Qdrant déjà indexé. Utiliser l'installation existante. Aucun lancement Java ne crée de volume, n'installe de modèle ou ne réindexe de document.

Depuis **orsec-ai/**, vérifier les volumes et la configuration sans les modifier :

```sh
docker volume inspect orsec-ai-models orsec-ai-vectors
docker compose -f compose.yaml -f compose.rag.yaml config --quiet
```

Si un volume manque, arrêter ici et restaurer l'installation existante avec la procédure adaptée. Ne pas démarrer une nouvelle base vide pour remplacer l'index attendu. Les images locales attendues par compose.yaml sont orsec-ollama:0.33.3 et qdrant/qdrant:v1.20.3, avec pull_policy=never.

Lorsque les volumes/images existants ont été vérifiés, démarrer leurs services :

```sh
docker compose -f compose.yaml -f compose.rag.yaml up -d ollama qdrant
docker compose -f compose.yaml -f compose.rag.yaml exec -T ollama ollama list
```

Les noms configurés restent **llama3.2:latest**, **qwen3-embedding:0.6b** et **orsec_tichy_dev_v3**. Qwen3 est ici le modèle d'embeddings existant, pas un second chatbot. Ne pas changer les dimensions, collections, documents ou modèles pour contourner une erreur de connexion.

L'image API orsec-rag-api:dev doit déjà exister pour un démarrage entièrement hors ligne. Sa construction initiale, lorsque les dépendances sont disponibles, utilise :

```sh
docker compose -f compose.yaml -f compose.rag.yaml build api
```

Puis démarrer seulement l'API, sans recréer ses dépendances :

```sh
docker compose -f compose.yaml -f compose.rag.yaml up -d --no-build --no-deps api
```

Le montage existant documents/approved doit correspondre à votre installation documentaire. Les textes originaux ne sont pas fournis dans l'archive. Un dossier nommé approved ne constitue pas une validation officielle. Ne pas lancer ingest.py ou les commandes de test synthétique pour une simple vérification de l'intégration.

## 2. Vérifier la disponibilité locale

```sh
curl http://127.0.0.1:8001/health
```

PowerShell :

```powershell
Invoke-RestMethod http://127.0.0.1:8001/health
```

Le JSON contient ready et services. Un résultat ready=true signifie que les contrôles actuels peuvent joindre Ollama et la collection Qdrant. Il ne prouve ni la présence du bon modèle, ni un index complet, ni la qualité ou l'approbation des documents. Un modèle manquant peut donc encore provoquer HTTP 503 lors d'une question.

Pour vérifier une vraie question en dehors de JavaFX, depuis PowerShell :

```powershell
$body = @{ question = 'Quelles sont les responsabilités du plan ORSEC ?'; region = 'tichy' } | ConvertTo-Json
Invoke-RestMethod -Uri http://127.0.0.1:8001/api/ask -Method Post -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($body)) -TimeoutSec 600
```

## 3. Configurer ORSEC

Compose publie FastAPI sur `127.0.0.1:8001` par défaut, vers le port interne `8000` (`ORSEC_API_PORT` permet de changer le port hôte). L'URL de l'application Java doit utiliser le port hôte correspondant.

Dans **orsec-desktop/**, copier ai.properties.example vers ai.properties si les valeurs par défaut doivent être modifiées :

```properties
api.url=http://127.0.0.1:8001
region=tichy
connect.timeout.seconds=3
request.timeout.seconds=600
health.timeout.seconds=20
```

| Réglage | Propriété JVM prioritaire | Variable d'environnement |
|---|---|---|
| URL racine | orsec.ai.rag.url | ORSEC_AI_RAG_URL |
| Région | orsec.ai.rag.region | ORSEC_AI_REGION |
| Délai connexion | orsec.ai.rag.connectTimeoutSeconds | ORSEC_AI_CONNECT_TIMEOUT_SECONDS |
| Délai question | orsec.ai.rag.requestTimeoutSeconds | ORSEC_AI_REQUEST_TIMEOUT_SECONDS |
| Délai santé | orsec.ai.rag.healthTimeoutSeconds | ORSEC_AI_HEALTH_TIMEOUT_SECONDS |

Ordre de priorité : propriété JVM → environnement → ai.properties → valeur par défaut. Le fichier peut être choisi avec -Dorsec.ai.config=/chemin/ai.properties. Les valeurs de fichier/environnement sont en secondes entières positives, jusqu'à 3600. L'URL doit être une racine, sans /api/ask, identifiants, requête ou fragment. Seuls localhost, 127.0.0.1 et ::1 sont autorisés. Les redirections HTTP sont refusées.

Le délai question de dix minutes tient compte des appels successifs de recherche, embeddings et génération sur matériel local. Il s'agit d'une limite configurable, pas d'une garantie de réponse dans ce délai. Annuler une requête côté Java ne garantit pas l'arrêt du calcul côté modèle.

## 4. Lancer et utiliser l'application

Démarrer le service ORSEC partagé et ouvrir un client depuis un lanceur de module, conformément à [`orsec-desktop/README.md`](../orsec-desktop/README.md). Sous Windows, `orsec-desktop/START-ORSEC.bat` lance le mode normal et `orsec-desktop/START-ORSEC-SIMULATION.bat` le mode isolé; les lanceurs de module sont regroupés sous `orsec-desktop/windows/RUN-<MODULE>.bat`. Sous Linux, utiliser `START-ORSEC-SERVICE-LINUX.sh` puis `RUN-LINUX.sh <module-slug>`. Le backend IA reste un service local distinct du service ORSEC; ses URL autorisées sont en boucle locale sur l'ordinateur qui exécute le client Java. Pour reconstruire, utiliser les scripts Maven existants. Si l'environnement Linux n'a pas encore ses dépendances natives, exécuter `BUILD-MAVEN-LINUX.sh` avec le cache Maven approprié.

1. Se connecter à un compte affecté au module voulu, puis ouvrir **Assistant IA**. L'onglet **RAG documentaire** est sélectionné.
2. Consulter le statut; **Vérifier la connexion** relance GET /health.
3. Écrire une question documentaire de 1 à 2000 caractères et cliquer sur **Envoyer**.
4. Attendre la réponse; la fenêtre et les autres fonctions restent utilisables. **Annuler** libère l'interface et ignore une réponse tardive.
5. Ouvrir **Sources documentaires retrouvées** pour lire référence, section, extrait et statut transmis. Le score de récupération n'est pas un taux de confiance. Les références DOCX par bloc ne sont pas des numéros de page.
6. Pour les données opérationnelles, revenir aux onglets **Questions**, **Simulation**, **Missions et moyens** ou **Rechercher dans le plan**. Ces fonctions locales sont conservées.

### Générer un scénario JSON fictif

Dans **Assistant IA → Simulation**, cliquez d’abord sur **Préparer l’IA avec des exemples**. Le bureau valide tous les fichiers `.json` trouvés dans `orsec-desktop/scenario-examples/` (y compris ceux que vous ajoutez) avec le parseur strict `SimulationScenario`; les fichiers invalides sont ignorés et signalés. Décrivez ensuite l'exercice (1–2000 caractères), lancez **Générer un scénario JSON**, puis relisez l'aperçu. La route distincte `POST /api/scenario/generate` utilise le modèle Ollama local sans interroger Qdrant; elle reçoit la demande, un modèle de départ de scénario et les JSON d’exemples validés, utilisés uniquement comme contexte de génération — il ne s’agit pas de fine-tuning. Aucun état, dossier, stock, mission ou décision ORSEC n'est transmis. Les réponses du modèle sont non vérifiées : `SimulationScenario.parse` applique la validation stricte de la version 1 et l'action **Enregistrer en JSON…** reste désactivée si le JSON ne respecte pas le contrat. L'enregistrement ne démarre pas de session et ne crée aucune donnée opérationnelle. Pour l'utiliser, ouvrez ensuite la page dédiée **Simulation → Importer un scénario JSON**; le service DEMO revalide encore le fichier avant de publier l'exercice. Le modèle n'est pas une source de procédures officielles : relisez, corrigez et faites valider les informations fictives avant l'exercice.

L'historique documentaire est en mémoire pour la session du module et survit à un changement de page. Il est effacé à l'ouverture d'une nouvelle session ou à la fermeture. Il n'est pas écrit sur disque; seule la question courante et la région sont envoyées à `/api/ask`. Le RAG ne reçoit pas implicitement les dossiers, missions, stocks ou décisions ORSEC. La génération transmet séparément son prompt, son modèle de départ et la liste des fichiers JSON d’exemples validés par `SimulationScenario` à `/api/scenario/generate`.

## 5. Erreurs et limites

| Situation | Comportement |
|---|---|
| Docker/API arrêté | Message API inaccessible; ORSEC continue à fonctionner; question conservée. |
| Ollama/Qdrant non prêts ou modèle absent | Statut de santé dégradé ou erreur HTTP 503; aucune réponse locale/générée de remplacement pour le RAG. |
| Aucun document trouvé / index vide | Réponse de non-disponibilité d'information, sans références inventées. |
| Génération IA de scénario invalide / service local arrêté | Aucun fichier n'est enregistré; vérifiez le modèle Ollama, réduisez la demande si nécessaire et relancez. Le RAG documentaire reste indépendant. |
| Réponse trop lente | Délai explicite; saisie réutilisable; pas de nouvelle tentative automatique coûteuse. |
| JSON incorrect ou mauvais backend | Réponse invalide signalée; aucune réponse provenant d'un ancien contrat n'est affichée. |
| URL distante ou configuration invalide | Fonction documentaire désactivée avec message; le démarrage et les autres fonctions restent disponibles. |

Le backend actuel accepte seulement tichy; Sétif reste un chantier OCR distinct. Les réponses et sources sont provisoires; même un en-tête correctement extrait ne rend pas son document officiellement approuvé. L'assistant documentaire n'a aucune commande de création de mission, de modification de dossier ou d'approbation de plan.

Les résultats réellement vérifiés et les tests réels restant à exécuter sont dans RAG_INTEGRATION_TEST_REPORT.md. L'accès LAN à l'API RAG reste désactivé; lire architecture/AI_INTEGRATION_PLAN.md avant toute évolution de déploiement.
