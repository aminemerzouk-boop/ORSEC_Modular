package dz.orsec.core;
import dz.orsec.core.Domain.*;import dz.orsec.core.Domain.Record;import java.util.*;
/** Persistent instructor session; progress is validated against authoritative business records. */
public final class Exercise {
 public static final String ID="EXERCISE-CURRENT";public static final List<String> SCENARIOS=List.of("Incendie","Inondation","Séisme");
 public record Step(String title,Set<String> actors,String instruction){}
 public static final List<Step> STEPS=List.of(
 new Step("Prise de poste",Set.of("PC01","PC02","PC03","PC04","PC05","PC06","PC07"),"Ouvrez Simulation et confirmez la présence de votre module. Information du public valide le départ; les autres modules peuvent rejoindre ensuite."),
 new Step("Réception des trois appels",Set.of("PC07"),"Information du public : Signalements → Nouveau → Préremplir → choisir les exemples 1, 2, 3, puis enregistrer chacun."),
 new Step("Évaluation et activation",Set.of("PC01"),"Secrétariat général : rattachez les trois appels à un événement, évaluez la gravité et consignez la décision d'activation d'exercice."),
 new Step("Ordre interservices",Set.of("PC01"),"Secrétariat général : Communications → Nouvelle → ordre urgent aux modules Secours et évacuation, Sécurité publique et Travaux publics; liez-le à l'événement et demandez un accusé."),
 new Step("Accusés de réception",Set.of("PC02","PC03","PC05"),"Secours et évacuation, Sécurité publique et Travaux publics : ouvrez l'ordre dans Communications puis cliquez Accuser réception."),
 new Step("Objectifs initiaux",Set.of("PC01"),"Secrétariat général : créez les missions Secours et évacuation, Sécurité publique et Travaux publics avec les boutons de scénario; état initial À affecter."),
 new Step("Engagement des organismes",Set.of("PC02","PC03","PC05"),"Dans chaque mission : Équipes & moyens → préremplir, enregistrer; Accepter puis En cours, enregistrer chaque état."),
 new Step("Accès et premier bilan",Set.of("PC02","PC03","PC05"),"Sécurité publique restreint les accès A/B avec ses unités; Travaux publics reprend B. Secours et évacuation enregistre les victimes 1 et 2 puis son bilan intermédiaire."),
 new Step("Préparer la coupure",Set.of("PC07"),"Information du public annonce la coupure simulée de Secours et évacuation et Travaux publics. À l'étape suivante leurs clients gardent les consignes en cache."),
 new Step("Continuité hors ligne et reprise",Set.of("PC02","PC05","PC04","PC06"),"Secours et évacuation : victimes 3–6 et bilan. Travaux publics : réouvrir B et bilan. Santé et salubrité et Hébergement provisoire transmettent leur disponibilité au Secrétariat général. Les deux modules isolés montrent leur file puis cliquent Reconnecter dans Synchronisation. Information du public attend six victimes et les transmissions reçues."),
 new Step("Orientations et admissions",Set.of("PC01","PC04","PC06"),"Secrétariat général prépare Santé et Hébergement depuis les besoins. Santé et salubrité et Hébergement provisoire affectent et démarrent leur mission puis admettent les quatre personnes de leur circuit."),
 new Step("Fin du secours, coordination active",Set.of("PC02"),"Secours et évacuation termine sa mission avec résultat et compte rendu. Santé et salubrité et Hébergement provisoire gardent leurs missions En cours. Montrez que l'événement reste actif."),
 new Step("Bilan interservices",Set.of("PC01","PC03","PC04","PC05","PC06"),"Sécurité publique et Travaux publics rouvrent les accès A/B; levez les alertes; terminez les autres missions avec bilan. Les personnes restent accueillies et les structures conservent leurs occupations."),
 new Step("Consigne finale et accusés",Set.of("PC01","PC02","PC03","PC04","PC05","PC06","PC07"),"Secrétariat général diffuse une décision finale à tous les modules participants avec accusé demandé. Chaque destinataire l'ouvre et accuse réception."),
 new Step("Décision de levée",Set.of("PC01"),"Secrétariat général : Événement → Revue et levée ORSEC. Vérifiez les blocages, consignez autorité, référence, date, motif, relais hébergement et REX; décidez la levée puis la clôture."),
 new Step("Retour d'expérience",Set.of(ModuleCatalog.EXPERTISE),"Expertise et bilan consulte le journal et le bilan d'exercice, puis valide la dernière étape; le plan préparé et les rapports sont conservés."));
 public static void actorBadges(javafx.scene.layout.FlowPane pane,State s){
  pane.getChildren().clear();Record x=current(s);if(x==null)return;
  SimulationScenario scenario=scenario(x);
  if(scenario!=null){
   SimulationScenario.TimelineStep current=scenario.timeline.get(Math.max(0,Math.min(scenario.timeline.size()-1,x.number)));
   for(SimulationScenario.ModuleParticipation participant:scenario.modules){
    boolean acting=current.participantModules.contains(participant.code);
    boolean ready=s.get(readyIdForRun(run(s),participant.code))!=null;
    javafx.scene.control.Label badge=new javafx.scene.control.Label("▣ "+ModuleCatalog.label(participant.code)
        +(participant.required?" · requis":" · appui")+(acting?" · actif":"")+(ready?" · prêt":""));
    badge.setStyle("-fx-background-color:"+(acting?"#267a6b":"#2c414f")+";-fx-text-fill:#ffffff;-fx-padding:4 8;-fx-background-radius:5;");
    javafx.scene.control.Tooltip.install(badge,new javafx.scene.control.Tooltip(participant.responsibility+(ready?" · présence confirmée":" · présence non confirmée")));
    pane.getChildren().add(badge);
   }
   return;
  }
  Set<String> activeModules=new HashSet<>(participantModules(step(x)));
  for(ModuleCatalog.Module module:ModuleCatalog.modules()){
   boolean acting=activeModules.contains(module.code());boolean facilitator=module.code().equals(ModuleCatalog.EXPERTISE);
   boolean ready=acting&&moduleReady(s,module.code());
   String activity=facilitator?(acting?(ready?" · facilitateur · prêt":" · facilitateur · étape active"):" · facilitateur")
       :acting?(ready?" · prêt":" · attendu"):" · appui possible";
   javafx.scene.control.Label badge=new javafx.scene.control.Label("▣ "+module.label()+activity);
   badge.setStyle("-fx-background-color:"+(acting||facilitator?Appearance.defaultAccent(module.executionContext()):"#2c414f")
       +";-fx-text-fill:#ffffff;-fx-padding:4 8;-fx-background-radius:5;");
   String tooltip=facilitator?(acting?"Expertise et bilan réalise le retour d'expérience de l'étape en cours."
       :"Le module Expertise et bilan pilote l'exercice partagé.")
       :acting?ready?"Présence confirmée pour l'étape en cours.":"Module attendu pour l'étape en cours."
       :"Module disponible en appui; non requis par cette étape.";
   javafx.scene.control.Tooltip.install(badge,new javafx.scene.control.Tooltip(tooltip));pane.getChildren().add(badge);
  }
 }
 public static Record current(State s){return s.get(ID);}public static String run(State s){Record x=current(s);return x==null?"":x.f("run");}
 public static Step step(Record x){return STEPS.get(Math.max(0,Math.min(STEPS.size()-1,x.number)));}
 public static List<String> participantModules(Step legacyStep){
  if(legacyStep==null)return List.of();
  EnumSet<Role> legacyActors=EnumSet.noneOf(Role.class);
  Set<String> assignedModules=new HashSet<>();
  for(String value:legacyStep.actors()){
   String explicitModule=ModuleCatalog.canonicalCode(value);
   if(explicitModule!=null){assignedModules.add(explicitModule);continue;}
   try{legacyActors.add(Role.valueOf(value));}catch(RuntimeException ignored){}
  }
  for(Role actor:legacyActors){
   for(String module:ModuleCatalog.legacyModulesFor(actor))
    if(!module.equals(ModuleCatalog.EXPERTISE))assignedModules.add(module);
  }
  return ModuleCatalog.modules().stream().filter(module->assignedModules.contains(module.code()))
      .map(ModuleCatalog.Module::code).toList();
 }
 public static List<String> participantModules(Record x){SimulationScenario data=scenario(x);if(data!=null)return List.copyOf(data.timeline.get(Math.max(0,Math.min(data.timeline.size()-1,x.number))).participantModules);return participantModules(step(x));}
 public static SimulationScenario scenario(Record x){return x==null||x.f("scenarioJson").isBlank()?null:SimulationScenario.parse(x.f("scenarioJson"));}
 public static int stepCount(Record x){SimulationScenario data=scenario(x);return data==null?STEPS.size():data.timeline.size();}
 public static String stepTitle(Record x){SimulationScenario data=scenario(x);return data==null?step(x).title():data.timeline.get(Math.max(0,Math.min(data.timeline.size()-1,x.number))).title;}
 public static String instruction(Record x){SimulationScenario data=scenario(x);return data==null?step(x).instruction():data.timeline.get(Math.max(0,Math.min(data.timeline.size()-1,x.number))).instruction;}
 public static Set<String> requiredModules(Record x){SimulationScenario data=scenario(x);return data==null?Set.of():data.requiredModules();}
 public static Set<String> offlineModules(Record x){SimulationScenario data=scenario(x);return data==null?Set.of():Set.copyOf(data.timeline.get(Math.max(0,Math.min(data.timeline.size()-1,x.number))).simulatedOfflineModules);}
 public static boolean isRequiredModule(Record x,String module){String canonical=ModuleCatalog.canonicalCode(module);return canonical!=null&&requiredModules(x).contains(canonical);}
 public static String readyId(State s,Role r){return "READY-"+run(s)+"-"+r;}
 public static String readyIdForRun(String run,String module){return "READY-"+run+"-"+module;}
 public static String readyId(State s,String module){return readyIdForRun(run(s),module);}
 public static boolean moduleReady(State s,String module){
  if(s==null)return false;
  String canonical=ModuleCatalog.canonicalCode(module);
  if(canonical==null)return false;
  if(s.get(readyId(s,canonical))!=null)return true;
  Role legacy=ModuleCatalog.executionContext(canonical);
  return canonical.equals(ModuleCatalog.legacyModuleFor(legacy))&&s.get(readyId(s,legacy))!=null;
 }
 public static boolean custom(Record x){return scenario(x)!=null;}
 public static boolean confirmed(State s){Record x=current(s);return x!=null&&x.intField("serverStepNumber")==x.number&&x.f("serverStepDone").equals("Oui");}
 public static boolean done(State s){Record x=current(s);if(x==null)return false;SimulationScenario data=scenario(x);if(data!=null)return data.criterionMet(data.timeline.get(x.number).completion,s,run(s));Record e=s.get(FireDemo.EVENT);List<Record> ms=s.byKind("MISSION"),messages=s.byKind("MESSAGE");switch(x.number){
 case 0:return moduleReady(s,ModuleCatalog.PUBLIC_INFORMATION);
 case 1:return s.byKind("REPORT").size()>=3;
 case 2:return e!=null&&e.f("orsec").equals("Oui")&&Catalog.ids(e.f("reports")).size()>=3;
 case 3:return messages.stream().anyMatch(m->m.f("category").equals("Ordre")&&m.f("ackRequired").equals("Oui")&&Communications.recipients(m).containsAll(Set.of("PC02","PC03","PC05")));
 case 4:return messages.stream().anyMatch(m->m.f("category").equals("Ordre")&&m.f("ackRequired").equals("Oui")&&Communications.recipients(m).containsAll(Set.of("PC02","PC03","PC05"))&&Communications.acknowledged(s,m));
 case 5:return ms.stream().map(m->m.owner).toList().containsAll(List.of("PC02","PC03","PC05"));
 case 6:return List.of("PC02","PC03","PC05").stream().allMatch(pc->ms.stream().anyMatch(m->m.owner.equals(pc)&&m.status.equals("EN COURS")));
 case 7:return ms.stream().anyMatch(m->m.owner.equals("PC02")&&m.intField("reportVictims")>=2)&&s.byKind("PATIENT").size()>=2&&s.byKind("ROAD").stream().filter(r->!r.f("osmId").isBlank()&&!r.status.equals("OUVERTE")).count()>=2;
 case 8:return true;
 case 9:return s.byKind("PATIENT").size()>=6&&messages.stream().anyMatch(m->m.owner.equals("PC04"))&&messages.stream().anyMatch(m->m.owner.equals("PC06"))&&s.byKind("ROAD").stream().anyMatch(r->r.f("osmId").equals(FireDemo.road(1).id)&&r.status.equals("OUVERTE"))&&ms.stream().anyMatch(m->m.owner.equals("PC02")&&m.intField("reportVictims")>=6)&&ms.stream().anyMatch(m->m.owner.equals("PC05")&&m.intField("reportedRoadsOpen")>=1);
 case 10:return List.of("FACILITY","SHELTER").stream().allMatch(k->s.byKind("ADMISSION").stream().filter(a->a.f("destinationKind").equals(k)).mapToInt(a->a.number).sum()>=4);
 case 11:return e!=null&&!e.status.equals("CLOS")&&ms.stream().anyMatch(m->m.owner.equals("PC02")&&m.status.equals("TERMINÉE"))&&ms.stream().anyMatch(m->Set.of("PC04","PC06").contains(m.owner)&&!Catalog.closed(m));
 case 12:return ms.size()>=5&&ms.stream().allMatch(Catalog::closed)&&s.byKind("ROAD").stream().allMatch(r->r.status.equals("OUVERTE"))&&s.byKind("ALERT").stream().noneMatch(a->a.status.equals("ACTIVE"));
 case 13:return messages.stream().anyMatch(m->m.f("category").equals("Décision")&&m.f("ackRequired").equals("Oui")&&Communications.recipients(m).size()==6&&Communications.acknowledged(s,m));
 case 14:return e!=null&&e.status.equals("CLOS")&&e.f("orsecState").equals("LEVÉE");
 case 15:return true;default:return false;}}
 public static State seed(String scenario){State s=FireDemo.seed();if(scenario.equals("Inondation")){s.get("DEMO-RES-02-FPT").title="Pompe mobile d'épuisement · exercice";s.get("DEMO-RES-02-FPT").put("category","Pompe");s.get("DEMO-EQ-02-A").title="Secours nautiques Alpha";}if(scenario.equals("Séisme")){s.get("DEMO-EQ-02-A").title="Recherche et sauvetage Alpha";s.get("DEMO-RES-05-ENG").title="Engin de déblaiement · exercice";}return s;}
 public static State seed(SimulationScenario scenario){Objects.requireNonNull(scenario,"scenario").validate();return scenario.seed();}
 public static Record newSession(String scenario){if(!SCENARIOS.contains(scenario))throw new IllegalArgumentException("Scénario inconnu");return Record.of(ID,"EXERCISE",scenario+" · exercice partagé","PC07","ACTIVE","Données fictives","Béjaïa",0,STEPS.size()).put("scenario",scenario).put("run",UUID.randomUUID().toString().substring(0,12)).put("startedAt",java.time.Instant.now());}
 public static Record newSession(SimulationScenario scenario){Objects.requireNonNull(scenario,"scenario").validate();String json=scenario.toJson();return Record.of(ID,"EXERCISE",scenario.title+" · exercice partagé","PC01","ACTIVE","Données fictives · scénario importé et validé",scenario.area,0,scenario.timeline.size()).put("scenario",scenario.title).put("scenarioId",scenario.id).put("scenarioSource",scenario.source).put("scenarioJson",json).put("exerciseOnly","Oui").put("run",UUID.randomUUID().toString().substring(0,12)).put("startedAt",java.time.Instant.now());}
 public static Record adapt(Record r,State s){Record x=current(s);if(x==null||x.f("scenario").equals("Incendie"))return r;String scenario=x.f("scenario");r.title=r.title.replace("INCENDIE",scenario.toUpperCase()).replace("incendie",scenario.toLowerCase()).replace("Fumée dense près du dépôt",scenario.equals("Inondation")?"Montée des eaux dans le quartier":"Secousses et dégâts signalés").replace("Flammes et personnes bloquées","Personnes bloquées dans le secteur").replace("Débris sur la voie d’accès","Accès obstrué");if(r.kind.equals("REPORT")||r.kind.equals("EVENT")){r.put("type",scenario);r.detail=scenario.equals("Inondation")?"EXERCICE : crue et eaux dans les habitations à Ihaddaden. Six personnes à secourir, deux accès à sécuriser; soins et hébergement à organiser.":"EXERCICE : séisme, dégâts sur des habitations et débris à Ihaddaden. Six personnes à secourir, accès à sécuriser; soins et hébergement à organiser.";r.put("damage",scenario.equals("Inondation")?"Eaux, boue et accès coupés · fictif":"Débris et dégâts aux bâtiments · fictif");r.put("photo","").put("photoName","");}if(r.kind.equals("EVENT"))r.title=scenario.toUpperCase()+" · "+(scenario.equals("Inondation")?"Crue à Ihaddaden":"Dégâts à Ihaddaden");if(r.kind.equals("MISSION")&&r.owner.equals("PC02")){r.title=scenario.toUpperCase()+" · "+(scenario.equals("Inondation")?"Sauvetage et pompage":"Recherche et sauvetage");r.detail="EXERCICE : rechercher et secourir six personnes, enregistrer les fiches, transmettre les besoins santé et hébergement. "+(scenario.equals("Inondation")?"Zone inondée et accès boueux.":"Bâtiments endommagés et accès encombrés.");}r.detail=r.detail.replace("feu","sinistre").replace("incendie",scenario.toLowerCase());return r;}
}
