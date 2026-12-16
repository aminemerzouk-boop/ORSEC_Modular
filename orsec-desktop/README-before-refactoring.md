# ORSEC · Coordination territoriale

Sous Windows, extraire le dossier entier puis ouvrir **DEMARRER-ORSEC.bat** avec Java 17 ou supérieur. Sous Linux, lancer **bash RUN-LINUX.sh PC01 --presentation**. Le guide **DEMARRER_ICI.html** donne le parcours de démonstration et les conditions de connexion. Les deux fonds cartographiques fournis se trouvent dans **maps/**. Les trois plans d’exercice exportés sont dans **modeles/**.

L’accueil ouvre 13 espaces métier et deux fonctions transversales, le secrétariat général et le centre réseau. Chaque module dispose d’un registre et d’un éditeur de contribution. Les données du registre alimentent la préparation des fiches. Les identifiants techniques PC01 à PC07 assurent la compatibilité avec les installations multipostes et leur synchronisation. Dans PostgreSQL, les treize services ont aussi leurs propres identifiants dans orsec.modules.

Le **Secrétariat général** ouvre le bureau de rédaction. Choisir la version dans le bandeau supérieur. Le tableau de bord propose la prochaine action et le parcours des douze étapes. La navigation latérale et les boutons en bas de page ouvrent les dossiers. Un responsable peut garder une fiche incomplète sur son poste. Le contrôle de la version tient compte des demandes d’appui, des arbitrages et des vérifications des trajets. Le circuit de visas consigne les références des décisions reçues. Les modèles fournis utilisent des données et visas d’exercice.

## Brancher PostgreSQL

Le guide [DATABASE_INTEGRATION.md](docs/DATABASE_INTEGRATION.md) donne les étapes. Les paramètres d’accès se renseignent dans database.properties sur PC07. Utiliser INIT-POSTGRES-WINDOWS.bat pour une base vide, puis SEED-POSTGRES-WINDOWS.bat pour remplir le profil de présentation. Le serveur PC07 utilise alors PostgreSQL pour les écritures et le redémarrage. Sans configuration, la même démonstration fonctionne dans les fichiers locaux.

## Répartition des victimes

Une mission peut avoir plusieurs équipes. Chaque affectation relie une victime à une équipe dans une mission donnée. Une équipe doit appartenir à l’organisme et être affectée à la mission avant de recevoir ses cas. Le logiciel refuse les liens vers une équipe d’un autre service. Les circuits santé et hébergement ont leurs propres liens pour suivre les prises en charge successives. Le retrait d’une équipe ayant encore des cas demande d’abord leur réaffectation ou leur libération.

Les admissions conservent la sélection individuelle des cas et leur destination. Quand tous les cas sélectionnés ont la même équipe, cette équipe est aussi enregistrée sur l’admission. Les accueils portant sur plusieurs équipes conservent les liens individuels dans les affectations.

## Assistant local

L’onglet Questions répond aux questions courantes sur le plan, le commandement, les cartes, la validation et les victimes. Il peut lire les nombres de places et d’équipes depuis les dossiers reçus par le poste. Les propositions de moyens utilisent toujours les exigences de la mesure, les qualifications et les disponibilités. Le moteur est local, fondé sur des règles et des extraits documentaires. Le chat expérimental Ollama reste accessible séparément.

## Documentation du socle Sprint 6

Prototype JavaFX à sept postes, utilisable sur un réseau local sans accès Internet. Le Sprint 6 relie le plan communal de Tichy à la cartographie, à la mobilisation des moyens, au suivi des victimes et aux exercices.

## Démarrage

| Poste | Windows | Linux x86-64 |
| --- | --- | --- |
| Serveur | `RUN-PC07-LOCAL.bat` | `./RUN-LINUX.sh PC07` |
| Commandement | `RUN-PC01-LOCAL.bat` | `./RUN-LINUX.sh PC01` |
| Autres postes | `RUN-PC02-LOCAL.bat` à `RUN-PC06-LOCAL.bat` | `./RUN-LINUX.sh PC02` à `./RUN-LINUX.sh PC06` |

1. Décompresser l’archive. Installer Java 21 si nécessaire. Le JAR précompilé et les bibliothèques JavaFX Windows/Linux x86-64 sont inclus.
2. Ouvrir PC07, sélectionner **Signalements / Technique**, puis laisser la fenêtre ouverte. Ouvrir ensuite PC01 et les autres postes.
3. Sur la même machine, utiliser `127.0.0.1`. Sur plusieurs machines, utiliser **Rechercher les serveurs** ou saisir l’IPv4 de PC07 dans **Connexion avancée**. Utiliser la même clé sur tous les postes. TCP 4178 et UDP 4179 sont utilisés sur le LAN.
4. Depuis **PC01 → Simulation**, choisir **Nouvel exercice** et conserver les paramètres d’inondation proposés.

Utiliser les scripts `RUN-DEMO-*.bat` ou l’option Linux `--demo` pour les exercices historiques du Sprint 4. Pour reconstruire Windows, installer le JDK et exécuter `BUILD-OFFLINE-WINDOWS.bat`. Maven est également configuré avec les modules `core` et `pc01` à `pc07`.

## Démonstration de Tichy

1. **Atlas Tichy → Planches de la fiche 01 → p. 24**. Lire la carte officielle des inondations, puis ouvrir **Carte opérationnelle** pour afficher le fond hors ligne.
2. Dans l’assistant, démarrer l’exercice fictif. Vérifier les trois chiffres **120 à héberger**, **80 places vérifiées** et **40 places manquantes**. Le centre C a des places déclarées et attend une vérification.
3. Cliquer sur **Préparer l’événement depuis le signalement**. Vérifier le type, la zone, la gravité et le signalement lié, puis enregistrer le dossier.
4. Cliquer sur **Ouvrir le plan de l’événement**. Avec la version de référence, sélectionner la phase **Urgence** et le mode **Selon la fiche 02** ou **Toutes les mesures**. Consigner la préalerte, puis le lancement. Renseigner une référence d’exercice et le motif de chaque décision.
5. Créer des brouillons d’alerte par mesure, puis les diffuser depuis **Alertes**. Sur le poste destinataire, attendre la réception et confirmer lecture, accusé, départ et arrivée. Consigner une relance ou un suppléant côté PC01 si besoin.
6. Préparer les dossiers de mission depuis le plan. Dans **Missions et moyens**, sélectionner une mission ou la mesure **Travaux publics**. Comparer les besoins d’exercice aux équipes et moyens confirmés.
7. Sur PC02, utiliser **Parcours population** pour saisir une victime d’exercice. Sur PC06, préparer une évacuation vers le centre A et saisir les arrivées. La capacité se met à jour après enregistrement. Sur PC04, utiliser la mission sanitaire pour confirmer une admission.
8. Dans **Simulation**, appliquer les incidents dans l’ordre. Après la fermeture du centre B, il reste **50 places** avant les accueils et **70 places à trouver**. La pompe perdue et l’équipe sans réponse apparaissent dans la comparaison de moyens. La carte de l’exercice marque la route bloquée.
9. Tester **Synchronisation → Simuler une coupure sur ce poste**. Enregistrer par exemple un départ ou une arrivée sur le poste qui a reçu l’alerte, puis reconnecter. Vérifier le journal et l’état sur PC01.
10. Consigner les décisions et les contrôles de matériel. Exporter le **Bilan**, consigner la **levée** dans le plan et clôturer l’exercice avec le retour d’expérience.

## Ce qui a changé

| Écran | Sprint 6 |
| --- | --- |
| Atlas Tichy | Douze planches de la fiche 01, dont les deux figures sismiques. Fond OpenStreetMap WGS84 hors ligne avec limite, routes, bâtiments, réseau électrique, cours d’eau, ouvrages d’eau, écoles et lieux de santé selon les données disponibles. Filtres, dessin de zones et d’itinéraires, métadonnées et import de géométries. |
| Plan d’urgence | Treize mesures initiales configurables. Matrice à dix familles d’aléas et trois phases ORSEC. Responsables, suppléants, relais logiciels, procédures, PCF, PCO et logistique. Avis APC et daïra, versions figées, sélection des mesures et décisions historisées. |
| Ressources | Quantités planifiées, déclarées, confirmées et engagées. Fournisseur, état, raison des écarts et dernier contrôle. Les réservations sont comparées à la quantité déclarée utilisable. |
| Alertes | Brouillons, diffusion LAN, réception applicative, lecture, accusé, départ et arrivée. Délai de relance, contact échoué et relais suppléant. |
| Population | Cas anonymisés, suivi des orientations et admissions, capacités de triage, de soin et d’hébergement distinctes. Ordre, rassemblement, transport, itinéraire et arrivées en évacuation. |
| Assistant | Exercices avec injections chronologiques, comparaison des ressources et équipes, écarts calculés, contrôle du matériel, décision du commandement et rapport exportable. Recherche locale dans des extraits référencés du plan. |

## Cartes, sources et périmètre

- Les planches de l’atlas proviennent de **ORSEC TICHY 2026.docx**, fiche 01, pp. 16–28. La p. 19 ne contient pas de planche distincte dans le fichier fourni. Les légendes présentes sont conservées avec les images.
- La fiche 09 prévoit des cartes propres aux mesures. Les rubriques sont présentes, sans planche dédiée dans le document fourni. PC01 peut joindre une planche autorisée au poste dans **Cartes des mesures**. Ces images locales sont consultées dans l’atlas.
- Pour importer un tracé préparé avec QGIS, créer un CSV UTF-8 avec l’en-tête `latitude,longitude` et un sommet WGS84 par ligne. Importer un objet à la fois, sélectionner point, ligne ou polygone, saisir la source, la date, la précision et le statut. Faire vérifier le géoréférencement et les zones avant de les traiter comme des données de terrain.
- Le fond interactif intègre cinq extractions de l’API OpenStreetMap du 17 novembre 2026, et la limite communale relation 4112952 issue du fond fourni. Voir [les sources](docs/MAP-SOURCES.md). Suivant les couches, certains objets restent à relever ou à importer. Les établissements de la carte OSM ne deviennent utilisables qu’après création et vérification d’une fiche opérationnelle.
- Les responsabilités par organisme et la matrice reprennent la structure du document communal. Le [rapport de visite](docs/SPRINT6-SOURCES.md) a orienté le suivi des disponibilités, des relances et du matériel manquant. Les noms, numéros et annexes signées n’ont pas été redistribués. Le plan de référence inclus est présenté comme une transcription pédagogique. Pour un événement hors exercice, le poste PC01 doit consigner les visas de la version applicable.
- L’assistant V0 utilise des règles, des données vérifiées et un index d’extraits. Les quantités et coordonnées de démonstration sont fictives. Le chat Ollama de l’archive reste accessible séparément. Le RAG génératif sur les documents complets et la validation terrain des géométries sont hors du périmètre de cette version.
- Le profil normal garde le serveur de l’archive et le cache local de chaque poste. Les exercices Tichy partagent la base du prototype avec un identifiant qui sépare missions, stocks et places d’exercice des opérations courantes. L’application est destinée à l’exercice universitaire avec rôles sélectionnables et clé de LAN partagée.

Pour les fonctionnalités historiques, consulter [la documentation Sprint 4](docs/README-Sprint4.md).

Les essais et leurs limites sont consignés dans [VALIDATION_SPRINT6.md](docs/VALIDATION_SPRINT6.md).

## Gestion du plan et exercice guidé

- Sur PC01, ouvrir **Gestion du plan ORSEC**. Choisir une version puis **Mesures du plan** pour voir toutes les mesures. L’onglet **Responsables et suppléants** affiche les affectations pour la phase sélectionnée et permet de filtrer les fiches à compléter.
- Créer une version brouillon avant d’éditer les affectations. Saisir le responsable, le suppléant et le contact pour chaque phase de chaque mesure en service. Une mesure peut être mobilisée hors de la sélection recommandée par la fiche 02 si l’opérateur choisit toutes les mesures. C’est pourquoi les trois phases sont vérifiées. Les affectations du plan de référence restent à renseigner.
- Dans **Validation**, comparer le contenu à la version d’origine et corriger la liste des manques. Cliquer **Préparer pour validation**. La préparation fige le contenu contrôlé et permet d’**Exporter le dossier Word** pour examen. Le document contient les procédures, les affectations, les moyens saisis, les références cartographiques, les aléas et les emplacements de visa. Les planches de l’atlas restent consultables séparément.
- Après décision des autorités compétentes, consigner le visa APC, puis celui de la daïra avec signataire, date et référence. Les versions visées sont conservées dans l’historique. Une version préparée peut être rouverte avant le visa APC.
- Dans **Simulation**, le parcours guidé **Exercice ORSEC Tichy** donne accès à la planche de l’aléa, au signalement, à la décision d’activation, aux alertes, aux injections et au bilan. L’entrée **Ouvrir les exercices historiques** reste disponible. Le profil de démonstration historique conserve son propre écran Simulation.
