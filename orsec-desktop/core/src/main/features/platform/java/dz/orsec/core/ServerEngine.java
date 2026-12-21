package dz.orsec.core;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
/** Authoritative state machine. Every operation and its derived reservations commit atomically. */
public final class ServerEngine {
 private State state; private final Path file; private final PostgresStore postgres;
 public ServerEngine(Path file){
  this.file=file;
  try{
   postgres=PostgresStore.configured();
   State initial=Files.exists(file)?Codec.state(Files.readAllBytes(file)):seed();
   state=postgres==null?initial:postgres.load(initial);
   if(!state.verifyJournal())throw new IllegalStateException("Journal invalide");
   if(!AppPaths.fire()&&(TrainingPlans.install(state)|TrainingPlans.upgradeDemo(state))){state.revision++;state.log("SYSTEM","MODÈLES PÉDAGOGIQUES","Trois plans d’exercice");persist();}
  }catch(Exception e){throw new IllegalStateException("Données serveur indisponibles : "+e.getMessage(),e);}
  if(!state.verifyJournal())throw new IllegalStateException("Journal invalide");
 }
 private ServerEngine(State state){this.state=state;this.file=null;this.postgres=null;}
 public String storage(){return postgres==null?"Fichier local · PostgreSQL non configuré":"PostgreSQL · dossiers et modèle relationnel";}
 /** Legacy validation adapter for local fixtures; authenticated UI uses the module-aware overload. */
 @Deprecated public static String validateDraft(State state,Role role,Record record,boolean create){
  try{if(!allowed(role,record.kind))return "Action non autorisée";new ServerEngine(state).validate(role,record,create?null:state.get(record.id),null);return "";}
  catch(Exception e){return e.getMessage();}
 }
 public static String validateDraft(State state,ClientService client,Record record,boolean create){
  if(client==null)return "Session de module requise";
  if(client.localOnly())return validateDraft(state,client.role(),record,create);
  try{
   if(state==null||record==null)return "Dossier requis";
   Record existing=state.get(record.id);
   if(!create&&(existing==null||existing.version!=record.version))return "Dossier modifié; rouvrez-le avant d’enregistrer.";
   Operation operation=create?client.createOperation(record):client.editOperation(record,existing.version);
   if(!PermissionPolicy.canWrite(client.session(),operation,state))return "Action non autorisée par le profil ou les modules affectés.";
   new ServerEngine(state).validate(client.role(),record,create?null:existing,client.session());
   return "";
  }catch(Exception e){return e.getMessage();}
 }
 public synchronized State snapshot(){return state.copy();}
 public synchronized State snapshotWithExerciseProgress(){State copy=state.copy();Record exercise=Exercise.current(copy);if(exercise!=null)exercise.put("serverStepDone",Exercise.done(state)?"Oui":"Non").put("serverStepNumber",exercise.number);return copy;}
 public synchronized State snapshotFor(Role role){State copy=state.copy();Record exercise=Exercise.current(copy);if(exercise!=null)exercise.put("serverStepDone",Exercise.done(state)?"Oui":"Non").put("serverStepNumber",exercise.number);if(role!=Role.PC02&&role!=Role.PC04){for(Record r:copy.byKind("PATIENT")){r.title="Prise en charge anonymisée";r.detail="";String event=r.f("eventId"),mission=r.f("missionId"),needs=r.f("needs"),destination=r.f("destinationId");r.fields.clear();r.put("eventId",event).put("missionId",mission).put("needs",needs).put("destinationId",destination).put("exerciseId",TichyPlan.scope(state.get(r.id)));}}if(role!=Role.PC01)for(Record m:copy.byKind(TichyPlan.MEASURE))m.fields.keySet().removeIf(k->k.startsWith("contact")||k.startsWith("lead")||k.startsWith("deputy"));
 copy.records.values().removeIf(r->r.kind.equals("MESSAGE")&&!Communications.addressed(r,role)
     ||TichyAlerts.tracked(r)&&role!=Role.PC01&&(r.status.equals(TichyAlerts.DRAFT)||!Communications.recipients(r).contains(role.name()))
     ||r.kind.equals(CaseAssignments.KIND)&&role!=Role.PC01&&!r.owner.equals(role.name())
     ||r.kind.equals(TichyAlerts.CONTACT)&&role!=Role.PC01&&!role.name().equals(r.f("recipient")));return copy;}
 public synchronized Result apply(Operation o){return applyInternal(o,null);}
 public synchronized Result applyAuthenticated(Operation o,AccountSession principal){return applyInternal(o,principal);}
 private Result applyInternal(Operation o,AccountSession principal){
  Role role;try{role=Role.valueOf(o.actor);}catch(Exception e){return fail("FORBIDDEN","Poste inconnu",0);}
  if(principal!=null&&o.record!=null&&o.mode.equals("EDIT")&&o.record.kind.equals("EVENT")&&!ModuleCatalog.hasModule(principal,ModuleCatalog.EXPERTISE)){
   Record existing=state.get(o.subject);if(existing!=null&&existing.kind.equals("EVENT")){
    o.record.number=existing.number;
    for(String key:List.of("severityReason","severityValidatedBy","severityValidatedAt","severityPrevious","severityCurrent")){
     if(existing.fields.containsKey(key))o.record.fields.put(key,existing.fields.get(key));else o.record.fields.remove(key);
    }
   }
  }
  if(principal!=null&&(!principal.activeModule().equals(ModuleCatalog.canonicalCode(o.module))
      ||principal.domainActor()!=role||!ModuleCatalog.canOpenModule(principal,o.module)
      ||!PermissionPolicy.canWrite(principal,o,state)))return fail("FORBIDDEN","Action non autorisée pour ce compte ou ce module",0);
  if(o.record==null||o.opId==null||o.opId.isBlank()||o.opId.length()>80||o.subject==null||!o.subject.equals(o.record.id)||!o.record.id.matches("[A-Za-z0-9_-]{1,80}")||o.record.title.isBlank()||o.record.title.length()>240)return fail("INVALID","Référence ou titre invalide",0);
  if(state.appliedOps.contains(o.opId))return new Result("DUPLICATE","Déjà reçu",state.revision,0);
  Record r=o.record.copy(),old=state.get(r.id);
  if(!Domain.KINDS.contains(r.kind)
      ||principal==null&&!allowed(role,r.kind)
      ||principal!=null&&!ModuleCatalog.writableModulesForRecord(r).contains(principal.activeModule()))
   return fail("FORBIDDEN","Action non autorisée pour ce module",0);
  boolean severityValidation=false;
  if(principal!=null&&r.kind.equals("EVENT")){
   for(String key:List.of("severityValidatedBy","severityValidatedAt","severityPrevious","severityCurrent")){
    if(old==null)r.fields.remove(key);
    else if(!old.f(key).equals(r.f(key)))return fail("FORBIDDEN","Les métadonnées de validation de gravité sont gérées par le module Expertise et bilan",old.version);
   }
   if(old!=null){boolean levelChanged=old.number!=r.number;boolean reasonChanged=!old.f("severityReason").equals(r.f("severityReason"));
    if(levelChanged||reasonChanged){if(!principal.activeModule().equals(ModuleCatalog.EXPERTISE)
        ||!Set.of(SecurityProfile.DIRECTEUR,SecurityProfile.RESPONSABLE_CRISE).contains(principal.profile())
        ||r.f("severityReason").isBlank()||levelChanged&&!reasonChanged)
       return fail("FORBIDDEN","Toute validation de gravité exige Expertise et bilan et une justification nouvelle",old.version);
     severityValidation=true;}
   }
  }
  if(o.mode.equals("CREATE")&&r.kind.equals("RECEIPT")&&old!=null&&old.kind.equals("RECEIPT")
      &&old.owner.equals(role.name())&&r.owner.equals(role.name())&&old.status.equals(r.status)
      &&old.f("messageId").equals(r.f("messageId"))&&r.id.equals(Communications.receiptId(r.f("messageId"),role,r.status)))
      return new Result("DUPLICATE","Accusé déjà enregistré",state.revision,old.version);
  if(o.mode.equals("CREATE")){if(old!=null)return fail("CONFLICT","Référence existante",old.version);if(o.baseVersion!=0)return fail("INVALID","Version de création invalide",0);
   if(r.kind.equals("MISSION")&&(principal==null?role!=Role.PC01:!principal.activeModule().equals(ModuleCatalog.GENERAL_SECRETARIAT)))
    return fail("FORBIDDEN","Création de mission réservée au module Secrétariat général",0);}
  else if(o.mode.equals("EDIT")){if(old==null)return fail("NOT_FOUND","Dossier absent",0);if(o.baseVersion!=old.version)return fail("CONFLICT","Version serveur "+old.version+"; consulter avant de réessayer",old.version);if(!old.kind.equals(r.kind))return fail("FORBIDDEN","Type immuable",old.version);}
  else return fail("INVALID","Opération inconnue",0);
  try{validate(role,r,old,principal);TichyPlan.validate(state,o,r,old);}catch(RuntimeException e){return fail("INVALID",e.getMessage(),old==null?0:old.version);}
  if(severityValidation){r.put("severityPrevious",old.number).put("severityCurrent",r.number)
      .put("severityValidatedBy",principal.username()).put("severityValidatedAt",java.time.Instant.now());}
  State before=state;State candidate=state.copy();state=candidate;
  try{
   if(r.kind.equals("MESSAGE")&&r.f("workType").equals(PlanWorkshop.MINUTES))for(String side:List.of("A","B")){
       Record road=state.get(r.f("route"+side));r.put("patch"+side,road==null?"":road.f("coords_tichy_routes"));}
   r.version=old==null?1:old.version+1;r.updated=System.currentTimeMillis();state.records.put(r.id,r);
   if(r.kind.equals("EVENT")){linkReports(r,old);if(r.f("orsecState").equals("LEVÉE")&&(old==null||!old.f("orsecState").equals("LEVÉE")))state.log(role.name(),"DÉCISION DE LEVÉE",r.id+" / autorité="+r.f("releaseAuthority")+" / référence="+r.f("releaseRef")+" / date="+r.f("releaseAt"));}
   if(r.kind.equals("MISSION")){reservations(r);if(!r.f("report").isBlank()&&(old==null||!r.f("report").equals(old.f("report"))||!r.f("result").equals(old.f("result")))){r.put("reportVictims",state.byKind("PATIENT").stream().filter(v->v.f("eventId").equals(r.f("eventId"))).count()).put("reportAt",java.time.Instant.now()).put("reportedRoadsOpen",state.byKind("ROAD").stream().filter(v->v.f("eventId").equals(r.f("eventId"))&&v.status.equals("OUVERTE")).count());}}
   if(r.kind.equals("EVACUATION"))shelterOccupancy(r,old);
   if(r.kind.equals(TichyPlan.DECISION))TichyPlan.applyDecision(state,r,r.updated);
   if(r.kind.equals(TichyExercise.RUN)&&old==null)TichyExercise.seed(state,r,r.updated);
   PlanWorkshop.compile(state,r,old,r.updated);
   TichyAlerts.apply(state,r,old,r.updated);
   if(r.kind.equals("ADMISSION"))admit(r,old);
   if(r.kind.equals("PATIENT")&&old==null&&!r.f("missionId").isBlank()){Record mission=state.get(r.f("missionId"));long n=state.byKind("PATIENT").stream().filter(v->v.f("missionId").equals(mission.id)).count();mission.number=(int)n;linkedUpdate(mission);state.log(role.name(),"VICTIME LIÉE",mission.id+" / "+r.id+" / "+r.f("eventId")+" / "+r.location+" / "+r.f("area"));}

   state.revision++;state.appliedOps.add(o.opId);
   String auditActor=principal==null?ModuleCatalog.label(ModuleCatalog.legacyModuleFor(role)):principal.username()+" ("+ModuleCatalog.label(principal.activeModule())+" / "+principal.profile().label()+")";
   state.log(auditActor,o.mode+" "+r.kind,r.id+" / "+r.title+" → "+r.status+" / événement="+r.f("eventId")+" / mission="+r.f("missionId")+" / zone="+r.location+" · "+r.f("area")+" / compte rendu="+(r.kind.equals("MISSION")?r.f("report"):"")+" · heure locale "+java.time.Instant.ofEpochMilli(o.time));
   persist();return new Result("OK","Enregistré · version "+r.version,state.revision,r.version);
  }catch(Exception ex){state=before;return fail("ERROR","Enregistrement annulé : "+ex.getMessage(),old==null?0:old.version);}
 }
 private void validate(Role role,Record r,Record old,AccountSession principal){
  if(r.kind.equals("REPORT")){r.fields.remove("photo");r.fields.remove("photoName");}
  if(r.kind.equals("MISSION"))for(String key:List.of("reportAt","reportVictims","reportedRoadsOpen"))r.put(key,old==null?"":old.f(key));
  if(old!=null&&!old.f("orsecState").isBlank()&&r.kind.equals("EVENT")&&old.f("orsecState").equals("LEVÉE")&&!r.f("orsecState").equals("LEVÉE"))throw new IllegalArgumentException("La décision de levée reste dans l’historique");
  CaseAssignments.validate(state,role,r,old);
  CaseAssignments.missionValidation(state,r);
  Communications.validate(state,role,r,old);
  PlanWorkshop.validate(state,role,r,principal==null?"":principal.activeModule());
  ServiceRegister.validate(r,role,old,principal==null?"":principal.activeModule());
  TerritoryData.validateCorrection(r,old);
  TichyInventory.validate(state,r,old);
  TichyAlerts.validate(state,r,old);
  TichyExercise.validate(state,r,old);
  TichyGeo.validate(state,r,old);
  HumanitarianModule.validate(state,role,r,old,principal);
  if(r.kind.equals("AUDIT_CORRECTION"))validateAuditCorrection(r,old);
  validateTichyScope(r,old);
  if(r.kind.equals("EXERCISE_ACK")){
   Record session=Exercise.current(state);String participant=ModuleCatalog.canonicalCode(r.f("module"));
   if(Exercise.custom(session)){
    require(old==null&&session.status.equals("ACTIVE")&&participant!=null
        &&Exercise.isRequiredModule(session,participant)
        &&role==ModuleCatalog.executionContext(participant)
        &&r.owner.equals(role.name())
        &&r.id.equals(Exercise.readyIdForRun(Exercise.run(state),participant)),
        "Présence de module invalide pour cette session d’exercice.");
   }else if(participant!=null&&r.id.equals(Exercise.readyIdForRun(Exercise.run(state),participant))){
    require(old==null&&session!=null&&session.status.equals("ACTIVE")
        &&Exercise.participantModules(session).contains(participant)
        &&role==ModuleCatalog.executionContext(participant)
        &&r.owner.equals(role.name()),
        "Présence de module invalide pour cette étape d’exercice.");
   }else{
    String legacyModule=ModuleCatalog.legacyModuleFor(role);
    require(old==null&&session!=null&&session.status.equals("ACTIVE")
        &&(participant==null||participant.equals(legacyModule))
        &&Exercise.participantModules(session).contains(legacyModule)
        &&r.owner.equals(role.name())&&r.id.equals(Exercise.readyId(state,role)),
        "Présence d’exercice invalide");
   }
  }

  require(r.number>=0&&r.capacity>=0,"Les nombres doivent être positifs");
  require(Catalog.states(r.kind).contains(r.status),"État inconnu pour ce dossier");
  require(r.fields.size()<=100&&r.detail.length()<=16000,"Dossier trop volumineux");
  for(var e:r.fields.entrySet())require(e.getKey().length()<=80&&e.getValue().length()<=(e.getKey().equals("photo")?60000:16000),"Champ trop long");
  try{Role.valueOf(r.owner);}catch(Exception e){throw new IllegalArgumentException("Organisme invalide");}
  if(r.kind.equals("MISSION")&&!r.f("module").isBlank()){
   String missionModule=ModuleCatalog.canonicalCode(r.f("module"));
   require(missionModule!=null&&ModuleCatalog.isMissionOwner(missionModule)
       &&ModuleCatalog.executionContext(missionModule).name().equals(r.owner),
       "Le module responsable de la mission doit être canonique et correspondre au contexte d'exécution.");
   if(old!=null){String previousModule=ModuleCatalog.canonicalCode(old.f("module"));if(previousModule!=null)require(previousModule.equals(missionModule),"Le module propriétaire d'une mission est immuable.");else require(ModuleCatalog.moduleOwner(old.owner).equals(missionModule),"Le module propriétaire historique d'une mission ne peut pas être modifié.");}
  }
  if(r.kind.equals("TEAM")||r.kind.equals("PERSON")||r.kind.equals("RESOURCE")||r.kind.equals("FACILITY")||r.kind.equals("SHELTER")){
   if(!r.f("module").isBlank()){
    String recordModule=ModuleCatalog.canonicalCode(r.f("module"));
    require(recordModule!=null&&ModuleCatalog.executionContext(recordModule).name().equals(r.owner),
        "Le module responsable du dossier doit être canonique et correspondre à son contexte d'exécution.");
    if(old!=null)require(old.f("module").equals(recordModule),"Le module propriétaire du dossier est immuable.");
   }
  }
  if(role!=Role.PC01){
   if(Set.of("RESOURCE","TEAM","PERSON","FACILITY","SHELTER","PATIENT","EVACUATION").contains(r.kind)&&!(r.kind.equals("PATIENT")&&role==Role.PC04&&old!=null)){
    require(r.owner.equals(role.name())&&(old==null||old.owner.equals(role.name())),"Le dossier appartient à un autre organisme");
   }
   if(r.kind.equals("ROAD")&&!r.f("teamId").isBlank()){Record team=ref(r.f("teamId"),"TEAM");require(team.owner.equals(role.name()),"Choisissez une unité de votre organisme");require(!team.status.equals("INDISPONIBLE"),"Unité indisponible");Record mission=ref(r.f("missionId"),"MISSION");require(mission.owner.equals(role.name())&&!Catalog.closed(mission),"Mission active de votre organisme requise");require(Catalog.ids(mission.f("teams")).contains(team.id),"Cette unité doit être affectée à la mission");require(state.byKind("ROAD").stream().noneMatch(x->!x.id.equals(r.id)&&x.f("teamId").equals(team.id)&&!x.status.equals("OUVERTE")),"Unité déjà affectée à un autre tronçon actif");}
  if(r.kind.equals("MISSION")){
    require(old!=null&&old.owner.equals(role.name()),"Mission affectée à un autre organisme");
    require(old.owner.equals(r.owner)&&old.title.equals(r.title)&&old.location.equals(r.location)&&old.detail.equals(r.detail),"L'objectif et l'organisme sont gérés par le commandement");
    for(String k:List.of("eventId","priority","responsible"))require(old.f(k).equals(r.f(k)),"Affectation gérée par le commandement");
   }
   if(r.kind.equals("REPORT")){
    require(r.owner.equals("PC07")&&(old==null||old.owner.equals("PC07")),"Origine du signalement invalide");
    require((old==null&&r.status.equals("NON_VÉRIFIÉ")&&r.f("eventId").isEmpty())||(old!=null&&old.status.equals(r.status)&&old.f("eventId").equals(r.f("eventId"))),"Vérification et liaison réservées au commandement");
   }
  }
  if(r.kind.equals("MESSAGE")||r.kind.equals("PIN"))require(r.owner.equals(role.name()),"Auteur de transmission invalide");
  if((r.kind.equals("MESSAGE")||r.kind.equals("PIN"))&&old!=null)require(old.owner.equals(role.name())&&r.owner.equals(old.owner),"Seul l'auteur peut modifier cette transmission ou ce repère");
  if(r.kind.equals("REPORT")&&r.status.equals("REJETÉ"))require(r.f("eventId").isBlank(),"Retirez le signalement du dossier événement avant de le rejeter");
  if(r.kind.equals("REPORT"))require((old==null&&r.f("eventId").isBlank())||(old!=null&&old.f("eventId").equals(r.f("eventId"))),"Gérez le rattachement depuis le dossier événement");
  if(r.kind.equals("REPORT")||r.kind.equals("EVENT")){
   require(Catalog.TYPES.contains(r.f("type")),"Sélectionnez un type de catastrophe");
   require(Catalog.COMMUNES.containsKey(r.location),"Sélectionnez une commune");
   if(r.kind.equals("REPORT")&&!r.f("eventId").isBlank())ref(r.f("eventId"),"EVENT");
  }
  if(r.kind.equals("EVENT")){
   if(old!=null&&old.f("orsec").equals("Oui"))require(r.f("orsec").equals("Oui"),"L’activation consignée ne peut pas être effacée; utilisez la levée ORSEC");
   if(r.f("orsec").equals("Oui")&&r.f("orsecState").isBlank())r.put("orsecState","ACTIVE");
   OrsecReview.validate(state,r,old);
   require(r.number>=0&&r.number<=5,"La gravité va de 0 à 5");
   for(String id:Catalog.ids(r.f("reports"))){Record report=ref(id,"REPORT");require(!report.status.equals("REJETÉ"),"Un signalement rejeté ne peut pas être rattaché");require(report.f("eventId").isBlank()||report.f("eventId").equals(r.id),"Signalement déjà lié à "+report.f("eventId"));}
   if(r.f("orsec").equals("Oui")){for(String k:List.of("authority","decisionRef","decisionAt"))require(!r.f(k).isBlank(),"Décision ORSEC : autorité, référence et date/heure obligatoires");}
   require(Catalog.PHASES.contains(r.f("phase")),"Phase de crise requise");
   if(r.status.equals("CLOS"))require(state.byKind("MISSION").stream().noneMatch(m->m.f("eventId").equals(r.id)&&!Catalog.closed(m)),"Terminez ou annulez les missions avant la clôture de l'événement");
  }
  if(r.kind.equals("MISSION")){
   if(old!=null&&role!=Role.valueOf(old.owner)){require(r.number==old.number,"Le bilan est réservé à l'organisme responsable");for(String k:List.of("departure","arrival","result","report","reason","progress"))require(r.f(k).equals(old.f(k)),"Suivi et compte rendu en lecture seule pour le commandement");require(r.status.equals(old.status)||(role==Role.PC01&&old.status.equals("À AFFECTER")&&r.status.equals("AFFECTÉE")),"Seul l’organisme responsable modifie le suivi");}
   if(old!=null&&state.byKind("PATIENT").stream().anyMatch(v->v.f("missionId").equals(r.id)))require(r.number==old.number,"Le bilan secourus est calculé depuis les fiches victimes liées");
   if(old!=null&&role!=Role.PC01){Set<String> editable=Set.of("teams","resources","departure","arrival","result","report","reason","mapX","mapY","latitude","longitude","progress");Set<String> keys=new HashSet<>(old.fields.keySet());keys.addAll(r.fields.keySet());for(String k:keys)if(!editable.contains(k))require(old.f(k).equals(r.f(k)),"Champ réservé au commandement : "+k);}
   Record event=ref(r.f("eventId"),"EVENT");require(!event.status.equals("CLOS"),"Événement clôturé");
   require(Set.of("PC02","PC03","PC04","PC05","PC06").contains(r.owner),"Sélectionnez un organisme d'intervention");
   require(Catalog.PRIORITIES.contains(r.f("priority")),"Priorité requise");
   if(old==null){require(r.number==0&&r.f("report").isBlank()&&r.f("result").isBlank()&&r.f("departure").isBlank()&&r.f("arrival").isBlank(),"Le suivi initial est renseigné par l’organisme responsable");}if(old==null)require(Set.of("À AFFECTER","AFFECTÉE").contains(r.status),"Une nouvelle mission commence à affecter ou affectée");
   else require(Catalog.transition(old.status,r.status),"Transition impossible : "+old.status+" → "+r.status);
   if(!Catalog.closed(r)){
    for(String id:Catalog.ids(r.f("teams"))){Record t=ref(id,"TEAM");require(t.owner.equals(r.owner),"Équipe d'un autre organisme");String teamModule=ModuleCatalog.canonicalCode(t.f("module"));if(teamModule==null)teamModule=ModuleCatalog.moduleOwner(t.owner);String ownerModule=ModuleCatalog.missionOwner(r);require(ownerModule!=null&&ownerModule.equals(teamModule),"Équipe rattachée à un autre module canonique");require(!t.status.equals("INDISPONIBLE")&&!TichyExercise.fails(state,t,"TP","Équipe sans réponse")&&!Catalog.teamBusy(state,id,r.id),"Équipe indisponible : "+t.title);}
    for(var a:Catalog.allocations(r).entrySet()){Record res=ref(a.getKey(),"RESOURCE");require(res.owner.equals(r.owner),"Ressource d'un autre organisme");String resourceModule=ModuleCatalog.canonicalCode(res.f("module"));if(resourceModule==null)resourceModule=ModuleCatalog.moduleOwner(res.owner);String ownerModule=ModuleCatalog.missionOwner(r);require(ownerModule!=null&&ownerModule.equals(resourceModule),"Ressource rattachée à un autre module canonique");require(!Set.of("EN MAINTENANCE","HORS SERVICE").contains(res.status),"Ressource indisponible : "+res.title);require(a.getValue()>0&&a.getValue()<=TichyInventory.free(state,res,r.id),"Stock insuffisant : "+res.title);}
   }
   if(!Set.of("À AFFECTER","ANNULÉE").contains(r.status))require(!r.f("teams").isBlank(),"Affectez au moins une équipe");
   if(r.status.equals("TERMINÉE"))require(!r.f("result").isBlank()&&!r.f("report").isBlank(),"Résultat et compte rendu obligatoires pour terminer");
  }
  if(r.kind.equals("RESOURCE")||r.kind.equals("TEAM")){
   int busy=r.kind.equals("RESOURCE")?Catalog.used(state,r.id,""):Catalog.teamBusy(state,r.id,"")?1:0;
   if(busy>0){require(old!=null&&r.owner.equals(old.owner)&&r.status.equals(old.status),"Moyen mobilisé : changer l'affectation depuis la mission");if(r.kind.equals("RESOURCE"))require(r.capacity>=busy,"Quantité inférieure aux réservations");}
   else require(!Set.of("RÉSERVÉ","EN MISSION").contains(r.status),"La mobilisation se fait depuis une mission");
   if(r.kind.equals("RESOURCE"))require(r.capacity>0,"Stock total supérieur à zéro requis");
   if(r.kind.equals("TEAM"))require(r.number>0,"Effectif supérieur à zéro requis");
  }
  if(r.kind.equals("TEAM")&&old!=null&&Catalog.teamBusy(state,r.id,""))require(r.number==old.number&&r.f("specialty").equals(old.f("specialty")),"Équipe mobilisée : effectif et spécialité verrouillés");
  if(r.kind.equals("PERSON")&&!r.f("teamId").isBlank()){Record t=ref(r.f("teamId"),"TEAM");require(t.owner.equals(r.owner),"Équipe d'un autre organisme");}
  if(Set.of("FACILITY","SHELTER").contains(r.kind))require(r.number<=r.capacity,"L'occupation dépasse la capacité");
  for(String key:List.of("atRisk","injured","age","beds")){if(!r.f(key).isBlank()){try{require(Integer.parseInt(r.f(key))>=0,"Nombre négatif : "+key);}catch(NumberFormatException e){throw new IllegalArgumentException("Nombre invalide : "+key);}}}
  if(!r.f("latitude").isBlank()||!r.f("longitude").isBlank()){try{double lat=Double.parseDouble(r.f("latitude")),lon=Double.parseDouble(r.f("longitude"));require(Double.isFinite(lat)&&Double.isFinite(lon)&&lat>=-90&&lat<=90&&lon>=-180&&lon<=180,"GPS invalide");}catch(NumberFormatException e){throw new IllegalArgumentException("GPS invalide");}}
  if(r.kind.equals("PATIENT")){if(old!=null){require(old.owner.equals(r.owner)&&old.f("eventId").equals(r.f("eventId")),"Origine de victime immuable");}if(!r.f("missionId").isBlank()){Record m=ref(r.f("missionId"),"MISSION");require(m.f("eventId").equals(r.f("eventId")),"Victime et mission doivent partager le même événement");if(old==null)require(m.owner.equals(role.name())&&!Catalog.closed(m),"Enregistrement depuis une mission active de votre organisme requis");if(old!=null)require(old.f("missionId").equals(r.f("missionId")),"Mission d'origine immuable");}ref(r.f("eventId"),"EVENT");if(!r.f("facilityId").isBlank())ref(r.f("facilityId"),"FACILITY");}
  if(r.kind.equals("ADMISSION")){
   if(!r.f("teamId").isBlank()){
    Record mission=ref(r.f("missionId"),"MISSION");
    require(Catalog.ids(mission.f("teams")).contains(r.f("teamId")),"Équipe non affectée à la mission");
    for(String id:Catalog.ids(r.f("patientIds"))){
     Record link=CaseAssignments.assignment(state,mission.id,id);
     require(link!=null&&link.status.equals("AFFECTÉ")&&link.f("teamId").equals(r.f("teamId")),"Affectez chaque victime à cette équipe avant de confirmer l’accueil.");
    }
   }
   require(old==null,"Une admission confirmée est append-only dans cette version");require(r.status.equals("CONFIRMÉE")&&r.number>0,"Effectif positif requis");Record m=ref(r.f("missionId"),"MISSION");require(m.owner.equals(role.name())&&!Catalog.closed(m),"Mission active de votre organisme requise");require(m.f("eventId").equals(r.f("eventId")),"Événement incohérent");Record target=ref(r.f("destinationId"),role==Role.PC04?"FACILITY":"SHELTER");require(TichyInventory.admissionPlaces(state,target)>=r.number,"Capacité disponible insuffisante");int already=state.byKind("ADMISSION").stream().filter(a->a.f("missionId").equals(m.id)&&a.status.equals("CONFIRMÉE")).mapToInt(a->a.number).sum();if(m.intField("peopleRequired")>0)require(already+r.number<=m.intField("peopleRequired"),"Le cumul admis dépasse l’effectif demandé dans cette mission");Set<String> victims=Catalog.ids(r.f("patientIds"));require(victims.isEmpty()||victims.size()==r.number,"Le nombre doit correspondre aux victimes sélectionnées");for(String id:victims){Record v=ref(id,"PATIENT");require(v.f("eventId").equals(r.f("eventId")),"Victime d'un autre événement");require(Catalog.inCircuit(v,target.kind),"Victime à orienter dans un autre circuit");require(state.byKind("ADMISSION").stream().noneMatch(x->Catalog.ids(x.f("patientIds")).contains(id)&&x.f("destinationKind").equals(target.kind)),"Victime déjà accueillie dans ce circuit");}r.put("destinationKind",target.kind);
  }
  if(r.kind.equals("EVACUATION")){
   ref(r.f("eventId"),"EVENT");Record centre=ref(r.f("shelterId"),"SHELTER");require(r.status.equals("ANNULÉE")||!centre.status.equals("FERMÉ"),"Centre fermé");
   require(r.number<=r.capacity,"Personnes évacuées supérieures à la population prévue");
   int oldCount=old!=null&&!old.status.equals("ANNULÉE")?old.number:0,newCount=r.status.equals("ANNULÉE")?0:r.number;
   if(old!=null&&!old.f("shelterId").equals(r.f("shelterId")))oldCount=0;
   require(newCount<=oldCount||newCount-oldCount<=TichyInventory.freePlaces(state,centre),"Capacité restante du centre insuffisante ou non vérifiée");
  }
 }
 private void validateAuditCorrection(Record r,Record old){
  require(old==null,"Une rectification d’audit est une nouvelle entrée immuable");
  Record original=state.get(r.f("originalId"));
  require(original!=null&&!Set.of("PATIENT","ADMISSION",CaseAssignments.KIND).contains(original.kind),"Objet à rectifier absent ou réservé");
  require(!r.f("correctionReason").isBlank()&&!r.f("correctionText").isBlank(),"Indiquez le motif et le texte de rectification");
  require(r.f("correctionText").length()<=4000,"Rectification trop longue");
 }
 private void validateTichyScope(Record r,Record old){
  if(old!=null&&Set.of("REPORT","EVENT","MISSION","PATIENT","EVACUATION","ROAD").contains(r.kind)){
   require(TichyPlan.sameScope(r,old)&&r.f("training").equals(old.f("training")),"Périmètre d’exercice immuable");
   if(r.kind.equals("EVENT"))for(String k:List.of("tichyDecision","tichyPhase","tichyState"))r.put(k,old.f(k));
  }
  if(r.kind.equals("EVENT")&&r.location.equals("Tichy")){
   require(!r.f("orsec").equals("Oui")||old!=null&&old.f("orsec").equals("Oui"),"Consignez la décision dans Plan d’urgence Tichy.");
   if(old==null)for(String k:List.of("tichyDecision","tichyPhase","tichyState"))r.put(k,"");
   if(r.status.equals("CLOS")&&old!=null)require(Set.of("",TichyPlan.LIFT).contains(old.f("tichyState")),"Consignez la levée du plan avant la clôture.");
  }
  if(r.kind.equals("EVENT"))for(String id:Catalog.ids(r.f("reports")))require(TichyPlan.sameScope(r,ref(id,"REPORT")),"Signalement d’un autre périmètre.");
  if(Set.of("MISSION","PATIENT","EVACUATION","ADMISSION","ROAD").contains(r.kind)&&!r.f("eventId").isBlank()){
   Record e=ref(r.f("eventId"),"EVENT");
   if(old==null)r.put("exerciseId",TichyPlan.scope(e)).put("training",e.f("training"));
   require(TichyPlan.sameScope(r,e),"Événement d’un autre périmètre.");
  }
  if(Set.of("EVENT","REPORT").contains(r.kind)&&!TichyPlan.scope(r).isBlank()){
   ref(TichyPlan.scope(r),TichyExercise.RUN);
   require(TichyPlan.exercise(r)&&r.location.equals("Tichy"),"Périmètre Tichy invalide.");
  }
  if(r.kind.equals("MISSION")&&!Catalog.closed(r)){
   for(String id:Catalog.ids(r.f("teams")))require(TichyPlan.sameScope(r,ref(id,"TEAM")),"Équipe d’un autre périmètre.");
   for(String id:Catalog.allocations(r).keySet())require(TichyPlan.sameScope(r,ref(id,"RESOURCE")),"Moyen d’un autre périmètre.");
  }
  if(!TichyPlan.scope(r).isBlank()||Set.of("ADMISSION","EVACUATION").contains(r.kind)){
   for(String[] link:List.of(new String[]{"destinationId",""},new String[]{"shelterId","SHELTER"},new String[]{"facilityId","FACILITY"})){
    if(!r.f(link[0]).isBlank()){
     Record target=state.get(r.f(link[0]));
     require(target!=null&&TichyPlan.sameScope(r,target),"Destination d’un autre périmètre.");
    }
   }
  }
 }
 private static void require(boolean b,String msg){if(!b)throw new IllegalArgumentException(msg);}
 private Record ref(String id,String kind){Record r=state.get(id);require(r!=null&&r.kind.equals(kind),"Lien "+Catalog.kindName(kind)+" requis ou introuvable : "+id);return r;}
 private void linkedUpdate(Record r){r.version++;r.updated=System.currentTimeMillis();}
 private void linkReports(Record e,Record old){
  Set<String> wanted=Catalog.ids(e.f("reports"));
  for(Record r:state.byKind("REPORT")){
   if(wanted.contains(r.id)){if(!r.f("eventId").equals(e.id)||!r.status.equals("CONFIRMÉ")){r.put("eventId",e.id);r.status="CONFIRMÉ";linkedUpdate(r);state.log("PC01","RATTACHEMENT",r.id+" → "+e.id);}}
   else if(r.f("eventId").equals(e.id)){r.put("eventId","");linkedUpdate(r);}
  }
 }
 private void reservations(Record m){
  if(Catalog.closed(m))for(Record road:state.byKind("ROAD"))if(road.f("missionId").equals(m.id)&&!road.f("teamId").isBlank()){road.put("teamId","");linkedUpdate(road);state.log("SYSTEM","UNITÉ LIBÉRÉE",road.id+" / "+m.id);}

  for(Record r:state.records.values())if(r.kind.equals("TEAM")||r.kind.equals("RESOURCE")){
   List<Record> missions=state.byKind("MISSION").stream().filter(x->!Catalog.closed(x)&&(r.kind.equals("TEAM")?Catalog.ids(x.f("teams")).contains(r.id):Catalog.allocations(x).containsKey(r.id))).toList();
   String target=missions.isEmpty()?(Set.of("RÉSERVÉ","EN MISSION").contains(r.status)?"DISPONIBLE":r.status):missions.stream().anyMatch(x->x.status.equals("EN COURS"))?"EN MISSION":"RÉSERVÉ";
   if(!r.status.equals(target)){r.status=target;linkedUpdate(r);state.log("SYSTEM","DISPONIBILITÉ",r.id+" → "+target);}
  }
 }
 private void shelterOccupancy(Record e,Record old){
  if(old!=null&&!old.status.equals("ANNULÉE")){Record s=state.get(old.f("shelterId"));s.number=Math.max(0,s.number-old.number);linkedUpdate(s);}
  if(!e.status.equals("ANNULÉE")){Record s=state.get(e.f("shelterId"));s.number+=e.number;linkedUpdate(s);}
 }
 private void admit(Record admission,Record old){Record target=state.get(admission.f("destinationId"));target.number+=admission.number;linkedUpdate(target);for(String id:Catalog.ids(admission.f("patientIds"))){Record v=state.get(id);v.put("destinationId",target.id);if(target.kind.equals("FACILITY")){v.put("facilityId",target.id);v.status="HOSPITALISÉ";}linkedUpdate(v);}state.log(admission.owner,"ACCUEIL CONFIRMÉ",admission.id+" / "+admission.f("missionId")+" / "+admission.f("eventId")+" / "+target.id+" / "+admission.number+" personnes");}
 private Result fail(String code,String text,int v){return new Result(code,text,state.revision,v);}
 /** Local-only compatibility gate for role-based fixtures; production writes use module permissions. */
 public static boolean allowedForLocalFixture(Role role,String kind){
  return allowed(role,kind);
 }
 /** Legacy fixture/domain adapter only; authenticated writes are gated by module policy. */
 @Deprecated public static boolean allowed(Role r,String kind){return switch(kind){
 case "REPORT"->r==Role.PC01||r==Role.PC07;
 case "EVENT","PLAN","ALERT",TichyPlan.PLAN,TichyPlan.MEASURE,TichyPlan.DECISION,TichyExercise.RUN,
      TichyExercise.REVIEW,TichyAlerts.CONTACT->r==Role.PC01;
 case ServiceRegister.KIND->r!=Role.PC07&&r!=Role.PC01;
 case TerritoryAtlas.NOTE->r==Role.PC01||r==Role.PC03||r==Role.PC05;
 case TichyGeo.FEATURE->r==Role.PC01||r==Role.PC02||r==Role.PC03||r==Role.PC05||r==Role.PC06;
 case TichyExercise.CHECK->r!=Role.PC07;
 case "MISSION"->r!=Role.PC07;
 case "TEAM","PERSON","RESOURCE"->r!=Role.PC07;
 case "ROAD"->r==Role.PC01||r==Role.PC03||r==Role.PC05;
 case "ADMISSION"->r==Role.PC04||r==Role.PC06;
 case "PATIENT"->r==Role.PC02||r==Role.PC04;
 case "FACILITY"->r==Role.PC01||r==Role.PC04;
 case "SHELTER","EVACUATION"->r==Role.PC01||r==Role.PC06;
 case CaseAssignments.KIND->r==Role.PC01||r==Role.PC02||r==Role.PC04||r==Role.PC06;
 case "MESSAGE","PIN","RECEIPT","EXERCISE_ACK","AUDIT_CORRECTION"->true;
 case HumanitarianModule.TASK_KIND,HumanitarianModule.UPDATE_KIND->r==Role.PC01||r==Role.PC06;
 default->false;};}
 private void persist()throws IOException{if(postgres!=null){postgres.save(state);return;}Files.createDirectories(file.toAbsolutePath().getParent());Path tmp=file.resolveSibling(file.getFileName()+".tmp");Files.write(tmp,Codec.state(state));restrictPrivateFile(tmp);try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}restrictPrivateFile(file);}
 public synchronized Result exercise(String action,String scenario,String expectedRun){
  State before=state;
  try{
   Record x=Exercise.current(state);
   require(expectedRun.equals(Exercise.run(state)),"Exercice modifié : synchronisez");
   state=state.copy();
   x=Exercise.current(state);
   switch(action){
    case "start","start-json"->{
     require(AppPaths.fire(),"Démarrez le service dans un contexte DEMO isolé avant un exercice");
     if(x!=null&&file!=null){
      Path history=file.toAbsolutePath().getParent().resolve("exercise-history");
      Files.createDirectories(history);restrictPrivateDirectory(history);
      Path archived=history.resolve(x.f("run")+".bin");
      Files.write(archived,Codec.state(state));restrictPrivateFile(archived);
     }
     if(action.equals("start-json")){
      SimulationScenario imported=SimulationScenario.parse(scenario);
      state=Exercise.seed(imported);x=Exercise.newSession(imported);
     }else{
      state=Exercise.seed(scenario);x=Exercise.newSession(scenario);
     }
     state.records.put(x.id,x);
    }
    case "pause"->{require(x!=null&&x.status.equals("ACTIVE"),"Exercice non actif");x.status="PAUSE";}
    case "resume"->{require(x!=null&&x.status.equals("PAUSE"),"Exercice non suspendu");x.status="ACTIVE";}
    case "stop"->{require(x!=null,"Aucun exercice");x.status="ARRÊTÉ";}
    case "next"->{
     require(x!=null&&x.status.equals("ACTIVE"),"Exercice non actif");
     require(Exercise.done(state),"Actions attendues non confirmées par le serveur");
     if(x.number==Exercise.stepCount(x)-1)x.status="TERMINÉ";else x.number++;
    }
    case "jump"->{
     require(AppPaths.fire()&&x!=null,"Session DEMO requise");
     require(Set.of("ACTIVE","PAUSE","TERMINÉ").contains(x.status),"Exercice arrêté");
     int target=Integer.parseInt(scenario);int count=Exercise.stepCount(x);
     require(target>=1&&target<=count,"Étape inconnue");
     x.put("jumpFrom",x.number+1).put("jumpAt",java.time.Instant.now()).put("validatedBefore",target-1);
     x.number=target-1;x.status="ACTIVE";
    }
    default->throw new IllegalArgumentException("Commande inconnue");
   }
   x.version++;x.updated=System.currentTimeMillis();state.revision++;
   state.log("EXPERTISE","EXERCICE "+action,x.f("run")+" / "+x.title+" / étape "+(x.number+1));
   persist();return new Result("OK","Exercice partagé mis à jour",state.revision,x.version);
  }catch(Exception e){state=before;return new Result("INVALID",e.getMessage(),state.revision,0);}
 }
 public synchronized void reset(){State before=state;state=seed();try{if(!AppPaths.fire())TrainingPlans.install(state);persist();}catch(Exception e){state=before;throw new IllegalStateException(e);}}
 private static void add(State s,Record r){s.records.put(r.id,r);}
 private static State seed(){
  if(AppPaths.fire())return FireDemo.seed();
  if(Boolean.getBoolean("orsec.dataset"))return DemoDataset.create();
  State s=new State();
  add(s,Record.of("SIG-001","REPORT","Eau dans les habitations — Ihaddaden","PC07","NON_VÉRIFIÉ","Appel de démonstration : plusieurs familles demandent une reconnaissance.","Béjaïa",0,0).put("type","Inondation").put("area","Ihaddaden").put("source","Téléphone").put("observedAt","2026-10-26 08:12").put("atRisk",18));
  add(s,Record.of("PLAN-INO-01","PLAN","Plan inondation — exercice Béjaïa","PC01","APPROUVÉ","1. Vérifier les signalements. 2. Évaluer la gravité. 3. Consigner la décision de l'autorité. 4. Coordonner secours, sécurisation, soins et accueil. 5. Établir le bilan et le REX.","Béjaïa",0,0).put("type","Inondation").put("checklist","Reconnaissance; zone de sécurité; triage; accueil; compte rendu").put("contacts","Postes PC02 à PC06"));
  String[][] teams={{"PC02","Secours nautique","Sauvetage"},{"PC03","Sécurisation des axes","Sécurité"},{"PC04","Équipe médicale mobile","Médical"},{"PC05","Dégagement routier","Travaux"},{"PC06","Accueil et évacuation","Logistique"}};
  for(String[] t:teams){String n=t[0].substring(3);add(s,Record.of("EQ-0"+n,"TEAM",t[1],t[0],"DISPONIBLE","Équipe fictive pour l'exercice.","Béjaïa",6,0).put("specialty",t[2]).put("responsible","Responsable "+t[0]).put("contact","Radio "+t[0]));
   add(s,Record.of("AG-0"+n,"PERSON","Intervenant démo "+n,t[0],"DISPONIBLE","Fiche fictive.","Béjaïa",0,0).put("teamId","EQ-0"+n).put("function","Chef d'équipe").put("qualification",t[2]));}
  String[][] rs={{"RES-AMB-01","Ambulance 01","PC02","Ambulance"},{"RES-BAT-01","Bateau de sauvetage","PC02","Bateau"},{"RES-POL-01","Véhicules de patrouille","PC03","Véhicule"},{"RES-MED-01","Kits de triage","PC04","Matériel médical"},{"RES-ENG-01","Engin de dégagement","PC05","Engin"},{"RES-BUS-01","Bus d'évacuation","PC06","Bus"}};
  for(String[] r:rs)add(s,Record.of(r[0],"RESOURCE",r[1],r[2],"DISPONIBLE","Stock fictif de préparation.","Béjaïa",0,r[0].contains("MED")?20:2).put("category",r[3]).put("unit","unité"));
  add(s,Record.of("HOP-001","FACILITY","Structure sanitaire de démonstration","PC04","OUVERT","Capacités fictives, aucune donnée patient réelle.","Béjaïa",12,45).put("specialty","Urgences").put("area","Centre"));
  add(s,Record.of("CTR-001","SHELTER","Salle communale — exercice","PC06","PRÊT","Centre fictif : vérifier l'état avant l'accueil.","Oued Ghir",0,200).put("water","Oui").put("food","Oui").put("beds",160));
  String[][] roads={{"R01","N1/N2"},{"R02","N2/N3"},{"R03","N3/N4"},{"R04","N4/N5"},{"R05","N1/N6"},{"R06","N6/N7"},{"R07","N7/N8"},{"R08","N8/N5"},{"R09","N2/N7"},{"R10","N3/N8"},{"R11","N6/N9"},{"R12","N9/N10"},{"R13","N10/N8"},{"R14","N7/N10"},{"R15","N4/N8"}};
  for(String[] r:roads)add(s,Record.of(r[0],"ROAD","Axe d'exercice "+r[0],"PC03","OUVERTE","Graphe de simulation séparé de la carte communale.",r[1],0,0));
  add(s,Record.of("MSG-001","MESSAGE","Préparation de l'exercice","PC01","ENVOYÉ","Tous postes : enregistrer les signalements puis créer un dossier événement unique.","Béjaïa",0,0).put("recipient","Tous les postes").put("category","Consigne"));
  s.log("SYSTEM","INITIALISATION","Préparation : équipes et stocks disponibles; aucun événement ni ORSEC activé.");return s;
 }
 private static void restrictPrivateDirectory(Path directory){try{Files.setPosixFilePermissions(directory,EnumSet.of(PosixFilePermission.OWNER_READ,PosixFilePermission.OWNER_WRITE,PosixFilePermission.OWNER_EXECUTE));}catch(UnsupportedOperationException|IOException ignored){}}
 private static void restrictPrivateFile(Path file){try{Files.setPosixFilePermissions(file,EnumSet.of(PosixFilePermission.OWNER_READ,PosixFilePermission.OWNER_WRITE));}catch(UnsupportedOperationException|IOException ignored){}}
}
