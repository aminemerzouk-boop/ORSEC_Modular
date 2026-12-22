# Runbook de déploiement ORSEC — Université de Béjaïa

> **Statut : guide de déploiement, pas procès-verbal d’installation.** Les Dockerfile/Compose du service ORSEC et du client Linux, ainsi que l’outil interactif Java de bootstrap headless, sont maintenant présents. Rien n’a été compilé ni construit/exécuté ici : Docker, Java et Maven ne sont pas installés dans cet environnement. Aucune installation sur le serveur universitaire ni validation réseau n’a été réalisée. Remplacer les éléments entre `<…>` uniquement après confirmation de l’infrastructure.

## 1. Décision d’architecture avant toute installation

ORSEC n’est pas un site web. Le projet comprend :

1. **Un service ORSEC partagé, sans interface graphique**, lancé sur une machine désignée. Il conserve l’état partagé et fournit une API **HTTPS sur TCP 4178**.
2. **Des clients JavaFX**, installés et lancés sur les postes des utilisateurs. Chaque client se connecte au service partagé avec un compte personnel et épingle son certificat TLS après vérification indépendante.
3. **Une IA locale facultative**. Le code Java accepte uniquement une URL de boucle locale. Avec la configuration fournie, l’API IA doit donc tourner sur **la même machine que le client JavaFX qui l’utilise**. Elle n’est pas un service IA central accessible aux autres postes.

Il est possible de tester le service ORSEC central et les clients JavaFX depuis plusieurs postes sans l’IA. ORSEC reste utilisable si l’API IA est absente. Pour l’instant, ne pas publier l’API IA sur le réseau universitaire et ne pas la configurer avec l’adresse du serveur. Le RAG, la génération de scénarios et l’analyse/aide à la rédaction du Secrétariat général sont tous concernés par cette limite.

Le lien `http://41.111.207.117:XXXX` de l’email de cours et les ports des équipes 01/02 sont des exemples de leurs plateformes web, **pas des paramètres ORSEC**. ORSEC n’offre pas d’interface web à cette adresse. Son transport partagé est HTTPS; ne pas remplacer ce protocole par HTTP.

### Ports et adresses présents dans le code

| Composant | Valeur actuelle | Exposition attendue |
|---|---|---|
| Service ORSEC | **TCP 4178, HTTPS**, fixe dans le serveur et les clients | Depuis les postes autorisés seulement, après accord et règle de pare-feu universitaire. Le serveur écoute sur `0.0.0.0`. |
| Découverte ORSEC | **UDP 4179**, diffusion locale | Facultative. N’ouvrir que si l’infrastructure autorise la découverte; la saisie manuelle du nom/IP du serveur est le repli prévu. La diffusion ne traverse généralement pas les VLAN. |
| API RAG / génération / rédaction IA | Hôte `127.0.0.1:8001` par défaut; port conteneur 8000 | Boucle locale uniquement. API sans authentification. |
| Ollama | Hôte `127.0.0.1:11434` par défaut | Boucle locale uniquement. |
| Qdrant | Hôte `127.0.0.1:6333` par défaut | Boucle locale uniquement. |
| PostgreSQL | Facultatif; exemple local `127.0.0.1:5432` | Non requis avec la configuration par défaut. Ne pas l’ouvrir au réseau pour ce déploiement. |

Les ports des équipes 01 (5173, 8080, 3306, 8000) et 02 (8090, 8091, 8004, 5433, 11434), ainsi que leur adresse IP et leurs comptes, ne sont ni réservés ni réutilisables pour ORSEC. Sur un serveur partagé, tout port doit être vérifié et attribué par l’infrastructure.

> **Point bloquant si un autre port est attribué :** `4178` est codé en dur dans `OrsecServerMain`, `ClientService`, l’interface de connexion et la découverte. Changer uniquement le port d’écoute, ou demander aux utilisateurs de saisir le `XXXX` d’une autre équipe, ne fonctionnera pas. Obtenir une exposition compatible sur TCP 4178, ou planifier une modification/test coordonnés du serveur, des clients et de la découverte avant le déploiement. Ne pas improviser un proxy HTTP devant ce protocole.

## 2. Valeurs à confirmer avec l’infrastructure

Ne pas commencer l’installation tant que les points applicables n’ont pas de réponse écrite :

| Sujet | Valeur à faire confirmer |
|---|---|
| Serveur | Nom DNS/IP stable, réseau/VLAN, compte nominatif de déploiement, accès SSH, responsable d’exploitation et fenêtre de maintenance. Ne pas reprendre le compte partagé d’une autre équipe. |
| Accès ORSEC | TCP 4178 disponible et autorisé depuis les sous-réseaux des postes ORSEC; port externe/entrée autorisé; politique TLS; si 4178 est impossible, décision de faire évoluer et retester le port dans ORSEC. |
| Découverte | UDP 4179 autorisé ou désactivé par filtrage. La connexion manuelle reste possible sans ce port. |
| Données | Répertoire persistant réservé au compte de service, quota disque, politique de sauvegarde/restauration et durée de conservation. Le profil actif dépend du `user.home` du compte Linux qui lance Java. |
| Plateformes clientes | Systèmes Linux/Windows retenus, mode de distribution du client, accès JavaFX/affichage et responsable des mises à jour. Les scripts Linux actuels ne créent pas un installateur graphique. |
| IA | La machine/le poste qui exécutera localement l’IA, ressources CPU/RAM/disque/GPU, images Docker et volumes autorisés, provenance des documents et modèles, et règles de traitement des données de plan. Les modèles, volumes vectoriels et documents attendus ne sont pas fournis avec le code. |
| Docker | Version/Compose disponibles, images autorisées, stockage persistant, accès éventuel au GPU, et périmètre exact attendu par l’enseignant : service ORSEC sans GUI, services IA, clients JavaFX, ou combinaison. |
| Base | Confirmer si le stockage fichier par défaut suffit. PostgreSQL est une option, pas une dépendance obligatoire; si retenu, fournir une base, un compte à privilèges minimaux, sauvegardes et paramètres TLS selon la politique universitaire. |
| Données et sécurité | Autorisation d’utiliser des plans/documents réels dans un modèle local, classification des données, contacts de réponse aux incidents et procédure d’approbation de la première empreinte TLS. |

### Inventaire en lecture seule, après accord de l’administrateur

Sur la machine cible, relever les versions, les ressources et les ports occupés avant d’installer quoi que ce soit. Ne pas arrêter un processus qui ne vous appartient pas.

```sh
id
hostname -f
java -version
mvn -version
keytool -help >/dev/null
df -h "$HOME"
free -h
ss -lntup
```

Pour l’option Docker, relever aussi `docker version`, `docker compose version` et l’inventaire existant avec l’administrateur. Sur une machine partagée, ne pas faire de mise à niveau système, `docker system prune`, installation globale ou changement de pare-feu sans son approbation.

## 3. Préparer une version reproductible

1. Choisir avec l’équipe un commit/tag approuvé et consigner son identifiant, la date, les personnes responsables et la procédure de retour arrière. Construire cette même version pour le serveur et les clients; ne pas déployer des répertoires `target` ou données de développement issus d’une autre machine.
2. Le projet demande **JDK 21 recommandé (Java 17 minimum)** et Maven. Le service TLS utilise `keytool` à son premier démarrage; vérifier sa présence dans le runtime prévu. Les clients JavaFX nécessitent un poste avec environnement graphique.
3. Construire depuis un clone/répertoire de release dédié, sur Linux pour la distribution Linux :

```sh
cd /opt/orsec/current/orsec-desktop
java -version
mvn -version
./BUILD-MAVEN-LINUX.sh
```

`BUILD-MAVEN-LINUX.sh` exécute `mvn -q package`, copie les dépendances Maven Linux dans `lib/linux/`, puis rassemble les classes et ressources du service et des 14 modules dans `build/classes/`. Le script `RUN-LINUX.sh` peut lancer une construction implicite si les classes manquent; en exploitation, construire et tester la release avant de démarrer le service, plutôt que de compiler pendant une fenêtre de maintenance.

Dans un environnement de préproduction isolé, sans ORSEC concurrent sur TCP 4178/UDP 4179, exécuter au minimum les contrôles de fumée du dépôt :

```sh
python3 scripts/run-tests.py CoreSmokeTest InfrastructureCompatibilityTest
```

La commande Maven de packaging seule n’exécute pas toutes les suites historiques à méthodes `main`. Ne pas lancer des suites utilisant ces ports sur le serveur partagé pendant qu’un service ORSEC est actif.

## 4. Installer le service ORSEC partagé

### Données et mode

Le mode normal utilise par défaut le profil `~/.orsec-sprint3-v31/`; le service y crée notamment `server/state.bin`, l’identité TLS, les comptes, l’audit et les médias. La valeur `~` doit correspondre au compte Linux persistant qui exécute le service. Créer/faire créer un compte dédié (par exemple `orsec`) et vérifier son répertoire personnel; ne pas lancer le service avec `sudo` en utilisateur `root`.

Sans `database.properties` ou configuration PostgreSQL, le service conserve son état dans le fichier binaire local. Ce choix n’exige ni MySQL ni PostgreSQL. Le dossier entier du profil doit rester persistant et sauvegardé. Si un profil existe déjà, sauvegarder et vérifier son propriétaire avant toute mise à jour; ne pas le réinitialiser.

**Pour un déploiement universitaire normal, ne pas ajouter `--demo` ou `--presentation`.** Ces modes utilisent des profils de données séparés et ne sont pas des comptes ou jeux de données de production. Pour l’option PostgreSQL, suivre [`DATABASE_INTEGRATION.md`](DATABASE_INTEGRATION.md); `database.properties` reste uniquement sur l’hôte du service, hors Git et avec accès restreint. N’exécuter l’initialisation que sur une base confirmée vide, une seule fois.

### Démarrage Docker du service partagé

Le Dockerfile `orsec-desktop/Dockerfile` compile le projet avec Maven/JDK 21, puis produit une image Java non privilégiée avec `keytool` et le classpath Linux. `compose.yaml` publie **TCP 4178 seulement** et stocke le profil normal dans un volume nommé persistant. Par défaut, l’écoute côté hôte est limitée à `127.0.0.1`; cela permet un essai local mais ne rend pas le service accessible aux autres postes.

Depuis `orsec-desktop/`, vérifier la configuration puis démarrer le service localement :

```sh
docker compose -p orsec-bejaia config --quiet
docker compose -p orsec-bejaia up --build -d
docker compose -p orsec-bejaia ps
docker compose -p orsec-bejaia logs -f orsec-service
```

Pour le réseau campus, définir `ORSEC_BIND_ADDRESS` avec l’adresse d’interface **attribuée à ce serveur** par l’infrastructure et ajouter `compose.campus.yaml`. Cet override conserve la liaison de boucle locale (utile au tunnel/bootstrap) et ajoute TCP 4178 sur l’interface campus précise :

```sh
export ORSEC_BIND_ADDRESS="<IP attribuée au serveur>"
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml config --quiet
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml up --build -d
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml ps
```

Ne pas recopier une adresse d’équipe, ne pas changer le port hôte 4178 et ne pas utiliser `0.0.0.0` sans autorisation explicite. Le pare-feu doit limiter TCP 4178 aux sous-réseaux ORSEC. Conserver les mêmes options `-p` et `-f` pour les opérations suivantes. Le Compose ne publie pas UDP 4179 : la saisie manuelle du serveur est le mode prévu dans cette configuration Docker.

Conserver le même identifiant de projet `-p orsec-bejaia` pour chaque opération. Le profil est monté sous `/var/lib/orsec` dans le conteneur; l’image fixe `user.home` à cet emplacement et crée `~/.orsec-sprint3-v31` dedans. Le volume nommé du projet conserve l’état, les comptes, l’audit, les médias et l’identité TLS lors d’un `restart`, `down` puis `up` ou d’une mise à jour de l’image. La vérification Docker locale appelle le seul endpoint public `/api/health` avec un certificat local auto-signé; elle ne remplace pas l’épinglage de certificat par les clients.

Commandes d’exploitation, après accord et sauvegarde :

```sh
# Déploiement limité à la boucle locale
docker compose -p orsec-bejaia ps
docker compose -p orsec-bejaia logs -f orsec-service
docker compose -p orsec-bejaia restart orsec-service
docker compose -p orsec-bejaia down

# Déploiement campus : ajouter ces options et ORSEC_BIND_ADDRESS à chaque commande
export ORSEC_BIND_ADDRESS="<IP attribuée au serveur>"
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml ps
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml logs -f orsec-service
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml restart orsec-service
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml down
```

`down` sans `-v` garde les données. **Ne jamais utiliser `down -v` pour une mise à jour ou un redémarrage.** Pour la première connexion, utiliser la console de logs pour obtenir l’empreinte TLS affichée au démarrage, puis suivre la procédure de création du premier administrateur ci-dessous.

Pour une sauvegarde cohérente du volume Docker, prévoir une fenêtre de maintenance, un emplacement hors release approuvé et assez d’espace. Le conteneur inclut `tar`; l’archive contient comptes, données, médias et secrets TLS : la chiffrer/protéger selon la politique universitaire. Exemple en mode loopback :

```sh
set -eu
set -C
umask 077
mkdir -m 700 -p "$HOME/orsec-backups"
chmod 700 "$HOME/orsec-backups"
backup="$HOME/orsec-backups/orsec-bejaia-$(date +%Y%m%dT%H%M%S).tar.gz"
docker compose -p orsec-bejaia stop orsec-service
trap 'docker compose -p orsec-bejaia start orsec-service' EXIT
docker compose -p orsec-bejaia run --rm --no-deps -T --entrypoint /bin/sh orsec-service \
  -c 'exec tar --numeric-owner -czf - -C /var/lib/orsec .' > "$backup"
gzip -t "$backup"
tar -tzf "$backup" >/dev/null
docker compose -p orsec-bejaia start orsec-service
trap - EXIT
```

Pour une installation campus, ajouter `-f compose.yaml -f compose.campus.yaml` et exporter `ORSEC_BIND_ADDRESS` dans chacune des commandes Compose. Vérifier l’archive avant de remettre le service à disposition; le `trap` tente de redémarrer le service même si la sauvegarde échoue. Tester la restauration sur un volume et une machine isolés, jamais sur le volume actif par simple extraction.

### Démarrage supervisé natif (alternative sans Docker)

Le démarrage direct est utile pour un essai en présence de l’opérateur :

```sh
cd /opt/orsec/current/orsec-desktop
./START-ORSEC-SERVICE-LINUX.sh
```

Le mode normal est le mode par défaut. Au premier lancement, le programme génère l’identité TLS si elle n’existe pas, puis affiche l’empreinte SHA-256 et annonce HTTPS sur 4178. Conserver cette empreinte par un canal de gestion approuvé; les utilisateurs doivent la comparer par un canal distinct avant de l’épingler. Le certificat et son secret se trouvent dans le profil `server/tls/`; ne pas supprimer, régénérer ou publier ces fichiers. Les clients bloquent une empreinte modifiée jusqu’à vérification explicite.

Pour une exploitation persistante, demander à l’infrastructure d’installer `/etc/systemd/system/orsec-service.service` et de superviser le service (le chemin `current` ci-dessous doit désigner la release validée). Exemple à adapter et approuver avec l’administrateur :

```ini
[Unit]
Description=ORSEC shared service
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=orsec
Group=orsec
WorkingDirectory=/opt/orsec/current/orsec-desktop
Environment=HOME=/var/lib/orsec
UMask=0077
ExecStart=/opt/orsec/current/orsec-desktop/START-ORSEC-SERVICE-LINUX.sh
Restart=on-failure
RestartSec=5

[Install]
WantedBy=multi-user.target
```

Avant activation, vérifier que l’entrée système du compte `orsec` a bien `/var/lib/orsec` comme répertoire personnel (Java utilise `user.home`, pas seulement la variable `HOME`), que ce dossier est persistant et accessible en écriture uniquement au service, et que la release est lisible. Après installation par l’administrateur :

```sh
sudo systemctl daemon-reload
sudo systemctl enable --now orsec-service
sudo systemctl status orsec-service --no-pager
sudo journalctl -u orsec-service -f
```

Redémarrage contrôlé après annonce aux utilisateurs et sauvegarde :

```sh
sudo systemctl restart orsec-service
sudo systemctl status orsec-service --no-pager
sudo journalctl -u orsec-service -n 100 --no-pager
```

N’utiliser ces commandes que si l’unité vous appartient ou si l’administrateur vous a explicitement délégué cette action. Si `systemd` n’est pas disponible, demander le mécanisme de supervision retenu; ne pas laisser un terminal SSH ouvert ou lancer `nohup` comme dispositif d’exploitation.

### Création du premier administrateur

Un serveur vide **n’a pas de mot de passe par défaut**. Le premier compte administrateur ne peut être créé que par une requête dont le service reçoit l’adresse source loopback. Le client JavaFX refuse lui aussi de lancer ce bootstrap depuis une adresse distante.

- **Service Docker :** depuis le même répertoire `orsec-desktop/`, avec le même projet Compose que pour le démarrage, exécuter l’outil interactif dans le conteneur du service. Il se connecte à `127.0.0.1` dans le même espace réseau que le serveur; comparez l’empreinte présentée à une valeur obtenue par un canal approuvé distinct. Les mots de passe sont saisis sans écho, jamais passés dans les arguments :

```sh
# Déploiement local limité à la boucle locale
docker compose -p orsec-bejaia exec -it orsec-service \
  java -cp 'build/classes:core/src/main/resources:lib/linux/*:lib/shared/*' \
  dz.orsec.core.OrsecBootstrapMain

# Déploiement campus : conserver aussi les fichiers Compose et la variable d’adresse
export ORSEC_BIND_ADDRESS="<IP attribuée au serveur>"
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml \
  exec -it orsec-service java \
  -cp 'build/classes:core/src/main/resources:lib/linux/*:lib/shared/*' \
  dz.orsec.core.OrsecBootstrapMain
```

N’exécuter cette commande qu’après le premier démarrage, une fois l’identité TLS créée et son empreinte confirmée par un canal distinct. Le programme s’arrête sans envoyer de secrets si l’empreinte diffère, si le bootstrap est déjà terminé ou si aucun terminal interactif n’est disponible. N’essayez pas de créer le premier compte via le port publié de l’hôte : la traduction réseau Docker peut remplacer l’adresse source, et le service conteneurisé doit recevoir une vraie adresse loopback.

- **Service natif avec interface graphique :** sur le serveur, lancer `./RUN-LINUX.sh secretariat-general`, saisir `127.0.0.1`, comparer l’empreinte affichée à celle des journaux par un canal distinct, puis créer le compte.
- **Service natif sans interface graphique :** faire approuver un tunnel SSH temporaire par l’infrastructure. Depuis le poste d’administration, vérifier que le port local 4178 est libre, puis ouvrir un tunnel **lié à la boucle locale seulement** :

```sh
ssh -N -L 4178:127.0.0.1:4178 <compte_ssh>@<nom_ou_ip_confirme_du_serveur>
```

Dans un second terminal local, lancer `./RUN-LINUX.sh secretariat-general`, saisir `127.0.0.1` et comparer l’empreinte au journal/à la console du serveur. Ne pas ajouter `-g` ni une adresse d’écoute publique. Fermer le tunnel dès la création terminée. Cette méthode concerne le service natif; pour Docker, utiliser l’outil exécuté dans le conteneur ci-dessus. Si une méthode autorisée n’est pas disponible, demander l’aide de l’infrastructure; ne pas affaiblir le contrôle de bootstrap.

L’administrateur initial est un compte individuel de gestion, pas un compte d’équipe partagé. Dans **Secrétariat général**, créer ensuite des comptes nominatifs avec les modules nécessaires. Ne pas réutiliser de mots de passe de démonstration ou d’une autre équipe.

## 5. Installer et connecter les clients JavaFX

1. Distribuer aux postes une release Linux cohérente comprenant les classes construites, les ressources, `lib/linux/` et `lib/shared/`, ou construire sur chaque poste selon la politique choisie. Prévoir un environnement graphique et la version Java retenue. Les launchers Linux ne sont pas un service web et ne lancent pas l’IA.
2. Depuis `orsec-desktop/`, lancer uniquement le module autorisé pour l’utilisateur. Exemples :

```sh
./RUN-LINUX.sh secretariat-general
./RUN-LINUX.sh expertise-bilan
```

Les 14 slugs canoniques et leurs autres options figurent dans [`../README.md`](../README.md). Ne pas ajouter `--demo` ou `--presentation` à des clients qui doivent rejoindre le profil normal du serveur.
3. Dans l’écran de connexion, saisir le **nom DNS/IP validé par l’infrastructure**. Le port réseau côté client est 4178. À la première connexion, comparer l’empreinte TLS affichée avec celle remise par l’administrateur via un canal distinct; n’épingler qu’après comparaison. Une empreinte différente est un arrêt de sécurité, pas une invitation à cliquer automatiquement sur « remplacer ».
4. Se connecter avec le compte nominatif affecté au module. La recherche UDP est facultative; si elle ne détecte rien entre VLAN, utiliser l’adresse manuelle plutôt que d’ouvrir des ports supplémentaires.

### Client JavaFX conteneurisé sous Linux (optionnel)

`compose.client.yaml` fournit une image client Linux avec les bibliothèques natives JavaFX. Elle exige une session graphique X11/XWayland et utilise `network_mode: host` pour joindre l’ORSEC distant et, si présent sur ce même poste, le service IA local `127.0.0.1:8001`. Le conteneur monte l’autorité X11 et un répertoire privé dédié; ne pas exécuter Docker en root et ne pas utiliser `xhost +`.

Depuis un poste Linux graphique, avec `DISPLAY` et un fichier Xauthority lisible :

```sh
cd orsec-desktop
export ORSEC_UID="$(id -u)"
export ORSEC_GID="$(id -g)"
export ORSEC_XAUTHORITY="${XAUTHORITY:-$HOME/.Xauthority}"
export ORSEC_CLIENT_HOME="$HOME/.orsec-docker"
export ORSEC_MODULE=secretariat-general
mkdir -m 700 -p "$ORSEC_CLIENT_HOME"
test -r "$ORSEC_XAUTHORITY"
docker compose -p orsec-client -f compose.yaml -f compose.client.yaml --profile desktop run --rm orsec-client
```

Choisir un autre slug autorisé via `ORSEC_MODULE`. Utiliser un répertoire client persistant et dédié; ne pas partager le même profil actif entre une instance Java native et une instance Docker simultanées. Cette image X11 est une option Linux, pas un client web ni un installateur Windows/macOS. Sur ces plateformes ou sans affichage X11 autorisé, employer les lanceurs natifs.

L’application conserve aussi des caches SQLite et files hors ligne sur chaque poste. Ils ne remplacent ni la sauvegarde du service partagé ni une connexion/authentification en ligne pour ouvrir une nouvelle session.

## 6. IA : uniquement en mode local actuellement

### Ce que le dépôt fournit — et ce qu’il ne fournit pas

`orsec-ai/compose.yaml` et `compose.rag.yaml` décrivent une pile Docker **locale de développement**. L’API n’a pas d’authentification; la publication hôte est `127.0.0.1:8001` par défaut. Ollama et Qdrant sont également publiés sur la boucle locale. Le client Java vérifie explicitement que l’hôte IA est `localhost`, `127.0.0.1` ou `::1`; changer une variable d’environnement vers le serveur universitaire ne contourne pas cette protection.

`orsec-ai/Dockerfile.ollama` et `compose.yaml` construisent maintenant l’alias `orsec-ollama:0.33.3` à partir de l’image amont épinglée `ollama/ollama:0.33.3`; ce wrapper ne contient ni ne télécharge de modèle. Il faut que cette image de base soit déjà dans le moteur Docker (ou accessible depuis un registre approuvé). Qdrant reste l’image amont épinglée `qdrant/qdrant:v1.20.3` avec `pull_policy: never`, à précharger explicitement. Les volumes nommés `orsec-ai-models` / `orsec-ai-vectors`, modèles et documents sources complets ne sont pas livrés dans le dépôt. La collection attendue est `orsec_tichy_dev_v3` avec `llama3.2:latest` et `qwen3-embedding:0.6b`. Le montage `orsec-ai/documents/approved` doit être fourni et approuvé séparément. Un Compose valide ou `/health` réussi ne prouve pas que les bons modèles, documents ou une indexation complète sont présents.

**Avant d’allumer l’IA**, travailler avec le propriétaire de la machine. Depuis `orsec-ai/`, valider la configuration et construire l’API ainsi que le wrapper Ollama après avoir préchargé l’image de base. Ne pas démarrer de conteneur tant que volumes, images et données autorisées n’ont pas été vérifiés :

```sh
cd orsec-ai
docker compose -f compose.yaml -f compose.rag.yaml config --quiet
docker image inspect ollama/ollama:0.33.3 qdrant/qdrant:v1.20.3
docker compose -f compose.yaml -f compose.rag.yaml build ollama api
docker volume inspect orsec-ai-models orsec-ai-vectors
```

Si l’image de base, Qdrant, un volume ou le dossier documentaire attendu manque, arrêter et demander son préchargement/restauration et sa provenance. Ne pas improviser un nouvel index, changer de modèle/collection ou lancer une ingestion sur des données opérationnelles. Le fichier `orsec-ai/docker-compose.yml` est vide; toujours préciser `compose.yaml` et `compose.rag.yaml`.

Une fois les images, volumes et documents autorisés confirmés sur **la même machine que le client JavaFX** :

```sh
docker compose -f compose.yaml -f compose.rag.yaml up -d ollama qdrant
docker compose -f compose.yaml -f compose.rag.yaml up -d api
curl -fsS http://127.0.0.1:8001/health
```

Ne pas employer `docker compose down -v` : cela peut détruire les volumes persistants. Si un port hôte local est déjà occupé, les variables `ORSEC_API_PORT`, `ORSEC_OLLAMA_PORT` et `ORSEC_QDRANT_PORT` permettent d’en choisir d’autres après attribution/accord. Les publications doivent rester liées à `127.0.0.1`; ne pas reprendre le port ou le service d’une autre équipe. Si `ORSEC_API_PORT` change, aligner `ai.properties` sur ce port (le port API interne au conteneur reste 8000).

Par défaut, l’application lit `orsec-desktop/ai.properties` depuis son répertoire courant et utilise :

```properties
api.url=http://127.0.0.1:8001
region=tichy
connect.timeout.seconds=3
request.timeout.seconds=600
health.timeout.seconds=20
```

Le dépôt ignore `orsec-desktop/ai.properties`; ne pas le committer. Le défaut est déjà local, donc aucun changement n’est requis pour la configuration standard. La priorité de configuration est propriété JVM, variable d’environnement, fichier, puis défaut; toutes les valeurs d’hôte restent soumises à la validation locale.

**Sensibilité des requêtes :** le RAG reçoit la question et la région; la génération de scénario reçoit le prompt et des exemples validés; l’analyse/rédaction du Secrétariat général transmet explicitement un snapshot structuré du plan au modèle local. Ce dernier flux n’interroge pas Qdrant mais contient des données de plan. Exécuter ces fonctions seulement sur un poste et avec des documents autorisés. Les réponses IA sont non vérifiées et ne constituent ni une source officielle, ni un visa, ni une modification automatique du plan.

Pour partager l’IA entre postes, il faudra d’abord concevoir, implémenter et tester une API distante authentifiée, autorisée, chiffrée et limitée, avec politique documentaire et journalisation appropriées, puis adapter le client Java. À cette date, l’accès LAN IA est désactivé et non validé; **ne publier ni le port 8001, ni Ollama 11434, ni Qdrant 6333 au réseau**. Voir [`../../docs/architecture/PC07_RAG_DEPLOYMENT.md`](../../docs/architecture/PC07_RAG_DEPLOYMENT.md) et [`../../docs/RAG_INTEGRATION_GUIDE.md`](../../docs/RAG_INTEGRATION_GUIDE.md).

## 7. Vérifier depuis un autre poste

Faire ce test depuis un poste autorisé sur le réseau concerné, pas seulement depuis la machine serveur :

1. Tester la joignabilité de TCP 4178, sans identifiants :

```sh
nc -vz <nom_ou_ip_confirme_du_serveur> 4178
```

Si `nc` n’est pas installé, demander à l’infrastructure un test équivalent; ne pas installer d’outil sur le serveur partagé sans permission. Si la connexion échoue, vérifier d’abord DNS/VLAN/pare-feu et l’état du service, pas en ouvrant tous les ports.
2. Lancer un module JavaFX sur le poste, saisir le nom/IP confirmé, puis comparer l’empreinte TLS affichée à la valeur publiée par l’opérateur du service. Épingler uniquement une correspondance vérifiée.
3. Se connecter avec un compte nominatif et affecté. Vérifier l’état de synchronisation, lire un élément de test puis, dans un environnement de test convenu, faire une opération synthétique avec un deuxième client et confirmer sa synchronisation. Ne pas créer de fausses données dans un profil opérationnel.
4. Si UDP 4179 est autorisé, tester « Rechercher le service ». La découverte n’est pas un contrôle d’identité; la vérification TLS et l’authentification restent obligatoires. Si elle échoue entre sous-réseaux, conserver la connexion manuelle.
5. N’accepter comme validation réseau que l’essai réalisé depuis un poste client. Le fait que `127.0.0.1` fonctionne sur le serveur ne démontre pas l’accès campus.

Pour l’IA locale, vérifier `/health` sur `127.0.0.1` de **chaque poste qui exécute l’IA**, puis faire une vraie question depuis l’interface et contrôler les extraits/statuts retournés. La santé seule ne valide pas la présence du modèle ou la qualité/provenance de l’index.

## 8. Scénarios et contrôles demandés dans l’email de cours

À réaliser d’abord en environnement de test avec des données fictives ou autorisées, puis consigner version, participants, observations, problèmes et corrections :

- **Scénario IA :** demander un scénario fictif, examiner le JSON et les avertissements, puis le valider dans le parseur du bureau. La génération utilise le prompt, un modèle de départ et des exemples; elle ne récupère pas automatiquement le plan officiel ni les dossiers du serveur. N’importer et jouer le scénario que dans le profil de simulation isolé, après revue humaine.
- **Exercice interne :** jouer le scénario avec les membres de l’équipe; comparer les décisions et le déroulement observés aux éléments prévus et recommandations de l’IA; noter les écarts et limites du modèle.
- **Détection d’erreurs / aide rédactionnelle :** utiliser dans Secrétariat général un plan de test, une copie et le **Laboratoire IA · copies isolées**. La création de copie est réservée aux plans explicitement `template=Oui` ou `trainingOrigin=Oui`. Injecter des défauts connus (par exemple incohérence titulaire/suppléant, contact/procédure manquant), lancer l’analyse IA réelle, comparer constats attendus/observés et noter faux positifs/faux négatifs. Une suggestion IA reste un brouillon à relire; elle ne modifie pas et n’approuve pas à elle seule le plan.
- **Simulation avec les responsables :** coordonner avec les responsables compétents (chef de daïra, P/APC, Protection civile et responsables de modules), fixer date/heure et obtenir les autorisations nécessaires. Recueillir le formulaire de ressenti signé demandé par le cours, produire le graphique radar prévu (TD10), puis intégrer les retours comme améliorations du prototype.
- **Sécurité :** consigner les ports réellement ouverts, les règles de pare-feu, le contrôle d’accès, les sauvegardes, la gestion des comptes et la revue des risques. Corriger les vulnérabilités identifiées puis refaire les tests positifs et négatifs; ne pas présenter une revue documentaire comme un audit d’intrusion.

## 9. Étiquette et sécurité sur le serveur partagé

- Utiliser un compte de service et un répertoire ORSEC attribués; ne pas employer un compte partagé d’équipe ou lancer Java en root.
- Avant chaque lancement ou changement, vérifier les ports/services existants avec l’administrateur. Ne jamais tuer le processus d’une autre équipe, réutiliser son port, conteneur, volume ou base, ni redémarrer un service partagé sans accord.
- Demander les règles réseau; ouvrir seulement TCP 4178 aux postes autorisés. UDP 4179 est facultatif. Ne pas exposer les ports IA ou une base de données.
- Sauvegarder hors du répertoire de release **l’ensemble du profil normal** (état, comptes, audit, médias et identité TLS) selon la procédure convenue. Faire une sauvegarde cohérente quand le service est arrêté ou avec un mécanisme testé; effectuer un essai de restauration. Sauvegarder aussi PostgreSQL si cette option est utilisée.
- Garder les secrets et `database.properties` hors Git, des commandes historisées, des tickets publics et des journaux. Protéger le mot de passe du premier administrateur et ne pas partager de compte. Ne jamais utiliser les comptes fixes de démonstration avec des données réelles.
- Lors d’une mise à jour, conserver l’ancienne release et une sauvegarde vérifiée; prévenir les utilisateurs, arrêter uniquement `orsec-service`, déployer la release testée et redémarrer. En cas d’échec, revenir au code précédent sans supprimer/réinitialiser les données. Ne restaurer une sauvegarde de données qu’avec un plan d’incident explicite.
- L’empreinte TLS change si l’identité persistante est perdue ou remplacée. Arrêter les connexions et publier/vérifier la nouvelle empreinte par un canal indépendant avant tout réépinglage client.

## 10. Dockerisation : artefacts livrés et validation opérationnelle requise

La livraison contient maintenant une voie Docker pour les composants ORSEC Linux :

- `orsec-desktop/Dockerfile` effectue une construction multi-étape Maven/JDK 21 via `BUILD-MAVEN-LINUX.sh`, puis fournit deux cibles : `service` (serveur Java headless, non-root, runtime avec `keytool`) et `desktop` (client JavaFX avec bibliothèques natives X11).
- `orsec-desktop/compose.yaml` démarre le service, publie seulement TCP 4178 et utilise un volume nommé persistant pour le profil normal. L’adresse hôte est loopback par défaut; l’adresse campus doit être définie après accord de l’infrastructure. UDP 4179 n’est pas publié dans le mode bridge; utiliser la saisie manuelle.
- `orsec-desktop/compose.client.yaml` permet, sur un poste Linux avec X11/XWayland, de lancer un module JavaFX en conteneur. Windows/macOS restent sur les lanceurs natifs; aucun navigateur ne remplace le client.
- L’IA garde son Compose séparé sous `orsec-ai/`. `Dockerfile.ollama` construit l’alias de version depuis le runtime amont; l’image de base, Qdrant, les modèles, les documents et les volumes doivent être disponibles séparément. API/Ollama/Qdrant restent exposés sur boucle locale.

### Procédure de construction/démarrage du service

Depuis `orsec-desktop/`, sans commencer si TCP 4178 est déjà occupé ou non attribué :

```sh
# Essai local uniquement : publication liée à 127.0.0.1
docker compose -p orsec-bejaia config --quiet
docker compose -p orsec-bejaia up --build -d

# Accès campus après accord réseau : garder les deux fichiers pour toutes les opérations
export ORSEC_BIND_ADDRESS="<IP attribuée au serveur>"
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml config --quiet
docker compose -p orsec-bejaia -f compose.yaml -f compose.campus.yaml up --build -d
```

Le second fichier ajoute une liaison sur l’adresse campus approuvée, tout en gardant la liaison de boucle locale. Ne pas reprendre une adresse d’équipe, changer TCP 4178 ou utiliser `0.0.0.0`. Garder le même `-p orsec-bejaia` pour que Compose retrouve le volume existant et conserver les mêmes `-f`/`ORSEC_BIND_ADDRESS` pour les opérations ultérieures. Vérifier `ps`, le healthcheck et `logs`; valider la connexion d’un poste distant seulement après configuration du pare-feu. Au premier démarrage, conserver l’empreinte TLS des logs et utiliser le bootstrap Docker **dans le conteneur** décrit au §4; le port publié de l’hôte ne suffit pas à satisfaire le contrôle loopback.

### Conditions avant de déclarer le déploiement Docker validé

1. Construire sur une machine Docker Linux de test avec Compose v2, puis inspecter les images. En environnement sans Internet, précharger les images de base et dépendances autorisées; consigner tags/digests utilisés. Le Dockerfile n’intègre aucune donnée de compte ni de plan.
2. Vérifier les bind mounts/volumes, démarrer puis redémarrer le conteneur et confirmer la persistance de l’état, des comptes et de l’empreinte TLS. Tester une sauvegarde/restauration du volume nommé avant usage partagé.
3. Lancer un client conteneurisé depuis un poste Linux X11 autorisé; valider `DISPLAY`, Xauthority, module, épinglage TLS et connexion au service. Ne pas utiliser `xhost +`. Tester aussi une connexion depuis un poste avec client natif si Windows/macOS sont dans le périmètre.
4. Vérifier que TCP 4178 n’est exposé qu’à l’adresse/réseau autorisés. UDP 4179, les ports IA et PostgreSQL ne doivent pas apparaître comme ouverts au LAN dans la configuration par défaut.
5. Pour l’IA, depuis `orsec-ai/`, valider les deux Compose explicites, construire `ollama`/`api`, précharger Qdrant, puis lancer uniquement après confirmation des volumes et documents attendus. Réaliser des appels réels RAG/scénario/rédaction depuis le poste qui exécute le client. Dockeriser l’IA ne l’autorise toujours pas à servir les autres postes.
6. Exécuter la validation réseau depuis une autre workstation, la simulation/tests du §8, un redémarrage contrôlé et un retour arrière. Noter les résultats et limites avant de présenter l’installation comme acceptée.

Dans cet environnement de développement, `docker`, `java` et `mvn` sont absents : les Dockerfile/Compose et le code du bootstrap ont été relus statiquement, mais le code Java n’a pas été compilé, aucune image n’a été construite et aucun conteneur n’a été lancé. La validation ci-dessus reste à faire sur l’hôte Docker de test. Une API IA centrale demeure hors périmètre tant que les protections réseau, authentification, autorisation et chiffrement de la section 6 ne sont pas implémentées et validées.
