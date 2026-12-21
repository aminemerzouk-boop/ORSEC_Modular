# Carte Tichy — fichiers à intégrer

> Archive d’intégration antérieure à la modularisation. Le patch et les lanceurs `RUN-PCxx` mentionnés ci-dessous ne sont pas des instructions pour la branche actuelle. Le code de cette branche et ses lanceurs de module sont déjà définis dans [`../architecture.json`](../architecture.json); voir aussi [`../README.md`](../README.md).

**À transmettre : `deliverables/tichy-map-integration.zip` uniquement (~4 Mo).**
Le composant est déjà branché dans **Carte SIG** et le navigateur **Routes OSM** de cette branche.

## 1. Intégrer dans le projet du chef

1. Extraire le ZIP. Copier son dossier `core/` à la racine du projet, en conservant les chemins.
   Il ajoute **3 classes Java** et **1 dossier de ressources** ; aucune dépendance Maven, WebView ou bibliothèque JavaScript.
   Copier aussi `TichyMap-DesktopApp.patch` à la racine pour les commandes suivantes ; garder le README du ZIP à part, sans remplacer celui du projet.
2. Sur la même version de l'application, depuis la racine :
   ```sh
   git apply --check TichyMap-DesktopApp.patch
   git apply TichyMap-DesktopApp.patch
   ```
   **Ne pas réappliquer le patch sur cette branche : il y est déjà appliqué.**
   Si le fichier `DesktopApp.java` a divergé, intégrer manuellement le raccordement ci-dessous.
3. Exécuter `BUILD-OFFLINE-WINDOWS.bat` avec le JDK du projet, **même si `build/classes` existe déjà**.
   Puis lancer les scripts `RUN-PCxx…` habituels. Le lanceur ne recompile pas automatiquement un ancien `build/classes`.

Raccordement minimal dans `DesktopApp` (le rôle vient du poste connecté, pas d'un sélecteur ajouté à la carte) :

```java
private Node mapPage() {
    VBox root = page("Tichy · espace géographique", "Plan / Satellite · routes et couches du poste");
    TichyMap map = new TichyMap(role);
    map.onSelect(this::open);
    map.onRoad(this::roadDossier);
    root.getChildren().add(map);
    onRefresh(() -> map.render(current())); // appeler sur le thread JavaFX
    return root;
}
```

**Important pour `roadDossier` :** utiliser `TichyData.recordId(f.id)` pour l'identifiant du dossier,
mais conserver **`f.id` inchangé dans le champ `osmId`**. Exemple :
`OSM-way-38504709` / `osmId = way/38504709`. Le serveur refuse les `/` dans les identifiants de dossier.
Le patch fait ce raccordement, utilise la commune **Tichy** et propose un état initial **INCONNUE**,
jamais une route supposée ouverte. Il adapte aussi le navigateur de tronçons à `TichyData.ROADS`.
Les autorisations existantes de `ServerEngine` restent obligatoires : PC01, PC03 et PC05 peuvent modifier les routes.

## 2. Ce qui fonctionne

- **Plan** OpenStreetMap et **Satellite** Esri World Imagery. Même emprise, zoom, sélection et routes dans les deux vues.
- **646 tronçons / 21 465 points**, issus sans simplification de `overpass tuebo tichy.geojson` fourni.
  Coordonnées WGS84 projetées dans le même Web Mercator que les tuiles : pas de décalage volontaire ni de routes dessinées à la main.
- Déplacement, zoom molette/boutons, retour **Vue Tichy**, recherche par nom/référence/ID.
- Clic : sélection et attributs ; double-clic ou bouton : ouverture de la fiche routière existante.
- États partagés lus dans les dossiers `ROAD` via `osmId` : vert ouvert, rouge pointillé bloqué, orange restreint, gris inconnu.
  **Bleu = géométrie OSM sans état opérationnel renseigné**, pas « route praticable ».
- Couches de dossiers adaptées au rôle ; missions/équipes/ressources des organismes d'intervention limitées à leur organisme.
  GPS du dossier, sinon GPS de son événement ; aucune position inventée à partir du seul nom d'une commune.

Profils suggérés, modifiables dans `TichyData.layersFor`, `relevant` et `referencesFor` :

| Poste | Dossiers affichés par défaut, en plus des routes | Plans ORSEC proposés |
|---|---|---|
| PC01 Coordination | Tous les organismes | Les six feuilles |
| PC02 Protection civile | Événements, ses missions/équipes/moyens, santé et accueil | Synthèse, feux, inondations, mouvements de terrain |
| PC03 Police/Gendarmerie | Événements, ses missions/équipes/moyens | Inondations, mouvements de terrain, habitat |
| PC04 Santé | Événements, ses missions/équipes/moyens, structures de santé | Habitat, synthèse, inondations |
| PC05 Travaux publics | Événements, ses missions/équipes/moyens | **Mouvements de terrain**, inondations, occupation des sols |
| PC06 Commune/Hébergement | Événements, ses missions/équipes/moyens, centres d'accueil | Habitat, inondations, synthèse |
| PC07 Signalements/Technique | Vue transversale des dossiers cartographiques | Les six feuilles |

Les cases permettent de masquer les couches proposées. Ces profils sont des **filtres d'affichage à valider avec le chef**,
pas une authentification ni une nouvelle règle de sécurité. Aucun patient nominatif n'est ajouté à la carte.
Lors d'un exercice actif, **Exercice courant uniquement** reste coché et les équipes/moyens sont à activer explicitement,
comme sur la carte précédente ; décocher le périmètre d'exercice pour voir les autres dossiers Tichy.

## 3. Internet, images officielles et limites

**Les fonds Plan/Satellite ont besoin d'Internet pour les tuiles non encore présentes en cache.**
Sans Internet : les routes restent dessinées et cliquables ; le fond déjà consulté peut rester disponible en cache,
mais **aucune couverture satellite hors ligne complète n'est livrée**. L'interface indique explicitement un fond manquant ou partiel.
`Fond en ligne` coupe les nouvelles requêtes ; le cache se trouve dans `%USERPROFILE%\.orsec-tichy-tiles`.
Seules les tuiles visibles sont demandées, en arrière-plan, avec timeouts, cache HTTP et crédits affichés.

Les 6 JPEG sont extraits **tels quels** de `maps de document officiel de plan ORSEC Tichy_Bejaia.docx` :
occupation des sols (`image5`), mouvements de terrain (`image11`), inondations (`image12`), synthèse (`image13`),
feux de forêts (`image14`), habitat (`image15`). Source et empreintes : `tichy/sources.json`.
**Ce sont des images de consultation par module, pas des couches géographiques interactives.**
Elles n'ont ni géoréférencement ni polygones GPS fournis. Elles s'ouvrent avec zoom dans **Consulter le plan ORSEC** ;
elles ne sont pas étirées artificiellement sur le satellite et aucun risque n'est automatiquement attribué à une route.
Pour cliquer de vraies zones de risques : fournir des couches vectorielles géoréférencées (GeoJSON/QGIS) validées,
ou géoréférencer puis numériser ces feuilles. L'export actuel contient uniquement des routes, pas des hôpitaux, bâtiments ou zones de risques.

Cette intégration remplace **la page Carte SIG et le navigateur de routes**. Elle ne déplace pas les anciens dossiers/démos Béjaïa,
ne transforme pas les scénarios d'exercice et conserve leurs anciennes mini-cartes/localisations et le catalogue de lieux existant.
Les dossiers hors de l'emprise rectangulaire de l'export sont comptés mais pas déplacés à Tichy. Cette emprise n'est pas une limite communale officielle.
Les nouveaux dossiers opérationnels doivent recevoir des GPS Tichy réels. Pas de calcul d'itinéraire réel ou de déduction automatique de praticabilité.

Sources/conditions à conserver : données routières © contributeurs OpenStreetMap, **ODbL 1.0** ;
fond OSM : https://www.openstreetmap.org/copyright et https://operations.osmfoundation.org/policies/tiles/ ;
imagerie Esri : https://www.arcgis.com/home/item.html?id=10df2279f9684e4a9f6a7f08febac2a9 .
Ne pas télécharger massivement les fonds. Vérifier les conditions fournisseur et les crédits locaux avant une utilisation de production.
Les droits sur les scans ORSEC restent ceux du document fourni ; aucune licence ouverte sur ces images n'est présumée.

Options Java facultatives : `-Dorsec.map.offline=true`, `-Dorsec.map.tileCache=CHEMIN`.
`orsec.map.planUrl` / `orsec.map.satelliteUrl` acceptent un modèle XYZ `{z}/{x}/{y}` pour un fournisseur autorisé ;
adapter aussi les crédits dans `TichyMap.setSatellite` si le fournisseur change.

## 4. Vérifier / régénérer (dans le dépôt, pas nécessaire chez le chef)

- `RUN-TICHY-MAP-TESTS.bat` : données, profils, droits serveur et interactions JavaFX avec de **fausses tuiles HTTP locales**.
- `python tests/test_tichy_bundle.py` : comparaison de chaque coordonnée/attribut avec la source, images inchangées et contenu du ZIP.
- `python scripts/build_tichy_map.py` : régénère les ressources depuis les deux fichiers fournis, avec Python standard uniquement.
- `python scripts/package_tichy_map.py` : reconstruit le ZIP de transmission.

Validation exécutée le 18 novembre 2026 : compilation cible Java 17 avec les bibliothèques Windows du projet ;
exécution sous Linux, JRE 21 / JavaFX 21.0.2, rendu logiciel Monocle.
**42 contrôles de données, 26 contrôles JavaFX Tichy, 7 tests Python et 21 contrôles d'intégration de carte** passent.
Régressions exécutées également : CoreSmoke (72), Sprint4Rules (19), Sprint4Integration (314), Sprint4Ui (17),
WorkspaceFlow (54), SimulationFix (27), SimulationFixUi (9). Les tests de tuiles utilisent uniquement le serveur HTTP local de test.
Les scripts Windows et les tuiles réelles OSM/Esri nécessitent un essai sur le PC connecté du chef ;
ces validations ne prétendent pas vérifier leur disponibilité en direct ni le Wi-Fi physique.
