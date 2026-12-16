# Maps and GIS

Offline rendering, GIS layers, spatial catalog, territory data and map annotations.

Source root: `java/`; retained package: `dz.orsec.core`.
Classes: BejaiaMap, OsmData, RoadNetwork, SpatialCatalog, TerritoryAtlas, TerritoryData, TichyData, TichyGeo, TichyMap, TichyMapsPane, TichyTiles.
First files: TichyMap, TichyMapsPane, TerritoryAtlas, OsmData, TichyData.
Direct compatibility source-set references: plan, platform, shell, simulation.

Interface: existing public/package-private Java methods and Domain records. All writes still pass through ClientService/ServerEngine. This folder establishes ownership; it does not enforce Java isolation. Change shared contracts only with the affected owners. New isolated infrastructure belongs in a conventional package, not a second copy of these classes.

Focused tests from the desktop root: `python3 scripts/run-tests.py MapIntegrationTest`. Related: MapIntegrationTest, TichySprint6Test, TichyUpgradeTest. Full commands and platform prerequisites: repository `docs/TEST_MATRIX.md`. Keep resource lookups under the existing classpath prefix.
