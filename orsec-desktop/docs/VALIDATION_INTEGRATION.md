# Validation du 18 novembre 2026

L’intégration a été compilée pour Java 17 avec JavaFX 21.0.2. L’exécution a utilisé Java 21 sous Linux et un affichage virtuel.

- Le schéma PostgreSQL et les tests SQL corrigés ont été exécutés sur PostgreSQL 16.4.
- 21 contrôles PostgreSQL ont réussi, notamment sauvegarde, rechargement, équipes, victimes, responsabilités, réservations, admission et contrôle de génération entre deux serveurs.
- 8 contrôles d’interface couvrent la carte fournie, le changement Plan/Satellite, une réponse liée au manque de places, les 18 cas de la mission médicale et la synchronisation d’une affectation d’équipe.
- Les suites TichySprint6Test et TichySprint6UiTest ont réussi avec 63 et 16 contrôles.
- CoreSmokeTest, Sprint4RulesTest et WorkspaceFlowTest ont réussi avec 72, 19 et 54 contrôles.

Les tests des fonds cartographiques ont été réalisés hors ligne. La géométrie de 646 routes est embarquée. L’affichage réel des tuiles OSM/Esri dépend du réseau et du cache de la machine. L’essai physique sur les ordinateurs Windows de la salle reste à effectuer.

Le moteur de réponse locale couvre des questions ciblées et la recherche d’extraits. Il utilise les données reçues par le poste et les paramètres de l’exercice sélectionné. La connexion à une installation PostgreSQL ou Supabase de l’utilisateur exige ses paramètres dans database.properties.
