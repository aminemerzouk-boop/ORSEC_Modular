package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;
import java.sql.*;
import java.util.*;
import static dz.orsec.core.PostgresStore.upsert;

/** Keeps the supplied relational schema queryable while the offline protocol preserves full records. */
final class PostgresProjection {
    private final Connection c;
    private final String profile;
    PostgresProjection(Connection c,String profile){this.c=c;this.profile=profile;}
    private UUID id(String text){return PostgresStore.id(profile+"|"+text);}
    private UUID ref(String text){return text.isBlank()?null:id(text);}
    private UUID organisation(String role){return PostgresStore.id("organisation|"+role);}
    private void row(String table,String pk,Record r,Object... values)throws SQLException{upsert(c,table,pk,id(r.id),values);}
    private static Double number(Record r,String key){try{return Double.valueOf(r.f(key));}catch(Exception e){return null;}}
    private static Timestamp time(String text){try{return Timestamp.from(java.time.Instant.parse(text));}catch(Exception e){return null;}}
    private static String phase(int index){return List.of("emergency","evaluation_monitoring","rehabilitation_reconstruction").get(index);}
    private UUID hazard(String type)throws SQLException{
        UUID h=PostgresStore.id("hazard|"+type);
        upsert(c,"hazard_types","hazard_id",h,"code",type,"name",type);
        return h;
    }

    void project(State s,List<Record> changed)throws SQLException{
        for(Domain.Role role:Domain.Role.values()){
            upsert(c,"organisations","organisation_id",organisation(role.name()),"name",role.title,"organisation_type","service","jurisdiction","Tichy");
            upsert(c,"modules","module_id",PostgresStore.id("module|"+role.name()),"organisation_id",organisation(role.name()),
                "code",role.name(),"name",role.title,"module_type","workstation");
        }
        for(int i=1;i<=13;i++){Record module=TichyPlan.baseMeasure(TichyPlan.REFERENCE,i);
            upsert(c,"modules","module_id",PostgresStore.id("service|"+i),"organisation_id",organisation(module.f("post")),
                "code","ORSEC-M"+i,"name",module.title,"module_type","service_orsec");}
        for(Record r:changed){
            // All record kinds retain their exact JSON in the provided module_records table.
            String code=r.kind.equals(TichyPlan.MEASURE)?r.f("code"):r.f("module");
            UUID module=code.matches("[1-9]|1[0-3]")?PostgresStore.id("service|"+code):PostgresStore.id("module|"+r.owner);
            try(PreparedStatement q=c.prepareStatement("""
                INSERT INTO orsec.module_records(record_id,module_id,title,owner_role,status,data_json)
                SELECT ?,?,?,?,?,record_json FROM orsec.desktop_records WHERE profile=? AND desktop_id=?
                ON CONFLICT(record_id) DO UPDATE SET module_id=excluded.module_id,title=excluded.title,status=excluded.status,
                    owner_role=excluded.owner_role,data_json=excluded.data_json
                """)){
                q.setObject(1,id(r.id));q.setObject(2,module);q.setString(3,r.title);q.setString(4,r.owner);q.setString(5,r.status);
                q.setString(6,profile);q.setString(7,r.id);q.executeUpdate();
            }
        }
        for(Record r:changed)if(r.kind.equals("EVENT")){
            row("events","event_id",r,"hazard_id",hazard(r.f("type").isBlank()?"Autre":r.f("type")),
                "title",shorten(r.title,220),"description",r.detail,"status",switch(r.status){case "CLOS"->"closed";case "STABILISÉ"->"resolved";default->"in_progress";},
                "severity",Math.max(1,r.number),"crisis_stage",r.f("phase"),"is_simulation",TichyPlan.exercise(r),
                "location_name",r.location,"area",r.f("area"),"latitude",number(r,"latitude"),"longitude",number(r,"longitude"),"responsible_role",r.owner);
        }
        for(Record r:changed)if(r.kind.equals("TEAM")){
            row("teams","team_id",r,"organisation_id",organisation(r.owner),"owner_role",r.owner,"name",shorten(profile+" · "+r.title+" · "+r.id,180),
                "specialty",r.f("specialty"),"responsible",r.f("responsible"),"contact",r.f("contact"),"declared_size",r.number,
                "status",switch(r.status){case "INDISPONIBLE"->"unavailable";case "EN MISSION"->"deployed";case "RÉSERVÉ"->"reserved";default->"available";},
                "latitude",number(r,"latitude"),"longitude",number(r,"longitude"),"location_verified_at",time(r.f("verifiedAt")));
        }
        for(Record r:changed)if(r.kind.equals("PERSON"))row("personnel","personnel_id",r,
            "team_id",ref(r.f("teamId")),"owner_role",r.owner,"full_name",shorten(r.title,180),"function",r.f("function"),
            "qualification",r.f("qualification"),"contact",r.f("contact"),"status",r.status.equals("INDISPONIBLE")?"unavailable":"active");
        for(Record r:changed)if(r.kind.equals(TichyPlan.PLAN)||r.kind.equals("PLAN")){
            row("emergency_plans","plan_id",r,"title",r.title,"commune",r.location,"owner_role",r.owner,"status",r.status);
            // Each desktop version has its own immutable plan identity; all history is in module_records.
            upsert(c,"plan_versions","version_id",id(r.id+"|version"),"plan_id",id(r.id),
                "version_label",shorten(r.f("edition").isBlank()?r.id:r.f("edition"),80),"status","draft");
            for(String auth:List.of("apc","daira"))if(!r.f(auth+"ref").isBlank()){
                upsert(c,"plan_approvals","approval_id",id(r.id+"|"+auth),"version_id",id(r.id+"|version"),
                    "authority",auth,"decision","approved","approved_by",r.f(auth+"authority"),"reference_no",r.f(auth+"ref"),
                    "decided_at",Timestamp.valueOf(java.time.LocalDate.parse(r.f(auth+"date")).atStartOfDay()));
            }
            if(r.status.equals(TichyPlan.APPROVED))upsert(c,"plan_versions","version_id",id(r.id+"|version"),
                "plan_id",id(r.id),"version_label",shorten(r.f("edition"),80),"status","approved",
                "effective_at",Timestamp.valueOf(java.time.LocalDate.parse(r.f("dairadate")).atStartOfDay()));
            else if(!r.status.equals(TichyPlan.DRAFT))upsert(c,"plan_versions","version_id",id(r.id+"|version"),
                "plan_id",id(r.id),"version_label",shorten(r.f("edition"),80),"status","under_review");
        }
        for(Record r:changed)if(r.kind.equals(TichyPlan.MEASURE)){
            UUID m=id("measure|"+r.f("planId")+"|"+r.f("code"));
            upsert(c,"orsec_measures","measure_id",m,"code",shorten(profile+"-"+r.f("planId")+"-"+r.f("code"),50),"name",shorten(r.title,200),"is_active",r.status.equals("EN SERVICE"));
            for(int i=0;i<3;i++){
                upsert(c,"plan_measure_tasks","task_id",id(r.id+"|task"+i),"version_id",id(r.f("planId")+"|version"),
                    "measure_id",m,"orsec_phase",phase(i),"step_number",1,
                    "instruction",r.detail.isBlank()?r.title:r.detail,"source_fiche",r.f("source").substring(0,Math.min(80,r.f("source").length())));
                try(PreparedStatement q=c.prepareStatement("DELETE FROM orsec.measure_resource_requirements WHERE version_id=? AND measure_id=? AND orsec_phase=?")){
                    q.setObject(1,id(r.f("planId")+"|version"));q.setObject(2,m);q.setString(3,phase(i));q.executeUpdate();
                }
                for(TichyExercise.Need need:TichyExercise.requirements(r.f("needs"+i))){
                    upsert(c,"measure_resource_requirements","requirement_id",id(r.id+"|need"+i+"|"+need.category()),
                        "version_id",id(r.f("planId")+"|version"),"measure_id",m,"orsec_phase",phase(i),
                        "requirement_kind","material","resource_category",need.category(),"required_quantity",need.count(),
                        "unit","unité","source_fiche","Gabarit saisi dans le plan");
                }
                UUID lead=person(r,"lead"+i),deputy=person(r,"deputy"+i);
                upsert(c,"measure_responsibilities","responsibility_id",id(r.id+"|phase"+i),
                    "version_id",id(r.f("planId")+"|version"),"measure_id",m,"organisation_id",organisation(r.f("post")),
                    "lead_personnel_id",lead,"substitute_personnel_id",deputy,"orsec_phase",phase(i),"contact_procedure",r.f("contact"+i));
                for(int j=0;j<TichyPlan.HAZARDS.size();j++)
                    upsert(c,"plan_measure_rules","rule_id",id(r.id+"|rule"+i+"-"+j),"version_id",id(r.f("planId")+"|version"),
                        "measure_id",m,"hazard_id",hazard(TichyPlan.HAZARDS.get(j)),"orsec_phase",phase(i),
                        "recommended",r.f("rules").split("/")[i].charAt(j)=='1',"source_reference",r.f("source"));
            }
        }
        for(Record r:changed)if(r.kind.equals("MISSION")){
            String status=switch(r.status){case "TERMINÉE"->"completed";case "ANNULÉE"->"cancelled";case "À AFFECTER"->"planned";case "EN COURS"->"in_progress";default->"assigned";};
            row("missions","mission_id",r,"event_id",id(r.f("eventId")),"owner_role",r.owner,"title",shorten(r.title,220),
                "objective",r.detail,"status",status,"priority","normal","people_required",r.intField("peopleRequired"),
                "result",r.f("result"),"report",r.f("report"));
            try(PreparedStatement q=c.prepareStatement("DELETE FROM orsec.mission_teams WHERE mission_id=?")){q.setObject(1,id(r.id));q.executeUpdate();}
            for(String team:Catalog.ids(r.f("teams")))try(PreparedStatement q=c.prepareStatement("INSERT INTO orsec.mission_teams VALUES(?,?,?)")){
                q.setObject(1,id(r.id));q.setObject(2,id(team));q.setString(3,Catalog.closed(r)?"completed":"assigned");q.executeUpdate();
            }
        }
        List<Record> newAdmissions=new ArrayList<>();
        Map<String,Integer> admissionsDelta=new HashMap<>();
        for(Record r:changed)if(r.kind.equals("ADMISSION")){
            boolean exists;
            try(PreparedStatement q=c.prepareStatement("SELECT 1 FROM orsec.admissions WHERE admission_id=?")){
                q.setObject(1,id(r.id));try(ResultSet rs=q.executeQuery()){exists=rs.next();}
            }
            if(!exists){
                newAdmissions.add(r);
                admissionsDelta.merge(r.f("destinationId"),r.number,Integer::sum);
            }
        }
        // Capacity is an exact projection of the existing server's validated occupancy, including evacuation arrivals.
        for(Record r:changed)if(r.kind.equals("SHELTER")){
            row("shelters","shelter_id",r,"organisation_id",organisation(r.owner),"owner_role",r.owner,"name",shorten(r.title,200),
                "status",r.status.equals("FERMÉ")?"closed":TichyInventory.verified(r)?"open":"unverified",
                "capacity",r.capacity,"verified_usable_capacity",Math.max(r.number,TichyInventory.verified(r)?TichyInventory.usableCapacity(r):0),
                "occupied",r.number-admissionsDelta.getOrDefault(r.id,0),"beds",r.intField("beds"),"water",r.f("water").equals("Oui"),"food",r.f("food").equals("Oui"),
                "sanitation",r.f("sanitation").equals("Oui"),"energy",r.f("energy").equals("Oui"),"security",r.f("security").equals("Oui"),
                "medical_equipment",r.f("medical").equals("Oui"),"capacity_verified_at",r.number>0||TichyInventory.verified(r)?new Timestamp(r.updated):null,
                "authorised_at",r.number>0||r.f("authorized").equals("Oui")?new Timestamp(r.updated):null,
                "location_name",r.location,"latitude",number(r,"latitude"),"longitude",number(r,"longitude"),"responsible",r.f("responsible"));
        }
        for(Record r:changed)if(r.kind.equals("FACILITY")){
            boolean triage=TichyInventory.triage(r);
            row("health_facilities","facility_id",r,"organisation_id",organisation(r.owner),"owner_role",r.owner,
                "name",shorten(r.title,200),"specialty",r.f("specialty"),"status",r.status.equals("FERMÉ")?"closed":"open",
                "capacity",triage?0:r.capacity,"occupied",triage?0:r.number-admissionsDelta.getOrDefault(r.id,0),"triage_capacity",triage?r.capacity:0,"triage_occupied",triage?r.number:0,
                "capacity_verified_at",time(r.f("verifiedAt")),"location_name",r.location,"latitude",number(r,"latitude"),"longitude",number(r,"longitude"));
        }
        for(Record r:changed)if(r.kind.equals("PATIENT")){
            row("victims","victim_id",r,"event_id",id(r.f("eventId")),"mission_id",ref(r.f("missionId")),"team_id",ref(r.f("teamId")),
                "anonymous_case_code",profile+"-"+r.id,"status",r.status,"age",r.intField("age"),"sex",r.f("sex"),"triage",r.f("triage"),
                "needs",r.f("needs"),"injuries",r.f("injuries"),"location_name",r.location,"latitude",number(r,"latitude"),"longitude",number(r,"longitude"));
        }
        for(Record r:newAdmissions){
            Record target=s.get(r.f("destinationId"));
            row("admissions","admission_id",r,"event_id",id(r.f("eventId")),"mission_id",id(r.f("missionId")),
                "facility_id",target.kind.equals("FACILITY")?id(target.id):null,
                "shelter_id",target.kind.equals("SHELTER")?id(target.id):null,
                "admitted_count",r.number,"status","admitted","created_by_role",r.owner,"created_at",new Timestamp(r.updated));
            for(String patient:Catalog.ids(r.f("patientIds")))
                try(PreparedStatement q=c.prepareStatement("INSERT INTO orsec.admission_victims VALUES(?,?) ON CONFLICT DO NOTHING")){
                    q.setObject(1,id(r.id));q.setObject(2,id(patient));q.executeUpdate();
                }
        }
        for(Record r:s.byKind("RESOURCE")){
            int committed=0;
            try(PreparedStatement q=c.prepareStatement("SELECT coalesce(sum(quantity),0) FROM orsec.mission_resources WHERE resource_id=? AND allocation_status IN ('reserved','in_use')")){
                q.setObject(1,id(r.id));try(ResultSet rs=q.executeQuery()){rs.next();committed=rs.getInt(1);}
            }
            int usable=Math.max(committed,TichyInventory.baseStock(r));
            row("resources","resource_id",r,"organisation_id",organisation(r.owner),"owner_role",r.owner,"name",shorten(r.title,180),
                "category",r.f("category").isBlank()?"Autre":r.f("category"),"unit",r.f("unit").isBlank()?"unité":r.f("unit"),
                "total_quantity",r.capacity,"available_quantity",usable-committed,"committed_quantity",committed,"unavailable_quantity",r.capacity-usable,
                "unavailability_reason",r.f("unavailableReason").isBlank()?"Disponibilité à confirmer":r.f("unavailableReason"),
                "location_name",r.location,"latitude",number(r,"latitude"),"longitude",number(r,"longitude"),
                "last_verified_at",time(r.f("verifiedAt")),"verified_by_role",r.f("verifiedBy"));
        }
        for(Record mission:changed)if(mission.kind.equals("MISSION")){
            try(PreparedStatement q=c.prepareStatement("DELETE FROM orsec.mission_resources WHERE mission_id=?")){
                q.setObject(1,id(mission.id));q.executeUpdate();
            }
            for(var allocation:Catalog.allocations(mission).entrySet())
                try(PreparedStatement q=c.prepareStatement("INSERT INTO orsec.mission_resources VALUES(?,?,?,?)")){
                    q.setObject(1,id(mission.id));q.setObject(2,id(allocation.getKey()));q.setInt(3,allocation.getValue());
                    q.setString(4,Catalog.closed(mission)?"released":mission.status.equals("EN COURS")?"in_use":"reserved");q.executeUpdate();
                }
        }
        for(Record r:changed)if(r.kind.equals("ROAD")){
            row("roads","road_id",r,"event_id",ref(r.f("eventId")),"mission_id",ref(r.f("missionId")),"team_id",ref(r.f("teamId")),
                "osm_id",r.f("osmId").isBlank()?null:r.f("osmId"),"name",shorten(r.title,200),
                "status",switch(r.status){case "BLOQUÉE"->"blocked";case "RESTREINTE"->"restricted";case "OUVERTE"->"open";default->"unknown";},
                "cause",r.f("cause"),"alternative",r.f("alternative"),"location_name",r.location,
                "latitude",number(r,"latitude"),"longitude",number(r,"longitude"));
        }
        for(Record r:changed)if(r.kind.equals("EVACUATION"))row("evacuations","evacuation_id",r,
            "event_id",id(r.f("eventId")),"shelter_id",id(r.f("shelterId")),"status",switch(r.status){case "TERMINÉE"->"completed";case "ANNULÉE"->"cancelled";default->"in_progress";},
            "population_to_evacuate",r.capacity,"people_arrived",r.number,"order_reference",r.f("orderRef"),"gathering_point",r.f("gathering"),
            "route",r.f("route"),"transport",r.f("transport"));
        for(Record r:changed)if(r.kind.equals(CaseAssignments.KIND))
            row("case_assignments","assignment_id",r,"mission_id",id(r.f("missionId")),"victim_id",id(r.f("patientId")),
                "team_id",ref(r.f("teamId")),"status",r.status.equals("AFFECTÉ")?"assigned":"released");
        for(Record r:changed)if(r.kind.equals("MESSAGE")){
            row("messages","message_id",r,"event_id",ref(r.f("eventId")),"mission_id",ref(r.f("missionId")),
                "sender_role",r.owner,"category",r.f("category").isBlank()?"Message":r.f("category"),"title",r.title,
                "body",r.detail.isBlank()?"Transmission du prototype":r.detail,"priority","normal",
                "ack_required",r.f("ackRequired").equals("Oui"));
            for(String recipient:Communications.recipients(r))
                upsert(c,"message_recipients","recipient_id",id(r.id+"|recipient|"+recipient),"message_id",id(r.id),
                    "recipient_role",recipient);
        }
        for(Record r:changed)if(TichyAlerts.tracked(r))row("alerts","alert_id",r,
            "event_id",id(r.f("eventId")),"message_id",s.get(TichyAlerts.messageId(r))==null?null:id(TichyAlerts.messageId(r)),
            "owner_role",r.owner,"title",shorten(r.title,220),"description",r.detail,"priority","high",
            "status",r.status.equals(TichyAlerts.DRAFT)?"draft":r.status.equals(TichyAlerts.CLOSED)?"lifted":"active");
        for(Record r:changed)if(r.kind.equals("RECEIPT")) {
            String stage=switch(r.status){case "REÇU"->"received";case "LU"->"opened";case "ACCUSÉ"->"acknowledged";case "PARTI"->"departed";case "ARRIVÉ"->"arrived";default->"sent";};
            try(PreparedStatement q=c.prepareStatement("""
                INSERT INTO orsec.message_receipts(receipt_id,recipient_id,stage,recorded_by_role,recorded_at)
                VALUES(?,?,?,?,?) ON CONFLICT(receipt_id) DO NOTHING
                """)){
                q.setObject(1,id(r.id));q.setObject(2,id(r.f("messageId")+"|recipient|"+r.owner));q.setString(3,stage);
                q.setString(4,r.owner);q.setTimestamp(5,new Timestamp(r.updated));q.executeUpdate();
            }
        }
        for(Record run:s.byKind(TichyExercise.RUN))if(run.kind.equals(TichyExercise.RUN)&&s.get(TichyExercise.id(run,"EVT"))!=null)
            row("exercises","exercise_id",run,"event_id",id(TichyExercise.id(run,"EVT")),"run_id",profile+"-"+run.id,
                "scenario",run.title,"status",run.status,"current_step",run.number,"started_by_role",run.owner,"started_at",new Timestamp(run.updated));
    }

    private UUID person(Record measure,String key)throws SQLException{
        if(measure.f(key).isBlank())return null;
        UUID person=id(measure.id+"|"+key);
        upsert(c,"personnel","personnel_id",person,"owner_role",measure.f("post"),"full_name",shorten(measure.f(key),180),"status","active");
        return person;
    }
    private static String shorten(String text,int size){return text.substring(0,Math.min(text.length(),size));}
}
