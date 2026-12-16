# Données cartographiques 3.2

Source : archives `bejaia-google-like-offline (4).zip` et `bejaia-map-data.zip` fournies. Leurs six fichiers de ville correspondent; la première ajoute les limites communales. Les données sont attribuées à © OpenStreetMap contributors, ODbL 1.0, conformément au README fourni. Aucune requête OSM externe n'est effectuée à l'exécution.

Les GeoJSON originaux sont inclus sous `core/src/main/resources/dz/orsec/core/osm`. `bejaia.bin` transporte les mêmes coordonnées et les propriétés nécessaires au rendu natif. Le script `scripts/build_map_data.py` permet de le reconstruire sans dépendance Python externe. Les données cartographiques et leurs adaptations restent sous ODbL; cette mention ne change pas les licences des bibliothèques Java.

La partie React/MapLibre de la maquette fournie n'est pas exécutée comme un serveur dans l'application JavaFX. Le rendu natif reprend ses données et son fond de rues. Les coordonnées GPS sont projetées directement, sans recalage sur l'ancien SVG.

Les coordonnées de centre communal sont des approximations par enveloppe. Les missions utilisent leur propre GPS ou celui de leur événement. Les données détaillées de rues sont limitées à la zone couverte par les fichiers fournis. Les hôtels et écoles OSM restent des lieux cartographiques tant qu'un opérateur ne crée pas un centre d'accueil avec sa capacité.

Une fermeture porte sur un tronçon identifié par son osm_id et se synchronise comme les autres dossiers. Aucune heure d'arrivée estimée, navigation sur ce réseau, ni information de circulation vérifiée en temps réel n'est déduite.
