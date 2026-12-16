# Composants tiers

- OpenJFX 21.0.2 Windows : bibliothèques livrées avec le prototype d'origine; GPLv2 avec Classpath Exception. Voir `third-party/OpenJFX-LICENSE.txt`.
- SQLite JDBC 3.46.1.0 : voir les licences SQLite/Xerial sous `third-party/`.
- SLF4J 1.7.36 : licence MIT sous `third-party/`.
- Fond SVG de la wilaya de Béjaïa : Indif, Wikimedia Commons, CC BY-SA 3.0. Repères dérivés de Mouh2jijel; voir `docs/MAP-SOURCES.md`. Le SVG est conservé; le rendu adapté et les repères dérivés sont distribués sous CC BY-SA 3.0.

Les outils Linux ECJ et Monocle utilisés pour la vérification ne sont pas inclus dans les bibliothèques Windows de cette livraison.

- Données cartographiques OSM fournies : © OpenStreetMap contributors, ODbL 1.0; GeoJSON originaux et conversion inclus. Voir docs/OSM-INTEGRATION.md.


## Contribution de l’équipe — Samou MEGHARBA
Source RGB-TimeCrypt fournie par l’utilisateur, conservée dans references/samou. Adaptation Java documentée dans docs/CHIFFREMENT_SAMOU.md. Les droits du code fourni ne sont pas réattribués par cette livraison.

OpenJFX 21.0.2 Linux x86-64 est livré dans `lib/linux` sous GPLv2 avec Classpath Exception. Le fond Tichy utilise des données © OpenStreetMap contributors sous ODbL 1.0. Les sources et la reconstruction sont décrites dans `docs/MAP-SOURCES.md`.

La carte Tichy fournie est intégrée avec ses sources et crédits dans docs/CARTES_AMI.md et tichy/sources.json. Gson 2.11.0 est livré dans lib/shared sous Apache 2.0. PostgreSQL JDBC 42.7.4 est livré sous sa licence BSD à deux clauses. Les dépendances PostgreSQL utilisées pour les essais du serveur sont des outils de vérification.
