> **Archive historique pré-modularisation.** Ce guide décrit l’ancienne topologie PC01–PC07; ses lanceurs ont été retirés et ses consignes de démarrage ne sont plus exécutables. Pour la version actuelle, voir [`../README.md`](../README.md) et [`../../docs/MODULE_INDEX.md`](../../docs/MODULE_INDEX.md). Les scénarios et résultats ci-dessous restent des références historiques.
>
> Correctifs du 4 novembre : lire [CORRECTIFS_SIMULATION.md](CORRECTIFS_SIMULATION.md). Validation serveur des étapes, saut PC07, contraste, filtres et carte.

# ORSEC Sprint 4.0 — Communication et exercices partagés

Projet JavaFX complet : sources, classes compilées et bibliothèques Windows incluses. Utiliser la version 4 sur toutes les machines. JDK 21 recommandé (Java 17 minimum); Java 8 ne fonctionne pas. Le lanceur recherche désormais un Java compatible dans JAVA_HOME, les installations habituelles et PATH, et affiche une instruction claire si aucun n'est trouvé.

## Démarrage en salle

1. Connecter les machines au même Wi-Fi/LAN. Sur le PC serveur, ouvrir RUN-DEMO-PC07.bat puis OUVRIR LE POSTE PC07. Garder cette fenêtre active.
2. Sur les autres machines, ouvrir les scripts RUN-DEMO-PC01.bat à RUN-DEMO-PC06.bat. Cliquer Rechercher les serveurs et sélectionner votre PC07 dans la liste. L'adresse est remplie automatiquement. La clé d'exercice doit être identique; elle reste modifiable dans Connexion avancée.
3. Sur PC07, ouvrir Simulation, choisir Incendie, Inondation ou Séisme puis Démarrer / recommencer ce scénario. Les postes adoptent la session au prochain échange. Aucun bouton local de préremplissage n'est nécessaire pour rejoindre une session active.
4. Cliquer Je suis prêt sur les postes disponibles. PC07 peut commencer après sa propre confirmation; les autres postes peuvent rejoindre plus tard et retrouvent l'étape courante. Les étapes suivantes attendent les actions des organismes concernés.
5. Lire le bandeau commun : scénario, titre, étape, barre de progression et consignes. PC07 clique Valider l'étape et continuer lorsque les conditions sont présentes; le serveur les vérifie à nouveau. Les préremplissages préparent des brouillons : Enregistrer reste obligatoire.

**Ouvrir DEMARRER_SPRINT4.html** pour le guide illustré; docs/SCENARIOS_SPRINT4.md fournit les seize étapes. Sur deux ordinateurs, ouvrir plusieurs instances pour représenter les sept rôles, en gardant l'instance serveur PC07 active.

La découverte utilise UDP 4179; l'application utilise TCP 4178. Autoriser Java sur le réseau privé Windows. Un réseau invité ou l'isolation des clients Wi-Fi peut empêcher la découverte et les échanges. L'adresse manuelle reste disponible en secours. L'application découvre les serveurs présents sur le réseau actuel; elle ne change pas votre connexion Wi-Fi.

## Communication

Communications fournit réception, envoyés, accusés attendus et recherche par nature / texte / événement / mission. Nouvelle transmission propose plusieurs destinataires, priorité, accusé demandé, échéance ISO (exemple 2026-11-03T14:30), événement et mission. Les corps envoyés sont conservés : répondre, transférer ou émettre un rectificatif plutôt que modifier l'original. Relancer les accusés manquants et Signaler au commandement créent de nouvelles transmissions liées; les relances et escalades sont décidées par l'opérateur, pas envoyées automatiquement.

Les états réels sont séparés : enregistré localement, accepté par le serveur, reçu par l'application destinataire, ouvert, accusé par le destinataire. Un clic sur un brouillon ne prouve pas sa livraison. Les accusés sont des dossiers append-only par destinataire et étape. L'indication d'ouverture ne prouve pas la compréhension humaine.

## Décision ORSEC

Terminer une mission libère ses équipes et quantités; ne clôture pas l'événement et ne lève pas l'activation ORSEC. Le plan préparé reste disponible après la crise. PC1 utilise Événements → Revue et levée ORSEC : missions terminées/annulées, alertes levées, restrictions levées, orientations nécessaires traitées, accusés demandés reçus. Il consigne autorité, référence, date, motif, REX et relais pour les personnes encore hébergées. La clôture du dossier est une case explicite. Les occupations ne sont pas effacées et l'historique reste conservé.

## Réseau et caches d'exercice

À l'étape Continuité hors ligne, PC02 et PC05 reçoivent d'abord les consignes puis simulent localement une coupure. PC02 crée les victimes 3–6 et un bilan actualisé; PC05 rouvre B et sauvegarde son bilan. Les autres postes poursuivent leurs communications. Montrer les files locales, puis cliquer Reconnecter dans Synchronisation sur PC02 et PC05. Un PC isolé affiche la dernière consigne reçue; il ne peut pas connaître une nouvelle étape du serveur avant reconnexion.

Les nouveaux clients commencent par récupérer la session avant d'envoyer leur file. Chaque session a son identifiant et son cache SQLite. Une nouvelle session n'envoie jamais l'ancienne file; celle-ci reste dans son ancien fichier. Le dernier cache et l'état hors ligne sont retrouvés au redémarrage. Le serveur refuse une écriture portant une ancienne session. PC07 conserve aussi les états centraux précédents dans server/exercise-history.

Pause suspend la progression; Arrêter les aides pour tous masque les préremplissages après réception de l'arrêt sans terminer les missions ni effacer les dossiers. Recommencer crée une nouvelle session et prépare les référentiels fictifs. Les postes hors ligne apprennent l'arrêt ou le nouveau scénario après reconnexion.

## Personnalisation par poste

Paramètres permet de choisir couleur d'accent, fond, taille du texte (11–20), densité et logo PNG/JPG. Appliquer enregistre localement pour le rôle choisi sur cet ordinateur; cela ne recolore pas les autres postes. Les fenêtres de dossier héritent du thème. Une taille élevée peut nécessiter le défilement de secours; les boutons d'enregistrement restent dans le pied de fenêtre.

## Chiffrement de Samou

L'adaptation Java de RGB-TimeCrypt est dans RgbTimeCrypt.java. Paramètres → Générer une clé de chiffrement → Copier la clé. Enregistrer cette même clé de 64 caractères hexadécimaux dans les paramètres des postes qui doivent échanger des corps chiffrés. Puis Communications → Nouvelle transmission → Chiffrer le corps. Une clé absente/erronée bloque la lecture du corps; le sceau RGB reste un repère visuel, pas une preuve de sécurité.

La variante archive conserve et authentifie l'horodatage afin qu'un message reçu après une coupure reste déchiffrable. Elle ne reproduit pas la fenêtre de recherche ±2 secondes du prototype Python original, incompatible avec la livraison différée. Conserver les clés précédentes pour relire les messages anciens après rotation. La clé locale est stockée dans les préférences, protégées par les droits du compte Windows; ne pas partager ce dossier ni le committer.

Cette option chiffre le corps des nouvelles transmissions cochées, y compris leur copie dans la file SQLite et l'état central. Les titres, destinataires, métadonnées, rapports de mission et le transport HTTP ne sont pas chiffrés par cette option. La clé de chiffrement n'est pas la clé d'exercice et n'est pas transmise au serveur. Le prototype garde des rôles sélectionnables et une clé d'exercice commune : ce n'est pas une authentification nominative ni une solution de sécurité de production. Voir docs/CHIFFREMENT_SAMOU.md.

## Profils et remise à zéro

- Profil normal conservé : %USERPROFILE%\.orsec-sprint3-v31.
- Serveur d'exercice et compatibilité démo : %USERPROFILE%\.orsec-fire-demo-v35.
- Caches par session : %USERPROFILE%\.orsec-sprint4-exercises.
- Apparence et clé locale par poste : %USERPROFILE%\.orsec-appearance-v4.

Pour recommencer, privilégier le bouton Simulation de PC07. Pour supprimer définitivement tous les exercices locaux, fermer toutes les instances puis REINITIALISER-DEMO-LOCAL.bat sur chaque ordinateur. Le script demande confirmation et conserve le profil normal et les préférences d'apparence.

## Vérification et limites

RUN-SPRINT4-TESTS.bat vérifie les trois scénarios, communications, reprise, règles et écrans. Fermer les instances utilisant les ports requis avant les tests. Ils utilisent des dossiers temporaires et des données fictives. BUILD-OFFLINE-WINDOWS.bat recompile les sources avec un JDK.

Voir docs/TEST_RESULTS.md pour les résultats réellement exécutés. Les essais ici utilisent Linux, JavaFX logiciel/Monocle, HTTP et SQLite; la répétition sur Windows et le Wi-Fi de la salle reste nécessaire. Pas d'IA locale/RAG, de GED complète ni de comptes nominatifs ajoutés dans cette livraison. La découverte et le chiffrement ne remplacent pas l'authentification et TLS. Distances des centres à vol d'oiseau, pas des itinéraires routiers.
