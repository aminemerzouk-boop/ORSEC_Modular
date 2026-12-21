package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.util.*;

final class TrainingPlans {
    private record Scenario(String id,String name,String hazard,String signal,String phase2,String recovery,String refuge,String[] work){}
    private static final List<Scenario> CASES=List.of(
        new Scenario("CRUE","Crue et évacuation","Inondations","Deux signalements concordants décrivent une montée des eaux. Le service de veille ouvre la main courante de l’exercice.","Relever les secteurs encore isolés et rapprocher les listes des personnes évacuées.","Faire constater l’état des accès et consigner les conditions de retour.","site d’accueil Alpha",
            new String[]{"Recenser les appels des secteurs isolés et affecter les binômes.","Baliser les accès signalés submergés et tracer les déviations.","Répartir les personnes à orienter entre les deux équipes sanitaires.","Diffuser les centres ouverts et l’heure du prochain point de situation.","Distribuer des kits secs aux familles recensées.","Faire contrôler les branchements des sites d’accueil.","Tenir le registre des arrivées et des places disponibles.","Examiner le passage contesté par le conducteur.","Organiser la distribution d’eau aux centres isolés.","Mettre les lots de pompage à disposition des équipes habilitées.","Tester le relais radio entre accueil et coordination.","Tenir la liste des véhicules et des personnes par rotation.","Cartographier les bâtiments touchés et rapprocher les bilans."}),
        new Scenario("SEISME","Séisme et relogement","Séismes et risques géologiques","Le standard reçoit des signalements de secousses et de bâtiments endommagés dans deux secteurs fictifs.","Croiser les comptes rendus des équipes et les constats des bâtiments.","Réviser les besoins de relogement avec les résultats des expertises.","point de regroupement Bravo",
            new String[]{"Attribuer un secteur de recherche à chaque équipe spécialisée.","Tenir la liste des périmètres établis après les constats.","Organiser la réception des personnes orientées et le soutien psychologique.","Publier uniquement les sites dont l’ouverture est confirmée.","Recenser les familles sans logement et leurs besoins.","Répertorier les anomalies signalées et solliciter le gestionnaire.","Affecter les places après confirmation de l’état du bâtiment.","Faire examiner les ouvrages signalés et notifier les restrictions.","Consigner les anomalies de distribution et organiser un approvisionnement de secours.","Suivre la remise et le retour des lots d’intervention.","Établir une liaison de remplacement avec le point de regroupement.","Affecter une navette aux personnes orientées vers le relogement.","Tenir un registre des expertises et des restrictions par bâtiment."}),
        new Scenario("FORET","Feu de forêt et mise à l’abri","Feux de forêt","Deux observateurs signalent des fumées en lisière du secteur d’exercice.","Recouper les signalements de fumée et les listes d’accueil.","Consigner la remise en service des équipements et les besoins des ménages déplacés.","centre d’accueil Charlie",
            new String[]{"Recenser les demandes de secours transmises par le secteur exposé.","Contrôler l’accès aux zones concernées et les passages autorisés.","Organiser l’accueil sanitaire des personnes orientées depuis le secteur enfumé.","Diffuser la consigne validée et les lieux d’accueil disponibles.","Organiser les repas et l’accompagnement des personnes déplacées.","Demander l’état des équipements exposés au gestionnaire de réseau.","Vérifier les places utilisables dans le centre d’accueil de repli.","Inspecter les accès signalés pour les véhicules de service.","Confirmer les points de distribution utilisables pour la population.","Tenir le registre de remise des équipements de protection.","Vérifier la continuité des échanges entre les équipes éloignées.","Planifier les rotations des navettes selon les listes d’embarquement.","Consolider les constats des secteurs touchés et les besoins de remise en état."}));
    private static final String[] KIT={"2 binômes et 2 radios","2 patrouilles et 1 lot de balisage","2 équipes, 1 véhicule sanitaire et 2 radios","1 agent de diffusion et 1 bulletin","2 agents et 30 kits","1 binôme technique et 1 lot de contrôle","2 agents d’accueil et 24 places","1 équipe de reconnaissance et 1 véhicule","1 équipe et 1 citerne pédagogique","1 magasinier et 2 lots d’intervention","1 binôme radio et 3 terminaux","2 conducteurs et 2 navettes","2 évaluateurs et 1 registre sectoriel"};
    private static final String[][] SPEC={{"Secteur Alpha","Point de regroupement Alpha"},{"Accès au site","Contrôle Alpha"},{"Unité sanitaire Alpha","6 admissions d’exercice"},{"Familles recensées","Bulletin communal"},{"Dépôt pédagogique","30 kits"},{"Site d’accueil","Groupe de réserve fictif"},{"Centre Alpha","24 places d’exercice"},{"Passage d’accès","Tronçon B examiné"},{"Site de distribution","1 citerne d’exercice"},{"Dépôt central","2 lots contrôlés"},{"Liaison accueil–coordination","Canal radio secondaire"},{"Parc communal","2 équipages de navette"},{"Secteur d’exercice","Fiche de constat initiale"}};
    static boolean upgradeDemo(State s){
        Record campaign=s.get("DEMO-SG-TICHY");if(campaign==null||!TichyPlan.DRAFT.equals(campaign.status)||!campaign.f("edition").startsWith("Exercice fictif")||!campaign.f("compiled").isBlank())return false;
        boolean changed=false;
        if(campaign.f("reason").isBlank()&&campaign.version==1){campaign.put("reason","Examiner l’objection du conducteur sanitaire.").put("scope","Commune de Tichy · exercice fictif").put("due",java.time.LocalDate.now().plusDays(2));campaign.version++;changed=true;}
        for(int i=1;i<=13;i++){String module=ModuleCatalog.measureModule(i);String id="DEMO-REG-"+i;
            if(s.get(id)==null){Record r=Record.of(id,ServiceRegister.KIND,Portal.service(module).register()+" (exercice)",ModuleCatalog.executionContext(module).name(),"Déclaré","Fiche initiale pédagogique","Tichy",0,0).put("module",module).put("first",property(i,0)).put("second",property(i,1)).put("source","Atelier pédagogique");s.records.put(id,r);changed=true;}}
        Record health=s.get("DEMO-FICHE-3");if(health!=null&&health.version==1&&health.f("routeA").isBlank()&&PlanWorkshop.last(PlanWorkshop.history(s,campaign),PlanWorkshop.MINUTES,"")==null){
            health.put("routeA",TerritoryData.load(TerritoryData.TICHY.get(1)).join().get(0).key);health.version++;changed=true;}return changed;
    }
    static String property(int index,int field){return SPEC[index-1][field];}
    static boolean install(State s){
        boolean added=false;
        for(Scenario c:CASES){
            String id="MODELE-"+c.id;if(s.get(id)!=null)continue;
            List<TerritoryData.Feature> roads=TerritoryData.load(TerritoryData.TICHY.get(1)).join();
            var a=roads.get(0);var b=roads.stream().filter(f->!f.key.equals(a.key)).findFirst().orElseThrow();
            Record p=PlanWorkshop.draft("Modèle d’exercice · "+c.name,c.hazard);p.id=id;p.title=c.name+" · Tichy (exercice fictif)";
            p.detail="Scénario pédagogique. Tous les effectifs, capacités, constats terrain et visas ci-dessous sont simulés. "+c.signal;
            p.put("template","Oui").put("workflow","2").put("source","Structure communale de Tichy et fiches fictives du scénario "+c.id)
                .put("reason","Tester la coordination des 13 services pour "+c.name).put("scope","Tichy · exercice sur table").put("due","2026-11-25")
                .put("procedure0",c.signal).put("procedure1",c.phase2).put("procedure2",c.recovery).put("logistics","Registre au "+c.refuge+" (exercice). Le magasinier inscrit les entrées, sorties et besoins résiduels.");
            s.records.put(id,p);int i=0;
            for(Record measure:PlanWorkshop.modules(s,p)){
                String measureNumber=measure.f("code"),module=ModuleCatalog.moduleForMeasure(measure);
                Role actor=ModuleCatalog.executionContext(module);
                Record f=PlanWorkshop.message(p,actor,PlanWorkshop.SHEET,module,ModuleCatalog.GENERAL_SECRETARIAT,c.work[i]);f.id=id+"-F"+measureNumber;
                f.put("inventory",KIT[i]+" · inventaire d’exercice").put("means",KIT[i]).put("team","Unité "+c.id+"-"+measureNumber).put("trigger",c.signal).put("authority","Coordination de l’exercice")
                    .put("call","Permanence "+measure.f("organisation")).put("assembly",c.refuge).put("destination","Secrétariat général, main courante "+id)
                    .put("fallback","Signaler l’indisponibilité au coordinateur et demander l’appui du suppléant avant la nouvelle affectation.")
                    .put("evidence","Registre fictif "+id+"-INV-"+measureNumber).put("checkDate","2026-11-24").put("specific1",SPEC[i][0]).put("specific2",SPEC[i][1]);
                for(int j=0;j<3;j++)f.put("lead"+j,"Chef d’unité "+c.id+"-"+measureNumber+" (fictif)").put("deputy"+j,"Adjoint "+c.id+"-"+measureNumber+" (fictif)")
                    .put("contact"+j,"Indicatif d’exercice "+module).put("procedure"+j,j==0?c.work[i]:j==1?"Vérifier le résultat et les moyens restants pour la tâche suivante. "+c.work[i]:"Clore la fiche du module, restituer les moyens et joindre le bilan. "+c.recovery);
                if(ModuleCatalog.HEALTH.equals(module))f.put("routeA",a.key).put("objection","Accessibilité du passage initial contestée dans le scénario.").put("alternative",b.key);
                s.records.put(f.id,f);i++;
            }
            Role command=ModuleCatalog.executionContext(ModuleCatalog.GENERAL_SECRETARIAT);
            Record meet=PlanWorkshop.message(p,command,PlanWorkshop.MEETING,"",PlanWorkshop.ALL,"Examiner le passage et le maintien de la capacité d’accueil.").put("date","2026-11-24T09:00");meet.id=id+"-REUNION";s.records.put(meet.id,meet);
            Record pv=PlanWorkshop.message(p,command,PlanWorkshop.MINUTES,"",PlanWorkshop.ALL,"Tester le tronçon B et faire confirmer l’accès par les deux services.")
                .put("attendees","SG et représentants des 13 modules (fictifs)").put("meeting",meet.id).put("routeA",a.key).put("routeB",b.key)
                .put(PlanWorkshop.moduleField("sheet",ModuleCatalog.HEALTH),id+"-F3")
                .put(PlanWorkshop.moduleField("decision",ModuleCatalog.HEALTH),"Retenir B sous réserve des deux reconnaissances.")
                .put("reason","Objection du conducteur au trajet A.").put("expected","Deux constats indépendants.");pv.id=id+"-PV";s.records.put(pv.id,pv);
            Record choice=PlanWorkshop.message(p,command,RevisionFlow.FINAL,"",PlanWorkshop.ALL,"B retenu pour cet exercice sur table uniquement.").put("parent",pv.id).put("routeB",b.key).put("fallback","Suspendre la rotation et solliciter un nouvel accès auprès de Travaux publics.");
            String proofRecipients=String.join(",",ModuleCatalog.GENERAL_SECRETARIAT,RevisionFlow.ROUTE_PROOF_MODULES.get(0),RevisionFlow.ROUTE_PROOF_MODULES.get(1));
            for(String module:RevisionFlow.ROUTE_PROOF_MODULES){String measureNumber=Integer.toString(ModuleCatalog.measureIndex(module));
                Role actor=ModuleCatalog.executionContext(module);
                Record f=PlanWorkshop.message(p,actor,RevisionFlow.PROOF,module,proofRecipients,"Constat simulé consigné pour le scénario "+c.name)
                    .put("parent",pv.id).put("routeB",b.key).put("author","Responsable fictif "+ModuleCatalog.label(module))
                    .put("source",id+"-CONSTAT-"+module).put("day","2026-11-24").put("result","Confirmé");
                f.id=id+"-V"+measureNumber;s.records.put(f.id,f);choice.put(PlanWorkshop.moduleField("proof",module),f.id);}
            choice.id=id+"-ARBITRAGE";s.records.put(choice.id,choice);
            p.put("compiled",PlanWorkshop.signature(s,p));PlanWorkshop.compile(s,p,null,1);
            String[] materials={"Radio=2","Protection=2","Ambulance=1;Matériel médical=2","Radio=1","Nourriture=30","Groupe électrogène=1","Lit=24","Véhicule=1","Eau=1","Protection=2","Radio=3","Bus=2","Radio=1"};
            for(int k=1;k<=13;k++){Record m=s.get(TichyPlan.measureId(p.id,k));for(int j=0;j<3;j++)m.put("needs"+j,materials[k-1]);}
            p.status=TichyPlan.APPROVED;p.put("apcauthority","APC simulée").put("apcref","FICTIF-"+id+"-APC").put("apcdate","2026-11-24")
                .put("dairaauthority","Daïra simulée").put("dairaref","FICTIF-"+id+"-DAIRA").put("dairadate","2026-11-25");
            p.put("reviewDigest",TichyPlanReview.inspect(s,p).digest());p.updated=1;added=true;
        }
        return added;
    }
}
