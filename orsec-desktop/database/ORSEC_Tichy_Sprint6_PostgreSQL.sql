-- ORSEC Tichy Sprint 6 - PostgreSQL 14+ schema (50 logical ERD tables)
-- Generated from ORSEC_Tichy_Sprint6_Updated.mmd (17 Nov 2026).
-- One PostgreSQL database; all 50 tables live in the "orsec" schema.
-- This is a NEW INSTALL script, NOT a safe migration over an existing deployment.
-- Install: psql -v ON_ERROR_STOP=1 -d your_database -f ORSEC_Tichy_Sprint6_PostgreSQL.sql
-- PostgreSQL 14+; pgcrypto required for SHA-256 audit chaining. No PostGIS required.
-- UUID uses the PostgreSQL built-in gen_random_uuid(); geometry stays in GeoJSON JSONB.
-- Reference data is never presented as verified municipal operational data.
-- Real activations and approvals require application-side authenticated RBAC.

BEGIN;
CREATE SCHEMA IF NOT EXISTS orsec;
CREATE EXTENSION IF NOT EXISTS pgcrypto;
SET LOCAL search_path TO orsec, public;

-- 1. Organisational structure, software modules and individual map configurations
CREATE TABLE organisations (
    organisation_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    organisation_type varchar(80) NOT NULL CHECK (btrim(organisation_type) <> ''),
    contact varchar(200), jurisdiction varchar(160),
    confidentiality_level varchar(20) NOT NULL DEFAULT 'internal'
        CHECK (confidentiality_level IN ('public','internal','restricted','confidential')),
    UNIQUE(name, jurisdiction)
);
CREATE TABLE modules (
    module_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organisation_id uuid REFERENCES organisations(organisation_id) ON DELETE SET NULL,
    code varchar(60) NOT NULL UNIQUE CHECK (btrim(code) <> ''),
    name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
    module_type varchar(80) NOT NULL DEFAULT 'software',
    is_enabled boolean NOT NULL DEFAULT true
);
CREATE TABLE module_records (
    record_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    module_id uuid NOT NULL REFERENCES modules(module_id) ON DELETE RESTRICT,
    title varchar(240) NOT NULL CHECK (btrim(title) <> ''),
    owner_role varchar(100),
    status varchar(50) NOT NULL DEFAULT 'draft',
    data_json jsonb NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(data_json) = 'object'),
    created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE module_maps (
    map_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    module_id uuid NOT NULL UNIQUE REFERENCES modules(module_id) ON DELETE CASCADE,
    title varchar(160) NOT NULL CHECK (btrim(title) <> ''),
    center_latitude numeric(9,6) CHECK (center_latitude BETWEEN -90 AND 90),
    center_longitude numeric(9,6) CHECK (center_longitude BETWEEN -180 AND 180),
    default_zoom integer NOT NULL DEFAULT 11 CHECK (default_zoom BETWEEN 0 AND 22),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE map_layers (
    layer_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code varchar(90) NOT NULL UNIQUE CHECK (btrim(code) <> ''),
    name varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    layer_category varchar(80) NOT NULL,
    data_type varchar(40) NOT NULL CHECK (data_type IN ('geojson','raster','vector_tiles','image','reference','other')),
    local_data_uri text,
    crs varchar(80) NOT NULL DEFAULT 'EPSG:4326',
    source_name text, source_date timestamptz, observed_at timestamptz,
    precision_meters numeric(12,3) CHECK (precision_meters >= 0),
    validation_status varchar(40) NOT NULL DEFAULT 'unverified'
        CHECK (validation_status IN ('unverified','pending','validated','rejected','expired')),
    verified_at timestamptz,
    access_level varchar(20) NOT NULL DEFAULT 'internal'
        CHECK (access_level IN ('public','internal','restricted','confidential')),
    CHECK (validation_status <> 'validated' OR verified_at IS NOT NULL)
);
CREATE TABLE hazard_types (
    hazard_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code varchar(60) NOT NULL UNIQUE CHECK (btrim(code) <> ''),
    name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
    description text
);

-- 2. ORSEC plan versions, approval workflow and configurable measures
CREATE TABLE emergency_plans (
    plan_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    title varchar(240) NOT NULL CHECK (btrim(title) <> ''),
    commune varchar(160) NOT NULL CHECK (btrim(commune) <> ''),
    status varchar(40) NOT NULL DEFAULT 'draft',
    owner_role varchar(100), legacy_checklist text, legacy_contacts text
);
CREATE TABLE plan_versions (
    version_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    plan_id uuid NOT NULL REFERENCES emergency_plans(plan_id) ON DELETE RESTRICT,
    version_label varchar(80) NOT NULL CHECK (btrim(version_label) <> ''),
    status varchar(40) NOT NULL DEFAULT 'draft'
        CHECK (status IN ('draft','under_review','approved','superseded','withdrawn')),
    effective_at timestamptz, last_reviewed_at timestamptz, next_review_due_at timestamptz,
    UNIQUE(plan_id, version_label),
    CHECK (next_review_due_at IS NULL OR last_reviewed_at IS NULL OR next_review_due_at > last_reviewed_at)
);
CREATE FUNCTION fn_guard_plan_approval() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status='approved' THEN
        IF NEW.effective_at IS NULL OR NOT EXISTS (
            SELECT 1 FROM plan_approvals WHERE version_id=NEW.version_id AND decision='approved'
        ) THEN
            RAISE EXCEPTION 'Plan version requires effective date and at least one recorded approval' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END; $$;
-- Trigger is created below, after plan_approvals is defined.
CREATE UNIQUE INDEX plan_one_approved_version_per_plan ON plan_versions(plan_id) WHERE status = 'approved';
CREATE TABLE plan_approvals (
    approval_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id uuid NOT NULL REFERENCES plan_versions(version_id) ON DELETE RESTRICT,
    authority varchar(150) NOT NULL CHECK (btrim(authority) <> ''),
    decision varchar(30) NOT NULL CHECK (decision IN ('pending','approved','rejected','returned')),
    approved_by varchar(180), reference_no varchar(120), decided_at timestamptz,
    CHECK (decision = 'pending' OR (approved_by IS NOT NULL AND decided_at IS NOT NULL)),
    UNIQUE(version_id, authority, reference_no)
);
CREATE TRIGGER trg_guard_plan_approval BEFORE INSERT OR UPDATE OF status ON plan_versions
FOR EACH ROW EXECUTE FUNCTION fn_guard_plan_approval();

CREATE TABLE orsec_measures (
    measure_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code varchar(50) NOT NULL UNIQUE CHECK (btrim(code) <> ''),
    name varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    is_active boolean NOT NULL DEFAULT true
);
CREATE TABLE measure_modules (
    measure_id uuid NOT NULL REFERENCES orsec_measures(measure_id) ON DELETE CASCADE,
    module_id uuid NOT NULL REFERENCES modules(module_id) ON DELETE CASCADE,
    PRIMARY KEY(measure_id, module_id)
);

-- 3. Personnel, teams and inventory (created early because plans refer to people)
CREATE TABLE teams (
    team_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organisation_id uuid NOT NULL REFERENCES organisations(organisation_id) ON DELETE RESTRICT,
    owner_role varchar(100),
    name varchar(180) NOT NULL CHECK (btrim(name) <> ''),
    specialty varchar(120), responsible varchar(180), contact varchar(200),
    declared_size integer NOT NULL DEFAULT 0 CHECK (declared_size >= 0),
    status varchar(40) NOT NULL DEFAULT 'available'
        CHECK (status IN ('available','reserved','deployed','unavailable','inactive')),
    latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    location_verified_at timestamptz,
    UNIQUE(organisation_id, name)
);
CREATE TABLE personnel (
    personnel_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    team_id uuid REFERENCES teams(team_id) ON DELETE SET NULL,
    owner_role varchar(100),
    full_name varchar(180) NOT NULL CHECK (btrim(full_name) <> ''),
    "function" varchar(140), qualification varchar(160), contact varchar(200),
    status varchar(40) NOT NULL DEFAULT 'active'
        CHECK (status IN ('active','unavailable','inactive'))
);
CREATE TABLE resources (
    resource_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organisation_id uuid NOT NULL REFERENCES organisations(organisation_id) ON DELETE RESTRICT,
    owner_role varchar(100),
    name varchar(180) NOT NULL CHECK (btrim(name) <> ''),
    category varchar(120) NOT NULL CHECK (btrim(category) <> ''),
    unit varchar(40) NOT NULL DEFAULT 'unit',
    total_quantity integer NOT NULL DEFAULT 0 CHECK (total_quantity >= 0),
    available_quantity integer NOT NULL DEFAULT 0 CHECK (available_quantity >= 0),
    committed_quantity integer NOT NULL DEFAULT 0 CHECK (committed_quantity >= 0),
    unavailable_quantity integer NOT NULL DEFAULT 0 CHECK (unavailable_quantity >= 0),
    condition_notes text, unavailability_reason text, location_name varchar(200),
    latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    last_verified_at timestamptz, verified_by_role varchar(100),
    CONSTRAINT resource_quantity_balance CHECK (total_quantity = available_quantity + committed_quantity + unavailable_quantity),
    CHECK (unavailable_quantity = 0 OR nullif(btrim(unavailability_reason),'') IS NOT NULL)
);
CREATE TABLE resource_checks (
    check_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    resource_id uuid NOT NULL REFERENCES resources(resource_id) ON DELETE RESTRICT,
    available_quantity integer NOT NULL CHECK (available_quantity >= 0),
    committed_quantity integer NOT NULL CHECK (committed_quantity >= 0),
    unavailable_quantity integer NOT NULL CHECK (unavailable_quantity >= 0),
    condition_notes text, unavailability_reason text,
    verified_by_role varchar(100) NOT NULL CHECK (btrim(verified_by_role) <> ''),
    verified_at timestamptz NOT NULL DEFAULT now(),
    applied_at timestamptz, applied_by_role varchar(100),
    CHECK (unavailable_quantity = 0 OR nullif(btrim(unavailability_reason),'') IS NOT NULL),
    CHECK ((applied_at IS NULL) = (applied_by_role IS NULL))
);

CREATE TABLE plan_measure_rules (
    rule_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id uuid NOT NULL REFERENCES plan_versions(version_id) ON DELETE CASCADE,
    hazard_id uuid NOT NULL REFERENCES hazard_types(hazard_id) ON DELETE RESTRICT,
    measure_id uuid NOT NULL REFERENCES orsec_measures(measure_id) ON DELETE RESTRICT,
    orsec_phase varchar(45) NOT NULL CHECK (orsec_phase IN ('emergency','evaluation_monitoring','rehabilitation_reconstruction')),
    recommended boolean NOT NULL DEFAULT false,
    source_reference text, reasoning text,
    UNIQUE(version_id, hazard_id, measure_id, orsec_phase)
);
CREATE TABLE measure_responsibilities (
    responsibility_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id uuid NOT NULL REFERENCES plan_versions(version_id) ON DELETE CASCADE,
    measure_id uuid NOT NULL REFERENCES orsec_measures(measure_id) ON DELETE RESTRICT,
    organisation_id uuid NOT NULL REFERENCES organisations(organisation_id) ON DELETE RESTRICT,
    lead_personnel_id uuid REFERENCES personnel(personnel_id) ON DELETE SET NULL,
    substitute_personnel_id uuid REFERENCES personnel(personnel_id) ON DELETE SET NULL,
    orsec_phase varchar(45) NOT NULL CHECK (orsec_phase IN ('emergency','evaluation_monitoring','rehabilitation_reconstruction')),
    contact_procedure text,
    UNIQUE(version_id, measure_id, organisation_id, orsec_phase),
    CHECK (lead_personnel_id IS NULL OR substitute_personnel_id IS NULL OR lead_personnel_id <> substitute_personnel_id)
);
CREATE TABLE plan_measure_tasks (
    task_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id uuid NOT NULL REFERENCES plan_versions(version_id) ON DELETE CASCADE,
    measure_id uuid NOT NULL REFERENCES orsec_measures(measure_id) ON DELETE RESTRICT,
    hazard_id uuid REFERENCES hazard_types(hazard_id) ON DELETE RESTRICT,
    orsec_phase varchar(45) NOT NULL CHECK (orsec_phase IN ('emergency','evaluation_monitoring','rehabilitation_reconstruction')),
    step_number integer NOT NULL CHECK (step_number > 0),
    instruction text NOT NULL CHECK (btrim(instruction) <> ''),
    source_fiche varchar(80)
);
CREATE UNIQUE INDEX plan_task_global_step ON plan_measure_tasks(version_id,measure_id,orsec_phase,step_number) WHERE hazard_id IS NULL;
CREATE UNIQUE INDEX plan_task_hazard_step ON plan_measure_tasks(version_id,measure_id,hazard_id,orsec_phase,step_number) WHERE hazard_id IS NOT NULL;
CREATE TABLE measure_resource_requirements (
    requirement_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id uuid NOT NULL REFERENCES plan_versions(version_id) ON DELETE CASCADE,
    measure_id uuid NOT NULL REFERENCES orsec_measures(measure_id) ON DELETE RESTRICT,
    hazard_id uuid REFERENCES hazard_types(hazard_id) ON DELETE RESTRICT,
    orsec_phase varchar(45) NOT NULL CHECK (orsec_phase IN ('emergency','evaluation_monitoring','rehabilitation_reconstruction')),
    requirement_kind varchar(100) NOT NULL,
    resource_category varchar(120) NOT NULL,
    required_quantity integer CHECK (required_quantity > 0),
    unit varchar(40), source_fiche varchar(80)
    -- NULL required_quantity means that the verified plan does not specify it.
);
CREATE TABLE document_sources (
    document_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id uuid NOT NULL REFERENCES plan_versions(version_id) ON DELETE CASCADE,
    title varchar(240) NOT NULL CHECK (btrim(title) <> ''),
    fiche_code varchar(50), page_range varchar(100),
    local_file_uri text,
    access_level varchar(20) NOT NULL DEFAULT 'internal'
        CHECK (access_level IN ('public','internal','restricted','confidential')),
    validation_status varchar(40) NOT NULL DEFAULT 'unverified',
    checked_at timestamptz
);
CREATE TABLE map_sheets (
    sheet_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id uuid NOT NULL REFERENCES plan_versions(version_id) ON DELETE CASCADE,
    linked_layer_id uuid REFERENCES map_layers(layer_id) ON DELETE SET NULL,
    title varchar(220) NOT NULL CHECK (btrim(title) <> ''),
    fiche_code varchar(50), source_page integer CHECK (source_page > 0),
    local_file_uri text, map_kind varchar(100),
    georeferenced boolean NOT NULL DEFAULT false,
    validation_status varchar(40) NOT NULL DEFAULT 'unverified',
    access_level varchar(20) NOT NULL DEFAULT 'internal'
        CHECK (access_level IN ('public','internal','restricted','confidential')),
    CHECK (NOT georeferenced OR linked_layer_id IS NOT NULL)
);

-- 4. Crisis events and geospatial objects
CREATE TABLE events (
    event_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    hazard_id uuid NOT NULL REFERENCES hazard_types(hazard_id) ON DELETE RESTRICT,
    title varchar(220) NOT NULL CHECK (btrim(title) <> ''),
    description text,
    status varchar(40) NOT NULL DEFAULT 'reported'
        CHECK (status IN ('reported','confirmed','in_progress','resolved','closed','cancelled')),
    severity integer CHECK (severity BETWEEN 1 AND 5),
    crisis_stage varchar(100),
    is_simulation boolean NOT NULL DEFAULT false,
    legacy_orsec_state varchar(80),
    release_authority varchar(160), release_reference varchar(160),
    release_at timestamptz, release_reason text,
    handover text, rex_summary text,
    location_name varchar(180), area varchar(160),
    latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    responsible_role varchar(100),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(event_id, hazard_id),
    CHECK (release_at IS NULL OR (nullif(btrim(release_authority),'') IS NOT NULL AND nullif(btrim(release_reason),'') IS NOT NULL))
);
CREATE TABLE map_features (
    feature_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    layer_id uuid NOT NULL REFERENCES map_layers(layer_id) ON DELETE RESTRICT,
    event_id uuid REFERENCES events(event_id) ON DELETE SET NULL,
    name varchar(200), feature_type varchar(120) NOT NULL,
    geometry_geojson jsonb NOT NULL CHECK (jsonb_typeof(geometry_geojson) = 'object'),
    properties_json jsonb NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(properties_json) = 'object'),
    operational_status varchar(80), observed_at timestamptz, verified_at timestamptz,
    CHECK (geometry_geojson ->> 'type' IN ('Point','MultiPoint','LineString','MultiLineString','Polygon','MultiPolygon','GeometryCollection'))
);
CREATE TABLE feature_observations (
    observation_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    feature_id uuid NOT NULL REFERENCES map_features(feature_id) ON DELETE RESTRICT,
    metric_code varchar(90) NOT NULL CHECK (btrim(metric_code) <> ''),
    metric_value numeric(14,6) NOT NULL,
    unit varchar(40) NOT NULL CHECK (btrim(unit) <> ''),
    classification varchar(90),
    source_name text NOT NULL CHECK (btrim(source_name) <> ''),
    observed_at timestamptz NOT NULL,
    verified_at timestamptz,
    CHECK (upper(metric_code) <> 'NDVI' OR metric_value BETWEEN -1 AND 1)
);
CREATE TABLE module_map_layers (
    map_layer_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    map_id uuid NOT NULL REFERENCES module_maps(map_id) ON DELETE CASCADE,
    layer_id uuid NOT NULL REFERENCES map_layers(layer_id) ON DELETE RESTRICT,
    hazard_id uuid REFERENCES hazard_types(hazard_id) ON DELETE RESTRICT,
    orsec_phase varchar(45) CHECK (orsec_phase IN ('emergency','evaluation_monitoring','rehabilitation_reconstruction')),
    default_visible boolean NOT NULL DEFAULT true,
    display_order integer NOT NULL DEFAULT 0,
    style_json jsonb NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(style_json) = 'object')
);
-- PostgreSQL UNIQUE treats NULLs as different; force uniqueness for all-hazard/all-phase defaults.
CREATE UNIQUE INDEX module_map_layer_scope_unique ON module_map_layers(
    map_id, layer_id,
    coalesce(hazard_id, '00000000-0000-0000-0000-000000000000'::uuid),
    coalesce(orsec_phase,'*')
);
CREATE TABLE reports (
    report_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    reporter_role varchar(100) NOT NULL CHECK (btrim(reporter_role) <> ''),
    report_type varchar(80) NOT NULL, source varchar(160),
    description text NOT NULL CHECK (btrim(description) <> ''),
    status varchar(40) NOT NULL DEFAULT 'submitted',
    location_name varchar(200),
    latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    observed_at timestamptz NOT NULL DEFAULT now()
);

-- 5. Human-controlled plan activation, response command and missions
CREATE TABLE plan_activations (
    activation_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL,
    version_id uuid NOT NULL REFERENCES plan_versions(version_id) ON DELETE RESTRICT,
    hazard_id uuid NOT NULL REFERENCES hazard_types(hazard_id) ON DELETE RESTRICT,
    activation_mode varchar(20) NOT NULL CHECK (activation_mode IN ('recommended','full','manual')),
    orsec_phase varchar(45) NOT NULL CHECK (orsec_phase IN ('emergency','evaluation_monitoring','rehabilitation_reconstruction')),
    state varchar(30) NOT NULL DEFAULT 'draft' CHECK (state IN ('draft','pre_alert','active','lifted','cancelled')),
    decided_by_role varchar(120), decided_at timestamptz,
    decision_reason text, lifted_at timestamptz,
    CONSTRAINT activation_event_hazard_fk FOREIGN KEY(event_id,hazard_id)
        REFERENCES events(event_id,hazard_id) ON DELETE RESTRICT,
    CHECK (state NOT IN ('active','lifted') OR (
        nullif(btrim(decided_by_role),'') IS NOT NULL AND decided_at IS NOT NULL AND
        nullif(btrim(decision_reason),'') IS NOT NULL)),
    CHECK (activation_mode <> 'full' OR nullif(btrim(decision_reason),'') IS NOT NULL),
    CHECK (state <> 'lifted' OR lifted_at IS NOT NULL)
);
CREATE UNIQUE INDEX one_open_activation_per_event ON plan_activations(event_id) WHERE state IN ('draft','pre_alert','active');
CREATE TABLE activation_measures (
    activation_id uuid NOT NULL REFERENCES plan_activations(activation_id) ON DELETE CASCADE,
    measure_id uuid NOT NULL REFERENCES orsec_measures(measure_id) ON DELETE RESTRICT,
    decision_status varchar(20) NOT NULL DEFAULT 'pending'
        CHECK (decision_status IN ('pending','activated','not_activated')),
    decision_reason text, decided_by_role varchar(120), decided_at timestamptz,
    PRIMARY KEY(activation_id,measure_id),
    CHECK ((decision_status = 'pending' AND decided_at IS NULL AND decided_by_role IS NULL)
           OR (decision_status <> 'pending' AND decided_at IS NOT NULL
               AND nullif(btrim(decided_by_role),'') IS NOT NULL
               AND nullif(btrim(decision_reason),'') IS NOT NULL))
);
CREATE TABLE command_posts (
    post_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    activation_id uuid NOT NULL REFERENCES plan_activations(activation_id) ON DELETE RESTRICT,
    leader_personnel_id uuid REFERENCES personnel(personnel_id) ON DELETE SET NULL,
    post_type varchar(20) NOT NULL CHECK (post_type IN ('PCF','PCO','LOGISTICS_BASE','OTHER')),
    location_name varchar(200),
    operational_status varchar(40) NOT NULL DEFAULT 'planned',
    responsibilities text,
    UNIQUE(activation_id, post_type)
);
CREATE TABLE missions (
    mission_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    plan_id uuid REFERENCES emergency_plans(plan_id) ON DELETE SET NULL,
    activation_id uuid REFERENCES plan_activations(activation_id) ON DELETE RESTRICT,
    measure_id uuid REFERENCES orsec_measures(measure_id) ON DELETE RESTRICT,
    template_task_id uuid REFERENCES plan_measure_tasks(task_id) ON DELETE SET NULL,
    owner_role varchar(100),
    title varchar(220) NOT NULL CHECK (btrim(title) <> ''),
    objective text,
    status varchar(40) NOT NULL DEFAULT 'planned'
        CHECK (status IN ('planned','assigned','in_progress','completed','cancelled')),
    priority varchar(20) NOT NULL DEFAULT 'normal'
        CHECK (priority IN ('low','normal','high','critical')),
    people_required integer CHECK (people_required >= 0),
    result text, report text, departure timestamptz, arrival timestamptz,
    CHECK (arrival IS NULL OR departure IS NULL OR arrival >= departure)
);
CREATE TABLE mission_teams (
    mission_id uuid NOT NULL REFERENCES missions(mission_id) ON DELETE CASCADE,
    team_id uuid NOT NULL REFERENCES teams(team_id) ON DELETE RESTRICT,
    assignment_status varchar(30) NOT NULL DEFAULT 'assigned'
        CHECK (assignment_status IN ('assigned','accepted','deployed','completed','cancelled')),
    PRIMARY KEY(mission_id,team_id)
);
CREATE TABLE mission_resources (
    mission_id uuid NOT NULL REFERENCES missions(mission_id) ON DELETE CASCADE,
    resource_id uuid NOT NULL REFERENCES resources(resource_id) ON DELETE RESTRICT,
    quantity integer NOT NULL CHECK (quantity > 0),
    allocation_status varchar(30) NOT NULL DEFAULT 'planned'
        CHECK (allocation_status IN ('planned','reserved','in_use','released','cancelled')),
    PRIMARY KEY(mission_id,resource_id)
);
CREATE TABLE roads (
    road_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    map_feature_id uuid REFERENCES map_features(feature_id) ON DELETE SET NULL,
    event_id uuid REFERENCES events(event_id) ON DELETE SET NULL,
    mission_id uuid REFERENCES missions(mission_id) ON DELETE SET NULL,
    team_id uuid REFERENCES teams(team_id) ON DELETE SET NULL,
    osm_id varchar(100), name varchar(200),
    status varchar(40) NOT NULL DEFAULT 'open'
        CHECK (status IN ('open','restricted','blocked','unknown')),
    cause varchar(160), alternative text, location_name varchar(200), area varchar(160),
    latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    CHECK (nullif(btrim(name),'') IS NOT NULL OR nullif(btrim(osm_id),'') IS NOT NULL OR map_feature_id IS NOT NULL)
);
CREATE UNIQUE INDEX roads_global_osm_unique ON roads(osm_id) WHERE event_id IS NULL AND osm_id IS NOT NULL;
CREATE UNIQUE INDEX roads_event_osm_unique ON roads(event_id,osm_id) WHERE event_id IS NOT NULL AND osm_id IS NOT NULL;

-- 6. Population, verified capacities and evacuation
CREATE TABLE health_facilities (
    facility_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organisation_id uuid REFERENCES organisations(organisation_id) ON DELETE SET NULL,
    owner_role varchar(100),
    name varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    specialty varchar(120),
    status varchar(30) NOT NULL DEFAULT 'unverified'
        CHECK (status IN ('open','closed','full','unverified')),
    capacity integer NOT NULL DEFAULT 0 CHECK (capacity >= 0),
    occupied integer NOT NULL DEFAULT 0 CHECK (occupied >= 0),
    triage_capacity integer NOT NULL DEFAULT 0 CHECK (triage_capacity >= 0),
    triage_occupied integer NOT NULL DEFAULT 0 CHECK (triage_occupied >= 0),
    capacity_verified_at timestamptz,
    responsible varchar(180), location_name varchar(200),
    latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    CHECK (occupied <= capacity), CHECK (triage_occupied <= triage_capacity)
);
CREATE TABLE shelters (
    shelter_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organisation_id uuid REFERENCES organisations(organisation_id) ON DELETE SET NULL,
    owner_role varchar(100),
    name varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    status varchar(30) NOT NULL DEFAULT 'unverified'
        CHECK (status IN ('open','closed','full','unverified')),
    capacity integer NOT NULL DEFAULT 0 CHECK (capacity >= 0),
    verified_usable_capacity integer NOT NULL DEFAULT 0 CHECK (verified_usable_capacity >= 0),
    occupied integer NOT NULL DEFAULT 0 CHECK (occupied >= 0),
    beds integer NOT NULL DEFAULT 0 CHECK (beds >= 0),
    water boolean NOT NULL DEFAULT false,
    food boolean NOT NULL DEFAULT false,
    sanitation boolean NOT NULL DEFAULT false,
    energy boolean NOT NULL DEFAULT false,
    security boolean NOT NULL DEFAULT false,
    medical_equipment boolean NOT NULL DEFAULT false,
    capacity_verified_at timestamptz, authorised_at timestamptz,
    responsible varchar(180), location_name varchar(200),
    latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    CHECK (verified_usable_capacity <= capacity),
    CHECK (occupied <= verified_usable_capacity),
    CHECK (verified_usable_capacity = 0 OR (capacity_verified_at IS NOT NULL AND authorised_at IS NOT NULL))
);
CREATE TABLE victims (
    victim_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    mission_id uuid REFERENCES missions(mission_id) ON DELETE SET NULL,
    team_id uuid REFERENCES teams(team_id) ON DELETE SET NULL,
    anonymous_case_code varchar(100) NOT NULL UNIQUE CHECK (btrim(anonymous_case_code) <> ''),
    status varchar(50) NOT NULL DEFAULT 'identified',
    age integer CHECK (age BETWEEN 0 AND 125),
    sex varchar(30), triage varchar(60), needs varchar(240),
    injuries text, treatment_status varchar(90), transport_status varchar(90),
    assessed_at timestamptz, location_name varchar(180),
    latitude numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    UNIQUE(victim_id,event_id)
);
CREATE TABLE admissions (
    admission_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    mission_id uuid REFERENCES missions(mission_id) ON DELETE SET NULL,
    facility_id uuid REFERENCES health_facilities(facility_id) ON DELETE RESTRICT,
    shelter_id uuid REFERENCES shelters(shelter_id) ON DELETE RESTRICT,
    admitted_count integer NOT NULL CHECK (admitted_count > 0),
    status varchar(30) NOT NULL DEFAULT 'planned'
        CHECK (status IN ('planned','admitted','discharged','cancelled')),
    created_by_role varchar(100) NOT NULL CHECK (btrim(created_by_role) <> ''),
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT admission_exactly_one_destination CHECK (num_nonnulls(facility_id,shelter_id) = 1),
    UNIQUE(admission_id,event_id)
);
CREATE TABLE admission_victims (
    admission_id uuid NOT NULL REFERENCES admissions(admission_id) ON DELETE CASCADE,
    victim_id uuid NOT NULL REFERENCES victims(victim_id) ON DELETE RESTRICT,
    PRIMARY KEY(admission_id,victim_id)
);
CREATE TABLE evacuations (
    evacuation_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    shelter_id uuid REFERENCES shelters(shelter_id) ON DELETE SET NULL,
    zone_feature_id uuid REFERENCES map_features(feature_id) ON DELETE SET NULL,
    gathering_feature_id uuid REFERENCES map_features(feature_id) ON DELETE SET NULL,
    route_feature_id uuid REFERENCES map_features(feature_id) ON DELETE SET NULL,
    status varchar(30) NOT NULL DEFAULT 'planned'
        CHECK (status IN ('planned','ordered','in_progress','completed','cancelled')),
    population_to_evacuate integer NOT NULL DEFAULT 0 CHECK (population_to_evacuate >= 0),
    people_arrived integer NOT NULL DEFAULT 0 CHECK (people_arrived >= 0),
    order_reference varchar(160), gathering_point varchar(220), route text, transport varchar(160),
    CHECK (people_arrived <= population_to_evacuate)
);

-- 7. Messages / alerts and fully traceable acknowledgements
CREATE TABLE messages (
    message_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid REFERENCES events(event_id) ON DELETE RESTRICT,
    mission_id uuid REFERENCES missions(mission_id) ON DELETE SET NULL,
    sender_role varchar(100) NOT NULL CHECK (btrim(sender_role) <> ''),
    category varchar(70) NOT NULL,
    title varchar(240) NOT NULL CHECK (btrim(title) <> ''),
    body text NOT NULL CHECK (btrim(body) <> ''),
    priority varchar(20) NOT NULL DEFAULT 'normal'
        CHECK (priority IN ('low','normal','high','critical')),
    ack_required boolean NOT NULL DEFAULT false,
    due_at timestamptz,
    reply_to_id uuid REFERENCES messages(message_id) ON DELETE SET NULL,
    correction_of_id uuid REFERENCES messages(message_id) ON DELETE SET NULL,
    forward_of_id uuid REFERENCES messages(message_id) ON DELETE SET NULL,
    reminder_of_id uuid REFERENCES messages(message_id) ON DELETE SET NULL,
    escalation_of_id uuid REFERENCES messages(message_id) ON DELETE SET NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE alerts (
    alert_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    message_id uuid UNIQUE REFERENCES messages(message_id) ON DELETE SET NULL,
    owner_role varchar(100),
    title varchar(220) NOT NULL CHECK (btrim(title) <> ''),
    description text,
    priority varchar(20) NOT NULL DEFAULT 'high'
        CHECK (priority IN ('low','normal','high','critical')),
    status varchar(40) NOT NULL DEFAULT 'active'
        CHECK (status IN ('draft','active','lifted','cancelled')),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE message_recipients (
    recipient_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    message_id uuid NOT NULL REFERENCES messages(message_id) ON DELETE RESTRICT,
    personnel_id uuid REFERENCES personnel(personnel_id) ON DELETE RESTRICT,
    team_id uuid REFERENCES teams(team_id) ON DELETE RESTRICT,
    substitute_personnel_id uuid REFERENCES personnel(personnel_id) ON DELETE SET NULL,
    recipient_role varchar(100),
    status varchar(30) NOT NULL DEFAULT 'created'
        CHECK (status IN ('created','queued','sent','received','opened','acknowledged','departed','arrived','failed','substitute_contacted')),
    next_reminder_at timestamptz,
    CHECK (num_nonnulls(personnel_id,team_id,recipient_role) >= 1),
    CHECK (personnel_id IS NULL OR substitute_personnel_id IS NULL OR personnel_id <> substitute_personnel_id)
);
CREATE UNIQUE INDEX recipient_message_person_unique ON message_recipients(message_id,personnel_id) WHERE personnel_id IS NOT NULL;
CREATE UNIQUE INDEX recipient_message_team_unique ON message_recipients(message_id,team_id) WHERE team_id IS NOT NULL;
CREATE TABLE message_receipts (
    receipt_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    recipient_id uuid NOT NULL REFERENCES message_recipients(recipient_id) ON DELETE RESTRICT,
    stage varchar(30) NOT NULL CHECK (stage IN ('created','queued','sent','received','opened','acknowledged','departed','arrived','failed','substitute_contacted')),
    recorded_by_role varchar(100) NOT NULL CHECK (btrim(recorded_by_role) <> ''),
    note text,
    recorded_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(recipient_id,stage)
);

-- 8. Exercising, rule-driven recommendations, journal and optional sync queue
CREATE TABLE exercises (
    exercise_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    run_id varchar(120) NOT NULL UNIQUE CHECK (btrim(run_id) <> ''),
    scenario text NOT NULL CHECK (btrim(scenario) <> ''),
    status varchar(40) NOT NULL DEFAULT 'planned',
    current_step integer NOT NULL DEFAULT 0 CHECK (current_step >= 0),
    started_by_role varchar(100), started_at timestamptz
);
CREATE TABLE exercise_acknowledgements (
    exercise_id uuid NOT NULL REFERENCES exercises(exercise_id) ON DELETE CASCADE,
    role varchar(100) NOT NULL CHECK (btrim(role) <> ''),
    ready_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY(exercise_id,role)
);
CREATE TABLE exercise_injections (
    injection_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    exercise_id uuid NOT NULL REFERENCES exercises(exercise_id) ON DELETE CASCADE,
    problem_type varchar(100) NOT NULL,
    target_type varchar(100) NOT NULL,
    target_id uuid,
    effect_json jsonb NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(effect_json) = 'object'),
    injected_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE team_equipment_checks (
    equipment_check_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    exercise_id uuid NOT NULL REFERENCES exercises(exercise_id) ON DELETE CASCADE,
    team_id uuid NOT NULL REFERENCES teams(team_id) ON DELETE RESTRICT,
    resource_id uuid NOT NULL REFERENCES resources(resource_id) ON DELETE RESTRICT,
    required_quantity integer NOT NULL CHECK (required_quantity >= 0),
    brought_quantity integer NOT NULL CHECK (brought_quantity >= 0),
    checked_by_role varchar(100), checked_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE recommendations (
    recommendation_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    mission_id uuid REFERENCES missions(mission_id) ON DELETE SET NULL,
    recommendation_type varchar(100) NOT NULL,
    basis_reference text,
    inventory_checked_at timestamptz,
    calculations_json jsonb NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(calculations_json) = 'object'),
    proposal text NOT NULL CHECK (btrim(proposal) <> ''),
    status varchar(30) NOT NULL DEFAULT 'proposed'
        CHECK (status IN ('proposed','approved','rejected','superseded')),
    decided_by_role varchar(100), decided_at timestamptz,
    CHECK (status NOT IN ('approved','rejected') OR
           (nullif(btrim(decided_by_role),'') IS NOT NULL AND decided_at IS NOT NULL))
);
CREATE TABLE crisis_timeline_entries (
    entry_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    entry_sequence bigint NOT NULL CHECK (entry_sequence > 0),
    event_id uuid NOT NULL REFERENCES events(event_id) ON DELETE RESTRICT,
    actor_role varchar(100) NOT NULL CHECK (btrim(actor_role) <> ''),
    action varchar(120) NOT NULL CHECK (btrim(action) <> ''),
    subject text,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    previous_hash varchar(64),
    hash varchar(64) NOT NULL CHECK (hash ~ '^[0-9a-f]{64}$'),
    UNIQUE(event_id, hash),
    UNIQUE(event_id, entry_sequence)
);
CREATE TABLE sync_outbox (
    change_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    entity_name varchar(120) NOT NULL CHECK (btrim(entity_name) <> ''),
    entity_id uuid NOT NULL,
    operation varchar(15) NOT NULL CHECK (operation IN ('INSERT','UPDATE','DELETE')),
    payload_json jsonb NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(payload_json) = 'object'),
    sync_status varchar(30) NOT NULL DEFAULT 'pending'
        CHECK (sync_status IN ('pending','sending','synced','failed')),
    created_at timestamptz NOT NULL DEFAULT now(), synced_at timestamptz,
    CHECK (sync_status <> 'synced' OR synced_at IS NOT NULL)
);

-- 9. Triggers and business functions: no automatic issuance of emergency orders.
-- Ensure each software module has exactly one map container (layers remain configurable).
CREATE FUNCTION fn_create_module_map() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO module_maps(module_id,title) VALUES (NEW.module_id, NEW.name || ' map');
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_create_module_map AFTER INSERT ON modules
FOR EACH ROW EXECUTE FUNCTION fn_create_module_map();

CREATE FUNCTION fn_touch_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN NEW.updated_at := now(); RETURN NEW; END; $$;
CREATE TRIGGER trg_module_records_timestamp BEFORE UPDATE ON module_records
FOR EACH ROW EXECUTE FUNCTION fn_touch_updated_at();
CREATE TRIGGER trg_module_maps_timestamp BEFORE UPDATE ON module_maps
FOR EACH ROW EXECUTE FUNCTION fn_touch_updated_at();

-- Field checks are immutable observations until an authorised operator explicitly
-- applies them using apply_resource_check(). Application permissions must enforce
-- the approval. Direct inventory edits are possible only for privileged roles.
CREATE FUNCTION fn_resource_check_is_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (to_jsonb(OLD) - 'applied_at' - 'applied_by_role') IS DISTINCT FROM
       (to_jsonb(NEW) - 'applied_at' - 'applied_by_role') THEN
        RAISE EXCEPTION 'A submitted verification is immutable' USING ERRCODE='55000';
    END IF;
    IF OLD.applied_at IS NOT NULL AND (NEW.applied_at IS DISTINCT FROM OLD.applied_at OR
        NEW.applied_by_role IS DISTINCT FROM OLD.applied_by_role) THEN
        RAISE EXCEPTION 'Applied verification cannot be changed' USING ERRCODE='55000';
    END IF;
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_resource_check_immutable BEFORE UPDATE ON resource_checks
FOR EACH ROW EXECUTE FUNCTION fn_resource_check_is_immutable();

-- Reject manual edits to "committed" that would undercount confirmed reservations.
CREATE FUNCTION fn_guard_resource_commitments() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE active_reservations bigint;
BEGIN
    SELECT coalesce(sum(quantity),0) INTO active_reservations FROM mission_resources
    WHERE resource_id=NEW.resource_id AND allocation_status IN ('reserved','in_use');
    IF NEW.committed_quantity < active_reservations THEN
       RAISE EXCEPTION 'Committed count cannot fall below % assigned mission units', active_reservations
           USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END; $$;
-- Created after mission_resources (the referenced table exists by this point).
CREATE TRIGGER trg_guard_resource_commitments BEFORE UPDATE ON resources
FOR EACH ROW EXECUTE FUNCTION fn_guard_resource_commitments();

CREATE FUNCTION apply_resource_check(p_check_id uuid, p_approved_by varchar) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE c resource_checks%ROWTYPE; r resources%ROWTYPE;
BEGIN
    IF nullif(btrim(p_approved_by),'') IS NULL THEN
        RAISE EXCEPTION 'Approving role must be supplied' USING ERRCODE='23514';
    END IF;
    SELECT * INTO c FROM resource_checks WHERE check_id=p_check_id FOR UPDATE;
    IF NOT FOUND OR c.applied_at IS NOT NULL THEN
        RAISE EXCEPTION 'Resource check not found or already applied' USING ERRCODE='23514';
    END IF;
    SELECT * INTO r FROM resources WHERE resource_id=c.resource_id FOR UPDATE;
    IF r.last_verified_at IS NOT NULL AND r.last_verified_at > c.verified_at THEN
        RAISE EXCEPTION 'Cannot apply an older resource verification over a newer one' USING ERRCODE='23514';
    END IF;
    IF c.available_quantity+c.committed_quantity+c.unavailable_quantity <> r.total_quantity THEN
        RAISE EXCEPTION 'Verified breakdown must add up to registered inventory total (%)',r.total_quantity USING ERRCODE='23514';
    END IF;
    UPDATE resources SET available_quantity=c.available_quantity,
        committed_quantity=c.committed_quantity, unavailable_quantity=c.unavailable_quantity,
        condition_notes=c.condition_notes, unavailability_reason=c.unavailability_reason,
        last_verified_at=c.verified_at,verified_by_role=c.verified_by_role
    WHERE resource_id=c.resource_id;
    UPDATE resource_checks SET applied_at=now(),applied_by_role=p_approved_by
    WHERE check_id=p_check_id;
END; $$;

-- Reconcile actual mission reservations with resource availability atomically.
-- The "committed_quantity" may also include externally committed resources.
-- First raise the stock for an old allocation, then consume stock for the new one.
CREATE FUNCTION fn_apply_resource_delta(p_resource uuid, p_delta integer)
RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    -- positive delta -> reserve; negative delta -> release
    IF p_delta = 0 THEN RETURN; END IF;
    UPDATE resources
       SET available_quantity = available_quantity - p_delta,
           committed_quantity = committed_quantity + p_delta
     WHERE resource_id = p_resource
       AND available_quantity >= greatest(p_delta,0)
       AND committed_quantity >= greatest(-p_delta,0);
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Resource % cannot reserve/release % units (insufficient verified availability or commitment)',
            p_resource, p_delta USING ERRCODE = '23514';
    END IF;
END; $$;
CREATE FUNCTION fn_mission_resource_balance() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE old_n integer := 0; new_n integer := 0;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        IF OLD.allocation_status IN ('reserved','in_use') THEN old_n := OLD.quantity; END IF;
    END IF;
    IF TG_OP <> 'DELETE' THEN
        IF NEW.allocation_status IN ('reserved','in_use') THEN new_n := NEW.quantity; END IF;
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.resource_id <> OLD.resource_id THEN
        -- Lock both resources in ID order to minimise deadlock risk when moving allocations.
        PERFORM 1 FROM resources WHERE resource_id IN (OLD.resource_id,NEW.resource_id)
          ORDER BY resource_id FOR UPDATE;
        PERFORM fn_apply_resource_delta(OLD.resource_id, -old_n);
        PERFORM fn_apply_resource_delta(NEW.resource_id, new_n);
    ELSE
        PERFORM fn_apply_resource_delta(
           CASE WHEN TG_OP = 'DELETE' THEN OLD.resource_id ELSE NEW.resource_id END,
           new_n - old_n);
    END IF;
    RETURN NULL;
END; $$;
CREATE TRIGGER trg_mission_resource_balance AFTER INSERT OR UPDATE OR DELETE ON mission_resources
FOR EACH ROW EXECUTE FUNCTION fn_mission_resource_balance();

-- Atomic capacity management: only admissions whose status is 'admitted' occupy a place.
-- Existing occupied counts represent baseline occupancy at deployment time.
CREATE FUNCTION fn_change_destination_capacity(p_facility uuid, p_shelter uuid, p_delta integer)
RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    IF p_delta = 0 THEN RETURN; END IF;
    IF p_facility IS NOT NULL THEN
        UPDATE health_facilities SET occupied = occupied + p_delta
         WHERE facility_id = p_facility AND occupied + p_delta >= 0
           AND occupied + p_delta <= capacity
           AND (p_delta < 0 OR (status = 'open' AND capacity_verified_at IS NOT NULL));
        IF NOT FOUND THEN RAISE EXCEPTION 'No verified medical capacity at facility %', p_facility USING ERRCODE='23514'; END IF;
    ELSE
        UPDATE shelters SET occupied = occupied + p_delta
         WHERE shelter_id = p_shelter AND occupied + p_delta >= 0
           AND occupied + p_delta <= verified_usable_capacity
           AND (p_delta < 0 OR (status = 'open' AND authorised_at IS NOT NULL
                                 AND capacity_verified_at IS NOT NULL));
        IF NOT FOUND THEN RAISE EXCEPTION 'No authorised, verified accommodation capacity at shelter %', p_shelter USING ERRCODE='23514'; END IF;
    END IF;
END; $$;
CREATE FUNCTION fn_admission_capacity_balance() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE old_n integer := 0; new_n integer := 0;
BEGIN
    IF TG_OP <> 'INSERT' AND OLD.status = 'admitted' THEN old_n := OLD.admitted_count; END IF;
    IF TG_OP <> 'DELETE' AND NEW.status = 'admitted' THEN new_n := NEW.admitted_count; END IF;
    IF TG_OP = 'UPDATE' AND
       (OLD.facility_id IS DISTINCT FROM NEW.facility_id OR OLD.shelter_id IS DISTINCT FROM NEW.shelter_id) THEN
        -- Lock destination rows before moving capacity. Changes are transactional.
        PERFORM 1 FROM health_facilities WHERE facility_id IN (OLD.facility_id, NEW.facility_id)
          ORDER BY facility_id FOR UPDATE;
        PERFORM 1 FROM shelters WHERE shelter_id IN (OLD.shelter_id, NEW.shelter_id)
          ORDER BY shelter_id FOR UPDATE;
        PERFORM fn_change_destination_capacity(OLD.facility_id, OLD.shelter_id, -old_n);
        PERFORM fn_change_destination_capacity(NEW.facility_id, NEW.shelter_id, new_n);
    ELSE
        PERFORM fn_change_destination_capacity(
            CASE WHEN TG_OP = 'DELETE' THEN OLD.facility_id ELSE NEW.facility_id END,
            CASE WHEN TG_OP = 'DELETE' THEN OLD.shelter_id ELSE NEW.shelter_id END,
            new_n - old_n);
    END IF;
    RETURN NULL;
END; $$;
CREATE TRIGGER trg_admission_capacity AFTER INSERT OR UPDATE OR DELETE ON admissions
FOR EACH ROW EXECUTE FUNCTION fn_admission_capacity_balance();

-- Prevent one person from being simultaneously admitted to two destinations;
-- require the victim and the admission to concern the same crisis event.
CREATE FUNCTION fn_validate_admission_victim() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE admission_event uuid; victim_event uuid; admitted_status varchar(30); capacity_count integer; assigned_count bigint;
BEGIN
    SELECT event_id, status, admitted_count INTO admission_event, admitted_status, capacity_count
    FROM admissions WHERE admission_id = NEW.admission_id FOR UPDATE;
    SELECT event_id INTO victim_event FROM victims WHERE victim_id = NEW.victim_id FOR UPDATE;
    IF admission_event <> victim_event THEN
        RAISE EXCEPTION 'Admission and victim must belong to the same crisis event' USING ERRCODE='23514';
    END IF;
    SELECT count(*) INTO assigned_count FROM admission_victims WHERE admission_id = NEW.admission_id;
    IF TG_OP = 'UPDATE' AND OLD.admission_id = NEW.admission_id THEN
        assigned_count := assigned_count - 1;
    END IF;
    IF assigned_count >= capacity_count THEN
        RAISE EXCEPTION 'Cannot link more victims than admitted_count of admission %', NEW.admission_id USING ERRCODE='23514';
    END IF;
    IF admitted_status = 'admitted' AND EXISTS (
        SELECT 1 FROM admission_victims av JOIN admissions a ON a.admission_id=av.admission_id
         WHERE av.victim_id = NEW.victim_id AND a.status='admitted' AND av.admission_id <> NEW.admission_id
    ) THEN RAISE EXCEPTION 'Victim % already has an active admission', NEW.victim_id USING ERRCODE='23505'; END IF;
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_validate_admission_victim BEFORE INSERT OR UPDATE ON admission_victims
FOR EACH ROW EXECUTE FUNCTION fn_validate_admission_victim();

-- Verified capacities may be manually corrected, but occupancy must not be
-- lowered beneath active admissions already recorded in the database.
CREATE FUNCTION fn_guard_occupied_capacity() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE assigned_count bigint;
BEGIN
    IF TG_TABLE_NAME='shelters' THEN
        SELECT coalesce(sum(admitted_count),0) INTO assigned_count FROM admissions
        WHERE shelter_id=NEW.shelter_id AND status='admitted';
    ELSE
        SELECT coalesce(sum(admitted_count),0) INTO assigned_count FROM admissions
        WHERE facility_id=NEW.facility_id AND status='admitted';
    END IF;
    IF NEW.occupied < assigned_count THEN
        RAISE EXCEPTION 'Occupied count cannot be lower than % active admitted places',assigned_count USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_shelter_occupied_guard BEFORE UPDATE ON shelters
FOR EACH ROW EXECUTE FUNCTION fn_guard_occupied_capacity();
CREATE TRIGGER trg_facility_occupied_guard BEFORE UPDATE ON health_facilities
FOR EACH ROW EXECUTE FUNCTION fn_guard_occupied_capacity();

-- Guard against changing admitted_count below the number of linked people, and
-- changing an already linked admission to a different crisis event.
CREATE FUNCTION fn_validate_admission_update() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE links bigint;
BEGIN
    SELECT count(*) INTO links FROM admission_victims WHERE admission_id = NEW.admission_id;
    IF NEW.admitted_count < links THEN
        RAISE EXCEPTION 'admitted_count below linked victim count' USING ERRCODE='23514';
    END IF;
    IF NEW.event_id IS DISTINCT FROM OLD.event_id AND links > 0 THEN
        RAISE EXCEPTION 'Cannot change event of an admission with linked victims' USING ERRCODE='23514';
    END IF;
    IF NEW.status = 'admitted' AND OLD.status <> 'admitted' THEN
        PERFORM 1 FROM victims WHERE victim_id IN (
            SELECT victim_id FROM admission_victims WHERE admission_id=NEW.admission_id
        ) ORDER BY victim_id FOR UPDATE;
    END IF;
    IF NEW.status = 'admitted' AND OLD.status <> 'admitted' AND EXISTS (
        SELECT 1 FROM admission_victims av
        JOIN admission_victims other_av ON av.victim_id=other_av.victim_id AND av.admission_id<>other_av.admission_id
        JOIN admissions other_ad ON other_ad.admission_id=other_av.admission_id
        WHERE av.admission_id=NEW.admission_id AND other_ad.status='admitted'
    ) THEN RAISE EXCEPTION 'One or more victims already admitted elsewhere' USING ERRCODE='23505'; END IF;
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_validate_admission_update BEFORE UPDATE ON admissions
FOR EACH ROW EXECUTE FUNCTION fn_validate_admission_update();

-- Alert delivery history has stages, but RECEIVED is not ACKNOWLEDGED.
-- This trigger updates recipient status only after a receipt is explicitly recorded.
CREATE FUNCTION fn_advance_message_receipt() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE old_stage varchar(30); old_rank integer; new_rank integer;
BEGIN
    SELECT status INTO old_stage FROM message_recipients
      WHERE recipient_id = NEW.recipient_id FOR UPDATE;
    old_rank := array_position(ARRAY['created','queued','sent','received','opened','acknowledged','departed','arrived'],old_stage);
    new_rank := array_position(ARRAY['created','queued','sent','received','opened','acknowledged','departed','arrived'],NEW.stage);
    IF NEW.stage NOT IN ('failed','substitute_contacted') THEN
        IF old_stage = 'failed' OR (old_rank IS NOT NULL AND new_rank < old_rank) THEN
            RAISE EXCEPTION 'Invalid message status regression % to %',old_stage,NEW.stage USING ERRCODE='23514';
        END IF;
    END IF;
    UPDATE message_recipients SET status=NEW.stage WHERE recipient_id=NEW.recipient_id;
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_message_receipt_progress BEFORE INSERT ON message_receipts
FOR EACH ROW EXECUTE FUNCTION fn_advance_message_receipt();
CREATE FUNCTION fn_prevent_receipt_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Receipt history is append-only; insert a new stage' USING ERRCODE='55000'; END; $$;
CREATE TRIGGER trg_receipt_append_only BEFORE UPDATE OR DELETE ON message_receipts
FOR EACH ROW EXECUTE FUNCTION fn_prevent_receipt_change();

-- Decisions are frozen once an activation leaves its preparation states.
CREATE FUNCTION fn_guard_activation_measure_edit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE this_state varchar(30);
BEGIN
    SELECT state INTO this_state FROM plan_activations
      WHERE activation_id=CASE WHEN TG_OP='DELETE' THEN OLD.activation_id ELSE NEW.activation_id END
      FOR UPDATE;
    IF TG_OP='UPDATE' AND (NEW.activation_id IS DISTINCT FROM OLD.activation_id OR
        NEW.measure_id IS DISTINCT FROM OLD.measure_id) THEN
        RAISE EXCEPTION 'Activation/measure identity cannot be edited' USING ERRCODE='23514';
    END IF;
    IF this_state NOT IN ('draft','pre_alert') THEN
       RAISE EXCEPTION 'Activation decisions cannot be edited after activation' USING ERRCODE='23514';
    END IF;
    RETURN CASE WHEN TG_OP='DELETE' THEN OLD ELSE NEW END;
END; $$;
CREATE TRIGGER trg_guard_activation_measure_edit BEFORE INSERT OR UPDATE OR DELETE ON activation_measures
FOR EACH ROW EXECUTE FUNCTION fn_guard_activation_measure_edit();

-- A mission may only be assigned to an activation from the same event. If the
-- activation is active, the measure must have been activated by a human decision.
CREATE FUNCTION fn_validate_mission_context() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE a_event uuid; a_state varchar(30); a_version uuid; t_measure uuid; t_version uuid;
BEGIN
    IF NEW.activation_id IS NOT NULL THEN
        SELECT event_id, state, version_id INTO a_event,a_state,a_version
          FROM plan_activations WHERE activation_id=NEW.activation_id;
        IF a_event IS DISTINCT FROM NEW.event_id THEN
            RAISE EXCEPTION 'Mission event does not match ORSEC activation' USING ERRCODE='23514';
        END IF;
        IF NEW.measure_id IS NOT NULL AND a_state = 'active' AND NOT EXISTS (
            SELECT 1 FROM activation_measures WHERE activation_id=NEW.activation_id
              AND measure_id=NEW.measure_id AND decision_status='activated'
        ) THEN RAISE EXCEPTION 'Mission measure was not activated' USING ERRCODE='23514'; END IF;
    END IF;
    IF NEW.template_task_id IS NOT NULL THEN
        SELECT measure_id,version_id INTO t_measure,t_version
        FROM plan_measure_tasks WHERE task_id=NEW.template_task_id;
        IF NEW.measure_id IS DISTINCT FROM t_measure THEN
            RAISE EXCEPTION 'Template task measure differs from mission measure' USING ERRCODE='23514';
        END IF;
        IF NEW.activation_id IS NOT NULL AND t_version IS DISTINCT FROM a_version THEN
            RAISE EXCEPTION 'Template task version differs from activated plan' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_validate_mission_context BEFORE INSERT OR UPDATE ON missions
FOR EACH ROW EXECUTE FUNCTION fn_validate_mission_context();

-- Preparation is only advisory and records every measure as pending; never
-- silently auto-activates anything (including in FULL mode).
CREATE FUNCTION prepare_activation_measures(p_activation_id uuid) RETURNS integer
LANGUAGE plpgsql AS $$
DECLARE count_new integer;
BEGIN
    PERFORM 1 FROM plan_activations WHERE activation_id=p_activation_id AND state IN ('draft','pre_alert') FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Activation missing or no longer editable' USING ERRCODE='23514'; END IF;
    INSERT INTO activation_measures(activation_id,measure_id,decision_status)
    SELECT p_activation_id, measure_id, 'pending' FROM orsec_measures WHERE is_active
    ON CONFLICT (activation_id,measure_id) DO NOTHING;
    GET DIAGNOSTICS count_new = ROW_COUNT;
    RETURN count_new;
END; $$;

-- View the matrix suggested by Fiche 02 for an activation. Unlisted rows are
-- UNKNOWN (not false/omitted) and need explicit operator review.
CREATE FUNCTION suggested_activation_measures(p_activation_id uuid)
RETURNS TABLE(measure_id uuid, measure_code varchar, measure_name varchar,
              recommended boolean, source_reference text)
LANGUAGE sql STABLE AS $$
 SELECT m.measure_id,m.code,m.name,r.recommended,r.source_reference
 FROM plan_activations a
 JOIN orsec_measures m ON m.is_active
 LEFT JOIN plan_measure_rules r ON r.version_id=a.version_id AND r.hazard_id=a.hazard_id
                                AND r.orsec_phase=a.orsec_phase AND r.measure_id=m.measure_id
 WHERE a.activation_id=p_activation_id ORDER BY m.code;
$$;

-- Record each individual decision with a role and a justification. This is not
-- an authentication mechanism; access must be granted to authorised DB principals.
CREATE FUNCTION record_activation_measure_decision(
    p_activation_id uuid, p_measure_id uuid, p_status varchar,
    p_actor_role varchar, p_reason text) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    IF p_status NOT IN ('activated','not_activated') OR
       nullif(btrim(p_actor_role),'') IS NULL OR nullif(btrim(p_reason),'') IS NULL THEN
        RAISE EXCEPTION 'Decision requires activated/not_activated, role and reason' USING ERRCODE='23514';
    END IF;
    PERFORM 1 FROM plan_activations WHERE activation_id=p_activation_id
        AND state IN ('draft','pre_alert') FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Activation cannot be edited' USING ERRCODE='23514'; END IF;
    IF NOT EXISTS (SELECT 1 FROM orsec_measures WHERE measure_id=p_measure_id AND is_active) THEN
        RAISE EXCEPTION 'Measure unknown or inactive' USING ERRCODE='23514';
    END IF;
    INSERT INTO activation_measures(activation_id,measure_id,decision_status,
                                    decision_reason,decided_by_role,decided_at)
    VALUES (p_activation_id,p_measure_id,p_status,p_reason,p_actor_role,now())
    ON CONFLICT (activation_id,measure_id) DO UPDATE
      SET decision_status=excluded.decision_status,decision_reason=excluded.decision_reason,
          decided_by_role=excluded.decided_by_role,decided_at=excluded.decided_at;
END; $$;

-- Finalization is an explicit human-controlled call (never a trigger from AI).
-- All active measures need a decision; full mode requires all to be 'activated'.
CREATE FUNCTION finalize_plan_activation(p_activation_id uuid, p_actor_role varchar, p_reason text)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE a plan_activations%ROWTYPE; simulated boolean; missing_count bigint; bad_count bigint;
BEGIN
    IF nullif(btrim(p_actor_role),'') IS NULL OR nullif(btrim(p_reason),'') IS NULL THEN
        RAISE EXCEPTION 'Authorised role and justification are mandatory' USING ERRCODE='23514';
    END IF;
    SELECT * INTO a FROM plan_activations WHERE activation_id=p_activation_id FOR UPDATE;
    IF NOT FOUND OR a.state NOT IN ('draft','pre_alert') THEN
        RAISE EXCEPTION 'Activation missing or cannot be finalized' USING ERRCODE='23514';
    END IF;
    SELECT is_simulation INTO simulated FROM events WHERE event_id=a.event_id;
    IF NOT simulated AND NOT EXISTS (
        SELECT 1 FROM plan_versions WHERE version_id=a.version_id AND status='approved'
    ) THEN RAISE EXCEPTION 'Live ORSEC activation requires an approved plan version' USING ERRCODE='23514'; END IF;
    SELECT count(*) INTO missing_count FROM orsec_measures m WHERE m.is_active AND NOT EXISTS (
        SELECT 1 FROM activation_measures am WHERE am.activation_id=a.activation_id
          AND am.measure_id=m.measure_id AND am.decision_status <> 'pending'
    );
    IF missing_count > 0 THEN
        RAISE EXCEPTION '% active measures still lack an explicit decision',missing_count USING ERRCODE='23514';
    END IF;
    IF a.activation_mode='full' THEN
        SELECT count(*) INTO bad_count FROM orsec_measures m WHERE m.is_active AND NOT EXISTS (
            SELECT 1 FROM activation_measures am WHERE am.activation_id=a.activation_id
              AND am.measure_id=m.measure_id AND am.decision_status='activated'
        );
        IF bad_count > 0 THEN RAISE EXCEPTION 'Full activation requires every active measure to be activated' USING ERRCODE='23514'; END IF;
    END IF;
    UPDATE plan_activations SET state='active', decided_by_role=p_actor_role,
        decided_at=now(), decision_reason=p_reason WHERE activation_id=p_activation_id;
END; $$;

-- Prevent bypassing finalize_plan_activation via a raw UPDATE for real incidents.
-- A role string is *NOT* authentication; access is still controlled by the app/DB grants.
CREATE FUNCTION fn_guard_activation_transition() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.state='active' THEN
        IF NOT (SELECT is_simulation FROM events WHERE event_id=NEW.event_id)
           AND NOT EXISTS (SELECT 1 FROM plan_versions WHERE version_id=NEW.version_id AND status='approved') THEN
            RAISE EXCEPTION 'Live activation must use an approved plan version' USING ERRCODE='23514';
        END IF;
        IF EXISTS (SELECT 1 FROM orsec_measures m WHERE m.is_active AND NOT EXISTS (
            SELECT 1 FROM activation_measures am WHERE am.activation_id=NEW.activation_id
              AND am.measure_id=m.measure_id AND am.decision_status <> 'pending')) THEN
            RAISE EXCEPTION 'Every active measure needs an explicit decision' USING ERRCODE='23514';
        END IF;
        IF NEW.activation_mode='full' AND EXISTS (
            SELECT 1 FROM orsec_measures m WHERE m.is_active AND NOT EXISTS (
                SELECT 1 FROM activation_measures am WHERE am.activation_id=NEW.activation_id
                AND am.measure_id=m.measure_id AND am.decision_status='activated')) THEN
            RAISE EXCEPTION 'Full mode must explicitly activate all active measures' USING ERRCODE='23514';
        END IF;
    END IF;
    IF TG_OP='UPDATE' AND OLD.state='active' AND NEW.state='active' AND
        (OLD.activation_mode IS DISTINCT FROM NEW.activation_mode OR OLD.event_id IS DISTINCT FROM NEW.event_id OR
         OLD.version_id IS DISTINCT FROM NEW.version_id OR OLD.hazard_id IS DISTINCT FROM NEW.hazard_id) THEN
        RAISE EXCEPTION 'Active activation identity/mode is immutable' USING ERRCODE='23514';
    END IF;
    IF TG_OP='UPDATE' AND OLD.state='active' AND NEW.state IN ('draft','pre_alert') THEN
        RAISE EXCEPTION 'Cannot undo active activation' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_guard_activation BEFORE UPDATE ON plan_activations
FOR EACH ROW EXECUTE FUNCTION fn_guard_activation_transition();

-- A timeline's per-event hash chain is informational tamper EVIDENCE, not
-- external notarisation. DB superusers can bypass all in-database safeguards.
CREATE FUNCTION fn_hash_crisis_timeline() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE prior text;
BEGIN
    -- Serialise writes per event (the event row always exists).
    PERFORM 1 FROM events WHERE event_id=NEW.event_id FOR UPDATE;
    SELECT hash INTO prior FROM crisis_timeline_entries
      WHERE event_id=NEW.event_id ORDER BY entry_sequence DESC LIMIT 1;
    SELECT coalesce(max(entry_sequence),0)+1 INTO NEW.entry_sequence
      FROM crisis_timeline_entries WHERE event_id=NEW.event_id;
    NEW.previous_hash := prior;
    NEW.hash := encode(digest(
       concat_ws('|',coalesce(prior,''),NEW.event_id::text,NEW.entry_id::text,
                 NEW.actor_role,NEW.action,coalesce(NEW.subject,''),NEW.occurred_at::text),
       'sha256'),'hex');
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_hash_timeline BEFORE INSERT ON crisis_timeline_entries
FOR EACH ROW EXECUTE FUNCTION fn_hash_crisis_timeline();
CREATE FUNCTION fn_timeline_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Crisis timeline is append-only' USING ERRCODE='55000'; END; $$;
CREATE TRIGGER trg_timeline_append_only BEFORE UPDATE OR DELETE ON crisis_timeline_entries
FOR EACH ROW EXECUTE FUNCTION fn_timeline_append_only();

-- Critical activation transitions are appended automatically to the crisis journal.
CREATE FUNCTION fn_log_activation_state() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='INSERT' OR OLD.state IS DISTINCT FROM NEW.state THEN
        INSERT INTO crisis_timeline_entries(event_id,actor_role,action,subject)
        VALUES (NEW.event_id,coalesce(nullif(NEW.decided_by_role,''),'system'),
            'activation_' || NEW.state,
            'Activation '||NEW.activation_id::text||' (mode='||NEW.activation_mode||')');
    END IF;
    RETURN NEW;
END; $$;
CREATE TRIGGER trg_log_activation_state AFTER INSERT OR UPDATE OF state ON plan_activations
FOR EACH ROW EXECUTE FUNCTION fn_log_activation_state();

-- Bind function name resolution to the intended schema regardless of a caller's
-- search_path; no table is accidentally looked up in a caller's schema.
DO $$
DECLARE p record;
BEGIN
    FOR p IN SELECT oid::regprocedure AS signature FROM pg_proc
             WHERE pronamespace = 'orsec'::regnamespace AND prokind = 'f'
    LOOP
        EXECUTE format('ALTER FUNCTION %s SET search_path = orsec, public', p.signature);
    END LOOP;
END; $$;

-- Decision-support views: NEVER count unverified places as usable.
CREATE VIEW v_shelter_availability AS
 SELECT shelter_id, name, status, capacity, verified_usable_capacity, occupied,
        CASE WHEN status='open' AND authorised_at IS NOT NULL AND capacity_verified_at IS NOT NULL
             THEN greatest(verified_usable_capacity-occupied,0) ELSE 0 END AS available_places,
        authorised_at, capacity_verified_at
 FROM shelters;
CREATE VIEW v_medical_availability AS
 SELECT facility_id,name,status,capacity,occupied,
        CASE WHEN status='open' AND capacity_verified_at IS NOT NULL
             THEN greatest(capacity-occupied,0) ELSE 0 END AS available_beds,
        triage_capacity,triage_occupied,
        CASE WHEN status='open' AND capacity_verified_at IS NOT NULL
             THEN greatest(triage_capacity-triage_occupied,0) ELSE 0 END AS available_triage_places,
        capacity_verified_at
 FROM health_facilities;
CREATE VIEW v_resource_availability AS
 SELECT resource_id,organisation_id,name,category,unit,total_quantity,
        available_quantity,committed_quantity,unavailable_quantity,
        last_verified_at,verified_by_role,unavailability_reason
 FROM resources;
CREATE VIEW v_mission_resource_shortages AS
 SELECT mr.mission_id, r.resource_id,r.name,r.category,mr.quantity,
        mr.allocation_status,r.available_quantity,
        CASE WHEN mr.allocation_status='planned' THEN greatest(mr.quantity-r.available_quantity,0)
             ELSE 0 END AS currently_unavailable_units
 FROM mission_resources mr JOIN resources r ON mr.resource_id=r.resource_id;

-- Handy indexes for operation/map filters and high-volume audit tables.
CREATE INDEX idx_map_features_layer_event ON map_features(layer_id,event_id);
CREATE INDEX idx_map_features_properties_gin ON map_features USING gin(properties_json);
CREATE INDEX idx_feature_observations_feature_time ON feature_observations(feature_id,observed_at DESC);
CREATE INDEX idx_map_layers_hazard ON module_map_layers(hazard_id,orsec_phase);
CREATE INDEX idx_plan_rules_hazard_phase ON plan_measure_rules(hazard_id,orsec_phase);
CREATE INDEX idx_events_hazard_status ON events(hazard_id,status);
CREATE INDEX idx_missions_event_status ON missions(event_id,status);
CREATE INDEX idx_mission_resources_resource_status ON mission_resources(resource_id,allocation_status);
CREATE INDEX idx_resource_checks_resource_time ON resource_checks(resource_id,verified_at DESC);
CREATE INDEX idx_victims_event_triage ON victims(event_id,triage);
CREATE INDEX idx_admissions_shelter_status ON admissions(shelter_id,status);
CREATE INDEX idx_admissions_facility_status ON admissions(facility_id,status);
CREATE INDEX idx_evacuations_event_status ON evacuations(event_id,status);
CREATE INDEX idx_messages_event_created ON messages(event_id,created_at DESC);
CREATE INDEX idx_message_recipients_message_status ON message_recipients(message_id,status);
CREATE INDEX idx_message_receipts_recipient_time ON message_receipts(recipient_id,recorded_at);
CREATE INDEX idx_crisis_timeline_event_seq ON crisis_timeline_entries(event_id,entry_sequence DESC);
CREATE INDEX idx_outbox_pending ON sync_outbox(created_at) WHERE sync_status IN ('pending','failed');

COMMENT ON SCHEMA orsec IS 'ORSEC Tichy Sprint 6: one shared 50-table operational database, with configurable ORSEC measures and GIS module views.';
COMMENT ON TABLE map_sheets IS 'Official scanned sheets are references; georeferenced=false until real georeferencing is validated.';
COMMENT ON TABLE resource_checks IS 'Historical observations; do not blindly overwrite resource commitments from this table.';
COMMENT ON COLUMN resources.committed_quantity IS 'Current commitments, including allocations reserved/in_use through mission_resources and preexisting external commitments.';
COMMENT ON COLUMN measure_resource_requirements.required_quantity IS 'NULL means unknown/unverified, not zero.';
COMMENT ON TABLE sync_outbox IS 'Offline synchronisation transport; implement conflict resolution, retries, permissions and sensitive payload filtering in application.';
COMMENT ON TABLE crisis_timeline_entries IS 'Append-only hash chain; informational tamper evidence, not an externally trusted signature.';

COMMIT;
