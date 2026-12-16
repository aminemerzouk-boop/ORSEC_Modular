package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

final class TichyExercise {
    static final String RUN="TICHY_RUN", CHECK="TICHY_CHECK", REVIEW="TICHY_REVIEW";
    static final List<String> RUN_STATES=List.of("EN COURS","TERMINÉ");
    static final List<String> REVIEW_STATES=List.of("RETENU","ÉCARTÉ");
    static final List<String> FAILURES=List.of("Route bloquée","Équipe sans réponse","Pompe hors service",
        "Centre indisponible","Coupure d’eau","Coupure d’électricité","Ambulance indisponible","Afflux de victimes");
    static final List<String> CATEGORIES=List.of("Véhicule","Ambulance","Bateau","Bus","Engin","Pompe","Groupe électrogène",
        "Matériel médical","Radio","Protection","Tente","Lit","Eau","Carburant","Nourriture","Tuyaux","Camion","Autre");

    record Need(String category, int count) {}
    record Impact(int minute,String name) {}
    record Summary(int demand, int capacity, int gap, int medical, int medicalNeed,
                   List<String> centres, List<String> failures, List<String> alternatives) {
        String report() {
            return "HÉBERGEMENT · "+demand+" personnes en attente / "+capacity+" places vérifiées / "+gap+" à couvrir"
                +"\nSANTÉ · "+medicalNeed+" orientations / "+medical+" places vérifiées / "+Math.max(0,medicalNeed-medical)+" à couvrir"
                +"\n\nCENTRES\n"+join(centres)+"\n\nINCIDENTS INJECTÉS\n"+join(failures)
                +"\n\nPISTES À VALIDER\n"+join(alternatives);
        }
    }
    record Advice(String header,List<String> items) {
        String report() { return header+"\n"+join(items); }
    }

    static String join(List<String> lines) { return lines.isEmpty()?"Aucun élément.":String.join("\n",lines); }

    static List<Need> requirements(String raw) {
        List<Need> result=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(String line:raw.split("[;\\r\\n]+")) {
            if(line.isBlank()) continue;
            String[] parts=line.split("=", -1);
            try {
                String category=parts[0].trim();
                int n=parts.length==2?Integer.parseInt(parts[1].trim()):0;
                if(CATEGORIES.contains(category)&&n>0&&n<=1_000_000&&seen.add(category)) {
                    result.add(new Need(category,n));
                    continue;
                }
            } catch(RuntimeException ignored) {}
            throw new IllegalArgumentException("Besoin invalide. Exemple : Pompe=1 ; Tuyaux=2.");
        }
        return result;
    }

    static List<Impact> impacts(String raw) {
        List<Impact> result=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(String line:raw.split("[;\\r\\n]+")) {
            if(line.isBlank()) continue;
            String[] parts=line.split("=",2);
            try {
                int min=Integer.parseInt(parts[0].trim());
                String fail=parts[1].trim();
                if(min>=0&&min<=1440&&FAILURES.contains(fail)&&seen.add(fail)) {
                    result.add(new Impact(min,fail));
                    continue;
                }
            } catch(RuntimeException ignored) {}
            throw new IllegalArgumentException("Injection invalide. Exemple : 10=Route bloquée.");
        }
        result.sort(Comparator.comparingInt(Impact::minute));
        return result;
    }

    static List<Impact> defaultImpacts() {
        return List.of(new Impact(10,FAILURES.get(0)),new Impact(20,FAILURES.get(1)),
            new Impact(30,FAILURES.get(2)),new Impact(40,FAILURES.get(3)));
    }

    static List<Impact> active(Record run) {
        return impacts(run.f("impacts")).stream().filter(x->x.minute<=run.number).toList();
    }

    static String id(Record run,String suffix) { return run.id+"-"+suffix; }

    static void seed(State s, Record run, long time) {
        List<Record> records=new ArrayList<>();
        Record report=demo(run,"SIG","REPORT","Appel d’exercice · "+run.f("hazard"),"PC07","NON_VÉRIFIÉ",0,0,36.6682,5.1635)
            .put("type",scenarioEventType(run.f("hazard"))).put("atRisk",run.capacity).put("area","Littoral de Tichy · point simulé").put("source","Téléphone");
        report.detail="Signalement fictif : "+run.f("hazard")+". À confirmer sur le terrain.";
        records.add(report);
        records.add(verified(demo(run,"A","SHELTER","Exercice · Centre A","PC06","OUVERT",10,60,36.6670,5.1562),time).put("usableCapacity",60));
        records.add(verified(demo(run,"B","SHELTER","Exercice · Centre B","PC06","OUVERT",0,30,36.6643,5.1598),time).put("usableCapacity",30));
        records.add(demo(run,"C","SHELTER","Exercice · Centre C à vérifier","PC06","PRÊT",0,35,36.6652,5.1515));
        records.add(verified(demo(run,"FS","FACILITY","Exercice · Unité sanitaire","PC04","OUVERT",4,12,36.6687,5.1558),time).put("usableCapacity",12).put("specialty","Soins généraux"));
        records.add(team(run,"SEC","Protection civile","PC02","Sauvetage",time));
        records.add(team(run,"ORD","Sécurité","PC03","Sécurité",time));
        records.add(team(run,"MED","Santé","PC04","Médical",time));
        records.add(team(run,"TP","Travaux publics","PC05","Travaux",time));
        records.add(team(run,"LOG","Accueil et transport","PC06","Logistique",time));
        records.add(stock(run,"POM","Pompes mobiles","PC05","Pompe",2,2,1,time));
        records.add(stock(run,"TUY","Tuyaux","PC05","Tuyaux",3,3,2,time));
        records.add(stock(run,"ELEC","Groupes électrogènes","PC05","Groupe électrogène",2,1,1,time));
        records.add(stock(run,"CARB","Lots de carburant","PC05","Carburant",2,2,1,time));
        records.add(stock(run,"CAM","Camions des travaux publics","PC05","Camion",15,15,11,time));
        records.add(stock(run,"BUS","Autobus","PC06","Bus",3,2,2,time));
        records.add(stock(run,"AMB","Ambulances","PC04","Ambulance",2,2,1,time));
        records.add(stock(run,"BAT","Bateau","PC02","Bateau",1,1,1,time));
        records.add(stock(run,"EAU","Lots d’eau","PC06","Eau",3,3,2,time));
        for(Record r:records) { r.updated=time; s.records.put(r.id,r); }
    }

    private static String scenarioEventType(String hazard) {
        return switch(TichyPlan.HAZARDS.indexOf(hazard)){
            case 0->"Séisme";case 1->"Inondation";case 2->"Catastrophe climatique";
            case 3->"Incendie";case 4->"Accident industriel";case 6->"Épidémie";
            case 8->"Pollution";default->"Autre événement majeur";
        };
    }

    private static Record demo(Record run,String suffix,String kind,String title,String owner,String status,
                               int number,int capacity,double lat,double lon) {
        return Record.of(id(run,suffix),kind,title,owner,status,"Donnée fictive pour atelier.","Tichy",number,capacity)
            .put("training","Tichy").put("exerciseId",run.id).put("latitude",lat).put("longitude",lon);
    }

    private static Record verified(Record r,long time) {
        for(String service:TichyInventory.SERVICES) r.put(service,"Oui");
        return r.put("verifiedAt",Instant.ofEpochMilli(time)).put("verifiedBy","Équipe de démonstration")
            .put("authorized","Oui").put("beds",r.capacity-r.number);
    }

    private static Record team(Record run,String suffix,String title,String role,String skill,long time) {
        return demo(run,suffix,"TEAM","Exercice · Équipe "+title,role,"DISPONIBLE",4,0,36.6675,5.1581)
            .put("specialty",skill).put("verifiedAt",Instant.ofEpochMilli(time)).put("verifiedBy","Équipe de démonstration");
    }

    private static Record stock(Record run,String suffix,String title,String role,String category,int plan,int total,int confirmed,long time) {
        return demo(run,suffix,"RESOURCE","Exercice · "+title,role,"DISPONIBLE",0,total,36.6679,5.1586)
            .put("category",category).put("plannedStock",plan).put("confirmedStock",confirmed).put("supplier",role)
            .put("verifiedAt",Instant.ofEpochMilli(time)).put("verifiedBy","Équipe de démonstration")
            .put("unavailableReason",confirmed==total?"":"Panne ou moyen mobilisé hors site (exercice)");
    }

    static Record exampleNeeds(Record measure) {
        return measure.copy().put("needs0",switch(measure.intField("code")) {
            case 1 -> "Bateau=1"; case 3 -> "Ambulance=1"; case 5 -> "Eau=2";
            case 6 -> "Groupe électrogène=1"; case 8 -> "Pompe=1;Tuyaux=2;Groupe électrogène=1;Carburant=1;Camion=1";
            case 12 -> "Bus=2"; default -> measure.f("needs0");
        }).put("source","Gabarit pédagogique Tichy · quantités fictives · "+measure.f("source"));
    }

    static Summary simulate(State s, Record run) {
        List<Impact> active=active(run);
        Set<String> names=active.stream().map(Impact::name).collect(Collectors.toSet());
        List<Record> local=s.byKind("SHELTER").stream().filter(r->TichyPlan.scope(r).equals(run.id)).toList();
        List<String> options=new ArrayList<>(), lines=new ArrayList<>();
        int available=0, medical=s.byKind("FACILITY").stream().filter(r->TichyPlan.scope(r).equals(run.id))
            .mapToInt(TichyInventory::freePlaces).sum();
        for(Record r:local) {
            String failure=centreFailure(run,r,names);
            int places=failure.isBlank()?TichyInventory.freePlaces(r):0;
            available+=places;
            lines.add("• "+r.title+" : "+places+" place(s) · "+(failure.isBlank()?TichyInventory.status(r):failure)
                +" · vérification "+verifiedAt(r));
            if(places>0) options.add("• "+r.title+" : examiner jusqu’à "+places+" places. Confirmer l’accès et le transport.");
        }
        int arrived=s.byKind("EVACUATION").stream().filter(r->TichyPlan.scope(r).equals(run.id)&&!r.status.equals("ANNULÉE")).mapToInt(r->r.number).sum();
        int housed=s.byKind("ADMISSION").stream().filter(r->TichyPlan.scope(r).equals(run.id)&&r.f("destinationKind").equals("SHELTER")).mapToInt(r->r.number).sum();
        int admitted=s.byKind("ADMISSION").stream().filter(r->TichyPlan.scope(r).equals(run.id)&&r.f("destinationKind").equals("FACILITY")).mapToInt(r->r.number).sum();
        int demand=Math.max(0,run.capacity+(names.contains("Afflux de victimes")?30:0)-arrived-housed);
        int medNeed=Math.max(0,run.intField("medical")+(names.contains("Afflux de victimes")?5:0)-admitted);
        int gap=Math.max(0,demand-available);
        if(gap>0) options.add("• Demander "+gap+" places supplémentaires via le PCF. Étudier des rotations après validation des destinations.");
        if(medNeed>medical) options.add("• Demander un renfort sanitaire pour "+(medNeed-medical)+" orientations via le poste santé.");
        if(names.contains("Route bloquée")) options.add("• Faire vérifier une déviation et la consigner dans le SIG avant utilisation.");
        if(names.contains("Équipe sans réponse")) options.add("• Relancer l’alerte, contacter le suppléant et confirmer le départ.");
        if(names.contains("Pompe hors service")) options.add("• Comparer les moyens de pompage restants et demander un renfort si nécessaire.");
        if(names.contains("Ambulance indisponible")) options.add("• Vérifier les moyens de transport sanitaire auprès du poste santé.");
        return new Summary(demand,available,gap,medical,medNeed,lines,
            active.stream().map(x->"• T+"+x.minute+" min · "+x.name).toList(),options);
    }

    static boolean fails(State state,Record record,String suffix,String cause) {
        Record run=state.get(TichyPlan.scope(record));
        return run!=null&&record.id.equals(id(run,suffix))&&active(run).stream().anyMatch(i->i.name.equals(cause));
    }

    static String centreFailure(State state,Record centre) {
        Record run=state.get(TichyPlan.scope(centre));
        return run==null?"":centreFailure(run,centre,active(run).stream().map(Impact::name).collect(Collectors.toSet()));
    }

    private static String centreFailure(Record run,Record r,Set<String> names) {
        if(r.id.equals(id(run,"B"))&&names.contains("Centre indisponible")) return "Fermeture injectée";
        if(r.id.equals(id(run,"A"))&&names.contains("Coupure d’eau")) return "Coupure d’eau injectée";
        if(r.id.equals(id(run,"A"))&&names.contains("Coupure d’électricité")) return "Coupure électrique injectée";
        return "";
    }

    static Advice recommend(State state, Record measure, String phase, Record mission, Record run) {
        if(run!=null) measure=exampleNeeds(measure);
        int phaseIndex=TichyPlan.PHASES.indexOf(phase);
        List<Need> needs=requirements(measure.f("needs"+phaseIndex));
        String owner=measure.f("post"), skill=measure.f("specialty");
        String scope=run!=null?run.id:TichyPlan.scope(mission), except=mission==null?"":mission.id;
        Set<String> failed=run==null?Set.of():active(run).stream().map(Impact::name).collect(Collectors.toSet());
        List<String> lines=new ArrayList<>();
        List<Record> teams=state.byKind("TEAM").stream().filter(t->TichyPlan.scope(t).equals(scope)&&t.owner.equals(owner)
            &&!skill.isBlank()&&skill.equals(t.f("specialty"))&&TichyInventory.verified(t)
            &&!t.status.equals("INDISPONIBLE")&&!Catalog.teamBusy(state,t.id,except)
            &&!(run!=null&&t.id.equals(id(run,"TP"))&&failed.contains("Équipe sans réponse"))).toList();
        lines.add(skill.isBlank()?"• Qualification requise à renseigner.":teams.isEmpty()
            ?"• Aucune équipe "+skill+" vérifiée et libre pour "+owner+". Examiner un renfort."
            :"• Équipes "+skill+" : "+teams.stream().map(x->x.title+" ("+x.number+" personnes · "+verifiedAt(x)+")").collect(Collectors.joining("; ")));
        if(needs.isEmpty()) lines.add("• Quantités non renseignées pour cette phase. Faire valider la fiche 09 ou un gabarit.");
        for(Need n:needs) {
            List<Record> all=state.byKind("RESOURCE").stream().filter(r->TichyPlan.scope(r).equals(scope)
                &&r.f("category").equals(n.category)&&TichyInventory.verified(r)).toList();
            int remaining=n.count;
            for(Record r:all) {
                if(!r.owner.equals(owner)) continue;
                int free=TichyInventory.free(state,r,except);
                if(run!=null&&(r.id.equals(id(run,"POM"))&&failed.contains("Pompe hors service")
                    ||r.id.equals(id(run,"AMB"))&&failed.contains("Ambulance indisponible"))) free=0;
                int offer=Math.min(remaining,free);
                if(offer>0) lines.add("  • "+r.title+" : proposer "+offer+" sur "+free+" libre(s) · vérification "+verifiedAt(r));
                remaining-=offer;
            }
            lines.add("• "+n.category+" : "+n.count+" requis / "+(n.count-remaining)+" proposés / "+remaining+" manquant(s).");
            if(remaining>0) {
                List<Record> other=all.stream().filter(r->!r.owner.equals(owner)&&TichyInventory.free(state,r,"")>0).toList();
                lines.add(other.isEmpty()?"  Examiner une demande de renfort."
                    :"  Examiner un renfort auprès de "+other.stream().map(r->r.owner+" ("+TichyInventory.free(state,r,"")+" · "+verifiedAt(r)+")").distinct().collect(Collectors.joining(", "))+".");
            }
        }
        return new Advice(measure.title+" · "+phase+" · "+measure.f("organisation")+"\nSource : "+measure.f("source")
            +"\nLes disponibilités affichées excluent les engagements sur d’autres missions.",lines);
    }

    static String verifiedAt(Record r) { return TichyInventory.verified(r)?r.f("verifiedAt")+" / "+r.f("verifiedBy"):"non confirmée"; }

    static void validate(State state,Record r,Record old) {
        if(r.kind.equals(RUN)) {
            impacts(r.f("impacts"));
            TichyPlan.check(r.capacity>=0&&r.capacity<=100000&&r.number>=0&&r.number<=1440&&r.intField("medical")>=0&&r.intField("medical")<=100000,"Paramètres d’exercice hors limites.");
            TichyPlan.check(TichyPlan.HAZARDS.contains(r.f("hazard")),"Aléa requis.");
            if(old==null) TichyPlan.check(r.status.equals("EN COURS"),"Démarrez l’exercice avant de le terminer.");
            else TichyPlan.check(old.status.equals("EN COURS")&&r.number>=old.number&&r.capacity==old.capacity
                 &&List.of("hazard","impacts","medical").stream().allMatch(k->r.f(k).equals(old.f(k))),"Scénario initial figé. Avancez l’horloge ou créez un autre exercice.");
        }
        if(r.kind.equals(CHECK)) {
            Record run=TichyPlan.require(state,r.f("exerciseId"),RUN);
            Record team=TichyPlan.require(state,r.f("teamId"),"TEAM");
            TichyPlan.check(old==null&&run.status.equals("EN COURS")&&TichyPlan.scope(team).equals(run.id)
                &&(r.owner.equals(team.owner)||r.owner.equals("PC01"))&&!r.detail.isBlank(),"Vérification d’exercice invalide.");
        }
        if(r.kind.equals(REVIEW)) {
            TichyPlan.check(old==null&&!r.detail.isBlank()&&!r.f("basis").isBlank(),"Décision et proposition requises.");
            if(!r.f("exerciseId").isBlank()) TichyPlan.require(state,r.f("exerciseId"),RUN);
            if(!r.f("missionId").isBlank()) TichyPlan.require(state,r.f("missionId"),"MISSION");
        }
    }

    static String exerciseReport(State state,Record run) {
        String scope=run.id;
        List<Record> events=state.byKind("EVENT").stream().filter(r->TichyPlan.scope(r).equals(scope)).toList();
        List<Record> victims=state.byKind("PATIENT").stream().filter(r->TichyPlan.scope(r).equals(scope)).toList();
        long waiting=victimsWaiting(state,victims);
        List<Record> checks=state.byKind(CHECK).stream().filter(r->TichyPlan.scope(r).equals(scope)).toList();
        List<Record> decisions=state.byKind(TichyPlan.DECISION).stream().filter(r->TichyPlan.scope(r).equals(scope)).toList();
        List<Record> alerts=state.byKind("ALERT").stream().filter(r->TichyPlan.scope(r).equals(scope)).toList();
        List<Record> recommendations=state.byKind(REVIEW).stream().filter(r->TichyPlan.scope(r).equals(scope)).toList();
        long arrived=state.byKind("EVACUATION").stream().filter(r->TichyPlan.scope(r).equals(scope)&&!r.status.equals("ANNULÉE")).mapToLong(r->r.number).sum();
        long gaps=state.byKind("RESOURCE").stream().filter(r->TichyPlan.scope(r).equals(scope))
            .mapToLong(r->Math.max(0,r.intField("plannedStock")-TichyInventory.free(state,r,""))).sum();
        return run.title+" · "+run.status+" · T+"+run.number+" min\n"
            +events.size()+" événement(s) · "+victims.size()+" dossier(s) victime · "+waiting+" à orienter · "+arrived+" arrivée(s) d’évacuation"
            +"\n"+gaps+" unités d’écart entre le plan d’exercice et les moyens libres"
            +"\n\n"+simulate(state,run).report()
            +"\n\nDÉCISIONS\n"+join(decisions.stream().map(r->r.status+" · "+r.f("decidedAt")+" · "+r.detail).toList())
            +"\n\nALERTES\n"+join(alerts.stream().flatMap(a->TichyAlerts.tracking(state,a).stream()).toList())
            +"\n\nCONTRÔLE DU MATÉRIEL\n"+join(checks.stream().map(r->r.status+" · "+r.title+" · "+r.detail).toList())
            +"\n\nRECOMMANDATIONS EXAMINÉES\n"+join(recommendations.stream().map(r->r.status+" · "+r.title+" · "+r.detail).toList());
    }

    private static long victimsWaiting(State s,List<Record> victims) {
        return victims.stream().filter(v->Catalog.needsDestination(s,v,"FACILITY")||Catalog.needsDestination(s,v,"SHELTER")).count();
    }
}
