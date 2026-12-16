package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.util.*;

final class CaseAssignments {
    static final String KIND="CASE_ASSIGNMENT";
    static String id(String mission,String victim){return "CAS-"+Domain.digest(mission+"|"+victim).substring(0,32);}
    static Record assignment(State s,String mission,String victim){return s.get(id(mission,victim));}

    static void validate(State s,Role role,Record r,Record old){
        if(!r.kind.equals(KIND))return;
        Record mission=TichyPlan.require(s,r.f("missionId"),"MISSION");
        Record victim=TichyPlan.require(s,r.f("patientId"),"PATIENT");
        TichyPlan.check((role==Role.PC01||role.name().equals(mission.owner))&&!Catalog.closed(mission),
            "Affectation par le commandement ou le poste chargé de la mission active.");
        TichyPlan.check(victim.f("eventId").equals(mission.f("eventId"))&&TichyPlan.sameScope(victim,mission),"Victime d’un autre événement.");
        TichyPlan.check(r.id.equals(id(mission.id,victim.id)),"Référence d’affectation invalide.");
        if(old!=null)TichyPlan.check(old.f("missionId").equals(mission.id)&&old.f("patientId").equals(victim.id),"Contexte d’affectation immuable.");
        if(r.status.equals("AFFECTÉ")){
            Record team=TichyPlan.require(s,r.f("teamId"),"TEAM");
            TichyPlan.check(Catalog.ids(mission.f("teams")).contains(team.id)&&team.owner.equals(mission.owner)
                &&TichyPlan.sameScope(team,mission)&&!team.status.equals("INDISPONIBLE"),"Choisissez une équipe affectée à cette mission.");
            Set<String> patients=Catalog.ids(mission.f("patientIds"));
            TichyPlan.check(patients.isEmpty()||patients.contains(victim.id),"Victime hors du périmètre de la mission.");
        }else TichyPlan.check(r.status.equals("LIBÉRÉ")&&r.f("teamId").isBlank(),"Libérez le lien sans équipe.");
        r.owner=mission.owner;
        r.put("eventId",mission.f("eventId")).put("exerciseId",TichyPlan.scope(mission));
    }

    static void missionValidation(State s,Record mission){
        if(!mission.kind.equals("MISSION"))return;
        Set<String> teams=Catalog.ids(mission.f("teams"));
        Set<String> patients=Catalog.ids(mission.f("patientIds"));
        for(Record r:s.byKind(KIND))if(r.f("missionId").equals(mission.id)&&r.status.equals("AFFECTÉ"))
            TichyPlan.check(teams.contains(r.f("teamId"))&&(patients.isEmpty()||patients.contains(r.f("patientId"))),
                "Réaffectez ou libérez les victimes avant de retirer leur équipe ou leur périmètre.");
    }
}
