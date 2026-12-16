# Sources cartographiques et méthode

Fond conservé : `carte_de_bejaia.svg` fourni par l'utilisateur. Métadonnées : « dz - Wilaya de Béjaïa (06) map.svg ». Source identifiée : Indif, Wikimedia Commons, œuvre propre, carte datée du 11 février 2010, version publiée le 11 février 2011.

https://commons.wikimedia.org/wiki/File:Dz_-_Wilaya_de_B%C3%A9ja%C3%AFa_(06)_map.svg

Licence choisie parmi les licences proposées : **CC BY-SA 3.0**, https://creativecommons.org/licenses/by-sa/3.0/

Le fichier SVG livré n'est pas modifié. Le rendu JavaFX utilise ses tracés avec une palette sombre ; ce rendu et les données de repères cartographiques dérivées sont distribués sous la même licence CC BY-SA 3.0.

Repères communaux : dérivés des polygones nommés du fichier « DZ 06 Oued Ghir.svg », Mouh2jijel, Wikimedia Commons, 29 mars 2020, CC BY-SA 3.0.

https://commons.wikimedia.org/wiki/File:DZ_06_Oued_Ghir.svg

Cette carte contient les 52 communes, même si seule Oued Ghir y est colorée. Pour chaque polygone, un point intérieur éloigné du bord a été calculé. Les points ont ensuite été recalés sur le fond fourni par une mise à l'échelle et une translation. Sur des masques raster de contrôle, le recouvrement de l'enveloppe de la wilaya est d'environ 95 %, **pas une calibration géographique**. Les 52 points ont été vérifiés à l'intérieur de l'enveloppe du fond fourni. Le point de Béjaïa reprend le cercle existant du SVG (centre après translation : 801,3718678 ; 193,999817).

Paramètres de recalage des coordonnées du fichier communal :

```
x_svg = 0.522987339950046 * x_communes - 11.177500788304013
y_svg = 0.5171527917537291 * y_communes - 8.261197002218058
```

Les repères sont volontairement décrits comme **approximatifs au niveau communal** dans l'interface. Ils n'identifient ni une adresse, ni une position GPS, ni le lieu précis d'un incident. Les corrections choisies dans l'interface sont enregistrées séparément par événement.

Les références externes ont été consultées pendant la préparation. Tous les fichiers nécessaires au rendu sont embarqués ; aucune requête cartographique n'est effectuée à l'exécution.

## Tichy · Sprint 6

L’atlas intègre les images de la fiche 01 du document communal fourni. Les images restent consultables en tant que documents. Les cartes spécifiques de la fiche 09 disposent d’une rubrique d’import local par mesure.

Le fond WGS84 hors ligne est distribué sous [ODbL 1.0](https://www.openstreetmap.org/copyright), © OpenStreetMap contributors. La limite est la relation 4112952 depuis l’archive du prototype. Les cinq emprises de l’API OSM récupérées le 17 novembre 2026 sont, dans l’ordre ouest, sud, est, nord de chaque emprise :

| Ouest | Sud | Est | Nord |
| --- | --- | --- | --- |
| 5.120 | 36.645 | 5.200 | 36.679 |
| 5.199 | 36.645 | 5.216 | 36.679 |
| 5.115 | 36.645 | 5.121 | 36.679 |
| 5.115 | 36.564 | 5.216 | 36.607 |
| 5.115 | 36.607 | 5.216 | 36.646 |

Le fichier `core/src/main/resources/dz/orsec/core/tichy/osm.tsv` contient 748 tronçons et 8 911 bâtiments. Le script `scripts/build_tichy_map.py` reconstruit le dérivé à partir des extractions XML. Les positions d’exercice sont fictives. L’état opérationnel des voies, établissements et réseaux se vérifie sur le terrain.
