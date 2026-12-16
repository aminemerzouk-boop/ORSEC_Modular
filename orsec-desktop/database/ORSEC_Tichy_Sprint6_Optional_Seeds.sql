-- OPTIONAL reference/prototype seed for Sprint 6. Run AFTER the schema file.
-- All 13 measure codes M01..M13 are INTERNAL provisional labels, NOT official codes.
-- Map layers are catalog entries ONLY. No verified Tichy geometry or hazard matrix is inserted.
-- The two sector modules below are starter examples, NOT a verified list of all 18 software modules.
BEGIN;
INSERT INTO orsec.orsec_measures(code,name) VALUES
    ('M01', 'Rescue, search and evacuation'),
    ('M02', 'Public order and security'),
    ('M03', 'Health care and sanitation'),
    ('M04', 'Communication and information'),
    ('M05', 'Solidarity, humanitarian assistance and supplies'),
    ('M06', 'Energy'),
    ('M07', 'Temporary accommodation'),
    ('M08', 'Public works'),
    ('M09', 'Drinking-water supply'),
    ('M10', 'Equipment and miscellaneous materials'),
    ('M11', 'Wired and wireless communications'),
    ('M12', 'Transport'),
    ('M13', 'Expertise, evaluation and assessment')
ON CONFLICT (code) DO NOTHING;

-- Catalog only; local_data_uri is NULL and validation_status remains unverified.
INSERT INTO orsec.map_layers(code,name,layer_category,data_type,local_data_uri,validation_status) VALUES
    ('roads', 'Roads', 'transport', 'geojson', NULL, 'unverified'),
    ('buildings', 'Buildings', 'infrastructure', 'geojson', NULL, 'unverified'),
    ('water_network', 'Water network', 'network', 'geojson', NULL, 'unverified'),
    ('electricity_network', 'Electricity network', 'network', 'geojson', NULL, 'unverified'),
    ('critical_infrastructure', 'Critical infrastructure', 'infrastructure', 'geojson', NULL, 'unverified'),
    ('hospitals_and_health_centres', 'Hospitals and health centres', 'infrastructure', 'geojson', NULL, 'unverified'),
    ('fire_stations', 'Fire stations', 'infrastructure', 'geojson', NULL, 'unverified'),
    ('first_aid_posts', 'First aid posts', 'infrastructure', 'geojson', NULL, 'unverified'),
    ('reception_centres', 'Reception centres', 'infrastructure', 'geojson', NULL, 'unverified'),
    ('gathering_points', 'Gathering points', 'operational', 'geojson', NULL, 'unverified'),
    ('schools', 'Schools', 'infrastructure', 'geojson', NULL, 'unverified'),
    ('risk_zones', 'Risk zones', 'operational', 'geojson', NULL, 'unverified'),
    ('teams', 'Teams', 'operational', 'geojson', NULL, 'unverified'),
    ('vehicles', 'Vehicles', 'transport', 'geojson', NULL, 'unverified'),
    ('resources', 'Resources', 'operational', 'geojson', NULL, 'unverified'),
    ('crisis_zones', 'Crisis zones', 'operational', 'geojson', NULL, 'unverified'),
    ('safety_perimeters', 'Safety perimeters', 'operational', 'geojson', NULL, 'unverified'),
    ('evacuation_zones', 'Evacuation zones', 'operational', 'geojson', NULL, 'unverified'),
    ('evacuation_routes', 'Evacuation routes', 'transport', 'geojson', NULL, 'unverified'),
    ('rescue_points', 'Rescue points', 'operational', 'geojson', NULL, 'unverified'),
    ('forest_boundaries', 'Forest boundaries', 'forest', 'geojson', NULL, 'unverified'),
    ('forest_vegetation_condition', 'Forest vegetation condition', 'forest', 'raster', NULL, 'unverified'),
    ('forest_dryness_index', 'Forest dryness index', 'forest', 'raster', NULL, 'unverified'),
    ('forest_fire_risk', 'Forest fire risk', 'forest', 'raster', NULL, 'unverified'),
    ('terrain_relief', 'Terrain relief', 'infrastructure', 'raster', NULL, 'unverified'),
    ('administrative_boundaries', 'Administrative boundaries', 'infrastructure', 'geojson', NULL, 'unverified'),
    ('land_use', 'Land use', 'infrastructure', 'raster', NULL, 'unverified'),
    ('rainfall', 'Rainfall', 'infrastructure', 'raster', NULL, 'unverified'),
    ('geology', 'Geology', 'infrastructure', 'raster', NULL, 'unverified')
ON CONFLICT (code) DO NOTHING;

-- Individual module maps are created automatically by trg_create_module_map.
INSERT INTO orsec.modules(code,name,module_type,is_enabled) VALUES
    ('travaux_publics','Travaux publics','sector',true),
    ('protection_des_forets','Protection des forêts','sector',true)
ON CONFLICT (code) DO NOTHING;

-- Share reusable layers across sector-specific map views; no duplicated spatial data.
INSERT INTO orsec.module_map_layers(map_id,layer_id,display_order)
SELECT mm.map_id,ml.layer_id,src.ordinality::int
FROM orsec.modules m JOIN orsec.module_maps mm ON mm.module_id=m.module_id
CROSS JOIN unnest(ARRAY['roads', 'buildings', 'water_network', 'electricity_network', 'critical_infrastructure', 'terrain_relief', 'evacuation_routes', 'teams']::text[]) WITH ORDINALITY AS src(layer_code,ordinality)
JOIN orsec.map_layers ml ON ml.code=src.layer_code
WHERE m.code='travaux_publics'
ON CONFLICT DO NOTHING;

INSERT INTO orsec.module_map_layers(map_id,layer_id,display_order)
SELECT mm.map_id,ml.layer_id,src.ordinality::int
FROM orsec.modules m JOIN orsec.module_maps mm ON mm.module_id=m.module_id
CROSS JOIN unnest(ARRAY['forest_boundaries', 'forest_vegetation_condition', 'forest_dryness_index', 'forest_fire_risk', 'roads', 'terrain_relief', 'water_network', 'teams']::text[]) WITH ORDINALITY AS src(layer_code,ordinality)
JOIN orsec.map_layers ml ON ml.code=src.layer_code
WHERE m.code='protection_des_forets'
ON CONFLICT DO NOTHING;

COMMIT;
