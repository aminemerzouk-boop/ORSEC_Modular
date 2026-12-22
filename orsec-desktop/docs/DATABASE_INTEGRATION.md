# PostgreSQL dans le prototype

## Configuration du service partagé

1. Créer une base PostgreSQL 14 ou supérieure vide, par exemple `orsec_tichy`. Le serveur PostgreSQL doit être démarré.
2. Sur l’ordinateur qui héberge le service ORSEC, copier `database.properties.example` vers `database.properties` à la racine de `orsec-desktop`. Saisir l’URL JDBC, l’utilisateur et son mot de passe. Pour Supabase, utiliser les paramètres de connexion PostgreSQL du projet et le paramètre SSL fourni par le service. Ne pas placer ce fichier sur les clients ni l’ajouter au dépôt.
3. Sur une base vide, lancer `windows\INIT-POSTGRES-WINDOWS.bat`. Sur Linux, lancer `./INIT-POSTGRES-LINUX.sh`. Le programme installe le schéma fourni. Exécuter l’initialisation une seule fois pour chaque base.
4. Si le schéma fourni est déjà installé, conserver les données et ne pas le réinitialiser. Un correctif ciblé traite les deux contraintes de personnes facultatives.
5. Démarrer le serveur partagé sur l’hôte avec `START-ORSEC.bat` ou, si le service doit être démarré seul, `windows\START-ORSEC-SERVICE.bat`; sous Linux, utiliser `./START-ORSEC-SERVICE-LINUX.sh`. Le service ORSEC est commun aux 14 clients de module; il remplace l’ancien serveur PC07. Pour l’environnement de présentation isolé, utiliser `windows\START-TEACHER-DEMO.bat` et suivre [`TEACHER-DEMO-GUIDE.md`](../TEACHER-DEMO-GUIDE.md).
6. Ouvrir les clients nécessaires avec les lanceurs `windows\RUN-<MODULE>.bat` ou `./RUN-LINUX.sh <module-slug>` en suivant [`README.md`](../README.md). Les comptes, profils et affectations de modules se gèrent dans le client Secrétariat général. Les clients utilisent le service partagé; seul l’hôte du service a besoin de `database.properties`.
7. La page **Serveur** du module Secrétariat général indique le moteur de stockage actif. Sans configuration PostgreSQL, le service utilise son stockage local; les clients conservent leurs caches SQLite et leurs files hors ligne.

## Données et cohérence

Le serveur conserve dans PostgreSQL le cliché transactionnel du protocole hors ligne et les dossiers JSON. Les tables ajoutées desktop_snapshots et desktop_records permettent de recharger exactement les anciens dossiers, leurs versions et la file de reçus. Les états des postes clients continuent à utiliser SQLite pendant les coupures.

Les écritures de l’application mettent aussi à jour les tables relationnelles utiles du schéma fourni dans la même transaction. Cela couvre les organismes, postes, équipes, personnel, plans et visas, mesures et responsabilités, matrice, événements, missions, ressources et réservations, routes, établissements, centres, victimes, admissions, évacuations, messages et accusés, alertes et exercices. Les répartitions de cas par équipe utilisent la table ajoutée case_assignments. Tous les types de dossier gardent leur contenu complet dans module_records et desktop_records. La vue v_desktop_records facilite leur lecture SQL.

Le prototype lit son état autoritaire dans desktop_snapshots. Les projections relationnelles servent aux requêtes et bilans. Pour éditer les données partagées, utiliser l’application. Une modification SQL directe d’une projection ne reconstruit pas automatiquement les dossiers du protocole.

Chaque sauvegarde compare la génération du cliché central. Un second serveur ancien reçoit une erreur au lieu d’écraser une version plus récente. Une erreur de projection annule aussi la sauvegarde du cliché. La reconnexion d’un client conserve les contrôles de versions et de droits existants.

## Vérifications exécutées

PostgreSQL 16.4 a exécuté le schéma et les tests SQL. Le script de test fourni avait des variables ambiguës et la contrainte destinataire rejetait deux identités facultatives nulles. Les copies intégrées sont corrigées. Le test d’intégration Java a vérifié le chargement du jeu de données, la réservation de pompes, une admission, l’occupation comptée une fois, le redémarrage et le rejet d’une écriture d’un serveur ancien.

La démonstration est fictive. Les agents n’ont pas accédé à votre installation PostgreSQL ou Supabase personnelle. Le fichier database.properties doit recevoir vos paramètres avant de connecter le prototype à votre serveur.
