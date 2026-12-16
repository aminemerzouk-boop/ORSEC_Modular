-- ORSEC Sprint 6 database smoke tests. Runs inside a transaction then ROLLBACK.
-- Run AFTER schema. It works with or without the optional reference seeds.
-- psql -v ON_ERROR_STOP=1 -d your_database -f ORSEC_Tichy_Sprint6_Smoke_Tests.sql
BEGIN;
SET LOCAL search_path TO orsec, public;
DO $$
DECLARE
    org_id uuid; mod_id uuid; haz_id uuid; ev_id uuid;
    v_version_id uuid; v_plan_id uuid; activation_key uuid; measure_key uuid;
    mission_key uuid; res_id uuid; shelter_key uuid; msg_id uuid; v_recipient_id uuid;
    v_available integer; v_committed integer; v_places integer;
    v_count integer; blocked boolean := false;
    r record;
BEGIN
    INSERT INTO organisations(name,organisation_type,jurisdiction)
      VALUES ('Sprint6 SQL test ' || gen_random_uuid()::text,'test','Tichy')
      RETURNING organisation_id INTO org_id;
    INSERT INTO modules(code,name,module_type)
      VALUES ('TEST_' || substring(gen_random_uuid()::text,1,12),'Test protection module','test')
      RETURNING module_id INTO mod_id;
    SELECT count(*) INTO v_count FROM module_maps WHERE module_id=mod_id;
    ASSERT v_count=1, 'One map should be automatically generated for each new module';

    INSERT INTO hazard_types(code,name)
      VALUES ('TEST_' || substring(gen_random_uuid()::text,1,12),'Test flooding')
      RETURNING hazard_id INTO haz_id;
    INSERT INTO emergency_plans(title,commune) VALUES ('Test ORSEC','Tichy') RETURNING plan_id INTO v_plan_id;
    INSERT INTO plan_versions(plan_id,version_label)
      VALUES (v_plan_id,'test draft') RETURNING version_id INTO v_version_id;
    INSERT INTO orsec_measures(code,name)
      VALUES ('TEST_' || substring(gen_random_uuid()::text,1,12),'Test response')
      RETURNING measure_id INTO measure_key;
    INSERT INTO events(hazard_id,title,is_simulation)
      VALUES (haz_id,'Test simulated flood',true) RETURNING event_id INTO ev_id;
    INSERT INTO plan_activations(event_id,version_id,hazard_id,activation_mode,orsec_phase,decision_reason)
      VALUES (ev_id,v_version_id,haz_id,'full','emergency','Authorised exercise test')
      RETURNING activation_id INTO activation_key;
    PERFORM prepare_activation_measures(activation_key);
    FOR r IN SELECT measure_id FROM orsec_measures WHERE is_active LOOP
        PERFORM record_activation_measure_decision(activation_key,r.measure_id,'activated','PC test','Exercise full activation');
    END LOOP;
    PERFORM finalize_plan_activation(activation_key,'PC test','Approved test exercise');
    ASSERT (SELECT state='active' FROM plan_activations WHERE plan_activations.activation_id=activation_key),
       'Full activation should be active after all decisions';
    ASSERT EXISTS (SELECT 1 FROM crisis_timeline_entries WHERE event_id=ev_id AND action='activation_active'),
       'Activated ORSEC should be audit logged';

    INSERT INTO missions(event_id,activation_id,measure_id,title)
      VALUES (ev_id,activation_key,measure_key,'Test pump deployment')
      RETURNING mission_id INTO mission_key;
    INSERT INTO resources(organisation_id,name,category,total_quantity,available_quantity,
                           unavailable_quantity,unavailability_reason)
      VALUES (org_id,'Pump','pumps',10,8,2,'Equipment under maintenance')
      RETURNING resource_id INTO res_id;
    INSERT INTO mission_resources(mission_id,resource_id,quantity,allocation_status)
      VALUES (mission_key,res_id,4,'reserved');
    SELECT available_quantity,committed_quantity INTO v_available,v_committed
      FROM resources WHERE resource_id=res_id;
    ASSERT v_available=4 AND v_committed=4, 'Reservation must atomically move stock to committed';
    blocked := false;
    BEGIN
      UPDATE mission_resources SET quantity=9 WHERE mission_resources.mission_id=mission_key AND resource_id=res_id;
    EXCEPTION WHEN check_violation THEN blocked := true;
    END;
    ASSERT blocked, 'Reservation beyond available stock should be rejected';
    UPDATE mission_resources SET allocation_status='released'
     WHERE mission_resources.mission_id=mission_key AND resource_id=res_id;
    ASSERT (SELECT available_quantity=8 AND committed_quantity=0 FROM resources WHERE resources.resource_id=res_id),
       'Release must restore available resources';

    INSERT INTO shelters(organisation_id,name,status,capacity,verified_usable_capacity,
                         occupied,capacity_verified_at,authorised_at)
      VALUES (org_id,'Temporary centre for test','open',10,8,0,now(),now())
      RETURNING shelter_id INTO shelter_key;
    INSERT INTO admissions(event_id,shelter_id,admitted_count,status,created_by_role)
      VALUES (ev_id,shelter_key,5,'admitted','PC test');
    SELECT available_places INTO v_places FROM v_shelter_availability WHERE v_shelter_availability.shelter_id=shelter_key;
    ASSERT v_places=3, 'Shelter available capacity should fall from 8 to 3';
    blocked := false;
    BEGIN
      INSERT INTO admissions(event_id,shelter_id,admitted_count,status,created_by_role)
        VALUES (ev_id,shelter_key,4,'admitted','PC test');
    EXCEPTION WHEN check_violation THEN blocked := true;
    END;
    ASSERT blocked, 'Overbooking 8 verified places must be rejected';

    INSERT INTO messages(event_id,sender_role,category,title,body,ack_required)
      VALUES (ev_id,'PC test','alert','Test deployment','Mobilise test team',true)
      RETURNING message_id INTO msg_id;
    INSERT INTO message_recipients(message_id,recipient_role)
      VALUES (msg_id,'PC01') RETURNING recipient_id INTO v_recipient_id;
    INSERT INTO message_receipts(recipient_id,stage,recorded_by_role)
      VALUES (v_recipient_id,'acknowledged','PC01');
    ASSERT (SELECT status='acknowledged' FROM message_recipients WHERE message_recipients.recipient_id=v_recipient_id),
       'A recorded acknowledgement must update recipient status';
    RAISE NOTICE 'PASS: 50-table ORSEC schema map, activation, audit, resource, capacity, messaging smoke tests';
END $$;
ROLLBACK;
