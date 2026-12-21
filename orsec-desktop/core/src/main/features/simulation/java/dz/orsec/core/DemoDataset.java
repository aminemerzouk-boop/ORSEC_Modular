package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.time.Instant;
import java.util.*;

final class DemoDataset {
    private DemoDataset(){}
    static State create(){
        State s=new State();
        Record run=TichyPlan.record("DEMO-TICHY-2026",TichyExercise.RUN,"Atelier complet · Tichy","EN COURS","Données fictives pour la présentation.");
        run.capacity=120;
        run.put("hazard",TichyPlan.HAZARDS.get(1)).put("medical",36)
            .put("impacts","10=Route bloquée;20=Équipe sans réponse;30=Pompe hors service;40=Centre indisponible");
        s.records.put(run.id,run);
        TichyExercise.seed(s,run,System.currentTimeMillis());
        Record event=TichyPlan.record(TichyExercise.id(run,"EVT"),"EVENT","Exercice · Inondation du littoral de Tichy","ACTIF","Données fictives. Reconnaissance et accueil à organiser.")
            .put("type","Inondation").put("phase","Intervention").put("orsec","Non").put("training","Tichy")
            .put("exerciseId",run.id).put("latitude",36.6667).put("longitude",5.158).put("area","Secteur littoral simulé");
        event.number=3;
        s.records.put(event.id,event);
        Record report=s.get(TichyExercise.id(run,"SIG"));
        report.put("eventId",event.id);report.status="CONFIRMÉ";
        event.put("reports",report.id);
        String[] skills={"","Sauvetage","Sécurité","Médical","Travaux","Logistique"};
        List<Record> teams=new ArrayList<>();
        String[] categories={"Radio","Protection","Véhicule","Ambulance","Bus","Pompe","Groupe électrogène","Tuyaux","Carburant","Eau","Lit","Nourriture"};
        for(int role=2;role<=6;role++)for(int i=1;i<=8;i++){
            String owner="PC0"+role,id="DEMO-EQ-"+role+"-"+i;
            Record team=Record.of(id,"TEAM","Exercice · "+skills[role-1]+" "+i,owner,"DISPONIBLE","Équipe pédagogique fictive.","Tichy",4+i%3,0)
                .put("specialty",skills[role-1]).put("responsible","Chef "+role+"-"+i+" (fictif)").put("contact","RADIO-"+role+"-"+i);
            locate(team,run,i,role);verify(team);teams.add(team);s.records.put(id,team);
            for(int j=1;j<=team.number;j++){
                Record person=Record.of("DEMO-PER-"+role+"-"+i+"-"+j,"PERSON","Intervenant "+role+"-"+i+"-"+j+" (fictif)",owner,"DISPONIBLE","","Tichy",0,0)
                    .put("teamId",id).put("function",j==1?"Chef d’équipe":"Intervenant").put("qualification",skills[role-1]);
                locate(person,run,i,role);s.records.put(person.id,person);
            }
        }
        for(int role=2;role<=6;role++)for(int i=0;i<categories.length;i++){
            Record res=Record.of("DEMO-RES-"+role+"-"+i,"RESOURCE","Exercice · "+categories[i]+" PC0"+role,"PC0"+role,"DISPONIBLE","Lot pédagogique fictif.","Tichy",0,6+i%4)
                .put("category",categories[i]).put("plannedStock",10+i%5).put("confirmedStock",Math.min(6+i%4,5+i%3))
                .put("unavailableReason","Maintenance et engagements externes fictifs").put("supplier","Service PC0"+role+" (exercice)").put("unit","unité");
            locate(res,run,i,role);verify(res);s.records.put(res.id,res);
        }
        for(int i=1;i<=4;i++){
            Record centre=Record.of("DEMO-CENTRE-"+i,"SHELTER","Exercice · Site à confirmer "+i,"PC06","PRÊT","Capacité déclarative fictive, exclue des places utilisables.","Tichy",0,30+i*10);
            locate(centre,run,i,5);s.records.put(centre.id,centre);
        }
        for(int i=1;i<=3;i++){
            Record facility=Record.of("DEMO-SANTE-"+i,"FACILITY","Exercice · Unité de triage "+i,"PC04","OUVERT","Lieu fictif.","Tichy",0,15)
                .put("specialty","Triage").put("usableCapacity",15).put("authorized","Oui");
            locate(facility,run,i,4);verify(facility);s.records.put(facility.id,facility);
        }
        Record plan=TichyPlan.reference();plan.id="DEMO-PLAN-TICHY";plan.status=TichyPlan.DRAFT;
        plan.put("edition","Atelier 2026 · données fictives").put("base",TichyPlan.REFERENCE);
        s.records.put(plan.id,plan);
        for(int i=1;i<=13;i++){
            Record measure=TichyExercise.exampleNeeds(TichyPlan.baseMeasure(plan.id,i));
            for(int j=0;j<3;j++)measure.put("lead"+j,"Responsable M"+i+" (fictif)").put("deputy"+j,"Suppléant M"+i+" (fictif)")
                .put("contact"+j,"Canal M"+i+" phase "+(j+1)+" · exercice");
            s.records.put(measure.id,measure);
        }
        for(int role=2;role<=6;role++)for(int i=1;i<=2;i++){
            String team1="DEMO-EQ-"+role+"-"+(2*i-1),team2="DEMO-EQ-"+role+"-"+(2*i);
            Record mission=Record.of("DEMO-MIS-"+role+"-"+i,"MISSION",
                "Exercice · "+skills[role-1]+" secteur "+i,"PC0"+role,"AFFECTÉE","Intervention simulée sur le secteur "+i+".","Tichy",0,0)
                .put("eventId",event.id).put("teams",team1+","+team2).put("priority","Urgente")
                .put("measureCode",role==2?1:role==3?2:role==4?3:role==5?8:7).put("planId",TichyPlan.REFERENCE);
            locate(mission,run,i,role);s.records.put(mission.id,mission);
            s.get(team1).status="RÉSERVÉ";s.get(team2).status="RÉSERVÉ";
        }
        for(int i=1;i<=120;i++){
            boolean health=i<=36;
            String circuit=health?"PC04":"PC06";
            String missionId="DEMO-MIS-"+(health?4:6)+"-"+(i%2+1);
            Record mission=s.get(missionId);
            List<String> assigned=new ArrayList<>(Catalog.ids(mission.f("teams")));
            String team=assigned.get(i%4<2?0:1);
            Record victim=Record.of("DEMO-CAS-"+String.format("%03d",i),"PATIENT","Cas "+String.format("%03d",i)+" (exercice)",
                "PC02","PRIS EN CHARGE","Victime anonymisée fictive.","Tichy",0,0)
                .put("eventId",event.id).put("missionId","DEMO-MIS-2-"+(i%2+1)).put("needs",health?"Santé":"Hébergement")
                .put("triage",health?(i%3==0?"Rouge":"Jaune"):"Vert").put("age",18+i%60).put("sex","Inconnu");
            locate(victim,run,i%10,3);s.records.put(victim.id,victim);
            mission.put("patientIds",mission.f("patientIds").isBlank()?victim.id:mission.f("patientIds")+","+victim.id);
            Record link=Record.of(CaseAssignments.id(missionId,victim.id),CaseAssignments.KIND,"Affectation · "+victim.id,circuit,
                "AFFECTÉ","","Tichy",0,0).put("eventId",event.id).put("missionId",missionId).put("patientId",victim.id).put("teamId",team);
            locate(link,run,1,3);s.records.put(link.id,link);
        }
        for(Record m:s.byKind("MISSION"))m.put("peopleRequired",Catalog.ids(m.f("patientIds")).size());
        for(int i=0;i<10;i++){
            TichyData.Road road=TichyData.ROADS.get(i);
            Record r=Record.of("DEMO-ROAD-"+i,"ROAD",road.title(),"PC03",i<2?"RESTREINTE":"INCONNUE","État fictif pour atelier.","Tichy",0,0)
                .put("osmId",road.id).put("eventId",event.id).put("latitude",road.latitude()).put("longitude",road.longitude())
                .put("exerciseId",run.id).put("training","Tichy");
            s.records.put(r.id,r);
        }
        for(int i=1;i<=10;i++){
            Record m=Record.of("DEMO-MSG-"+i,"MESSAGE","Exercice · Point de situation "+i,"PC01","ENVOYÉ","Consigne fictive de coordination, secteur "+i,
                "Tichy",0,0).put("eventId",event.id).put("recipients","PC02,PC04,PC05,PC06").put("priority","Normale")
                .put("category","Compte rendu").put("exerciseId",run.id);
            s.records.put(m.id,m);
        }
        editorialExercise(s,run);
        s.log("PC01","JEU DE DÉMONSTRATION","Catalogue fictif de Tichy chargé · "+s.records.size()+" dossiers");
        return s;
    }
    private static void editorialExercise(State s,Record run){
        Record plan=PlanWorkshop.draft("Exercice fictif · concertation inondation","Inondations");
        plan.id="DEMO-SG-TICHY";plan.put("inventoryScope",run.id).put("scope","Commune de Tichy · exercice fictif").put("reason","Examiner une objection du conducteur sanitaire avant la diffusion.").put("due",java.time.LocalDate.now().plusDays(2));s.records.put(plan.id,plan);
        for(Record m:PlanWorkshop.modules(s,plan)){
            String measureNumber=m.f("code"),module=ModuleCatalog.moduleForMeasure(m);
            Role actor=ModuleCatalog.executionContext(module);
            Record f=PlanWorkshop.message(plan,actor,PlanWorkshop.SHEET,module,ModuleCatalog.GENERAL_SECRETARIAT,m.detail);
            f.id="DEMO-FICHE-"+measureNumber;
            f.put("inventory",PlanWorkshop.inventory(s,module,run.id)).put("means","Exercice · moyens de "+ModuleCatalog.label(module)+" soumis à confirmation avant engagement.");
            for(int i=0;i<3;i++)f.put("lead"+i,"Titulaire "+module+" (fictif)").put("deputy"+i,"Suppléant "+module+" (fictif)")
                .put("contact"+i,"Radio exercice "+module).put("procedure"+i,plan.f("procedure"+i));
            if(ModuleCatalog.HEALTH.equals(module))f.put("objection","Le conducteur sanitaire signale un passage inondable sur l’itinéraire A (exercice).")
                .put("alternative","Faire vérifier le trajet B par les travaux publics avant le départ.");
            var svc=Portal.service(module);int ix=ModuleCatalog.measureIndex(module);
            Record register=Record.of("DEMO-REG-"+measureNumber,ServiceRegister.KIND,"Fiche initiale · "+svc.shortName()+" (exercice)",actor.name(),"Déclaré","Déclaration fictive à revoir en réunion.","Tichy",0,0)
                .put("module",module).put("first",TrainingPlans.property(ix,0)).put("second",TrainingPlans.property(ix,1)).put("source","Atelier pédagogique");
            s.records.put(register.id,register);f.put("specific1",register.f("first")).put("specific2",register.f("second"));
            if(ModuleCatalog.HEALTH.equals(module))f.put("routeA",TerritoryData.load(TerritoryData.TICHY.get(1)).join().get(0).key);
            s.records.put(f.id,f);
        }
    }
    private static void locate(Record r,Record run,int index,int role){
        r.put("exerciseId",run.id).put("training","Tichy").put("latitude",36.663+index%8*.0005)
            .put("longitude",5.15+role*.001+index%9*.0005);
    }
    private static void verify(Record r){r.put("verifiedAt",Instant.now()).put("verifiedBy","Opérateur d’exercice (fictif)");}
}
