package dz.orsec.core;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.io.*;import java.net.*;import java.net.http.*;import java.nio.file.*;import java.time.Duration;import java.util.*;
/** Durable offline queue. Network work never holds the UI state monitor. */
public final class ClientService {
 private final Role role;private Path dbFile;private String cutApplied="";
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
 private final Object syncLock=new Object();
 private State remote=new State(),local=new State();
 private final List<Operation> pending=new ArrayList<>();private final Set<String> inFlight=new HashSet<>();
 private final List<String> conflicts=new ArrayList<>();
 private String host="127.0.0.1",key="orsec-training-2026",last="Non synchronisé";
 private volatile boolean forcedOffline=false,connected=false;
 public ClientService(Role role){this.role=role;dbFile=AppPaths.data().resolve(role.name().toLowerCase()+".sqlite");try{String run=Files.readString(pointer()).trim();if(run.matches("[a-f0-9-]{12}")){Path saved=Path.of(System.getProperty("user.home"),".orsec-sprint4-exercises",run,role.name().toLowerCase()+".sqlite");if(Files.exists(saved))dbFile=saved;}}catch(Exception ignored){}load();forcedOffline=Files.exists(offlineFile());if(forcedOffline)last="Hors ligne · cache de la dernière session conservé";}
 private Path pointer(){return AppPaths.data().resolve(role+"-last-exercise");}private Path offlineFile(){return dbFile.resolveSibling(role+"-offline");}
 public synchronized void configure(String h,String k){host=h.isBlank()?"127.0.0.1":h.trim();key=k.isBlank()?"orsec-training-2026":k.trim();}
 public synchronized void forceOffline(boolean b){try{if(b){Files.createDirectories(dbFile.getParent());Files.writeString(offlineFile(),"offline");}else Files.deleteIfExists(offlineFile());}catch(IOException e){throw new IllegalStateException("Impossible de conserver l’état réseau local",e);}forcedOffline=b;if(b){connected=false;last="Hors ligne simulé";}}
 public boolean forcedOffline(){return forcedOffline;}public boolean connected(){return connected;}
 public synchronized String status(){return last;}public synchronized int queued(){return pending.size();}
 public synchronized List<String> conflicts(){return List.copyOf(conflicts);}
 public synchronized List<Operation> queue(){return pending.stream().map(x->{try{return Codec.operation(Codec.operation(x));}catch(IOException e){throw new IllegalStateException(e);}}).toList();}
 public synchronized State getState(){return local.copy();}
 public synchronized Record serverRecord(String id){Record r=remote.get(id);return r==null?null:r.copy();}
 public synchronized void perform(Operation op){
  if(!ServerEngine.allowed(role,op.record.kind)||!op.actor.equals(role.name()))throw new IllegalArgumentException("Action non autorisée");
  Record shown=local.get(op.subject);if(op.mode.equals("EDIT")&&(shown==null||shown.version!=op.baseVersion))throw new IllegalArgumentException("Dossier modifié; rouvrez-le avant d'enregistrer");
  // Successive edits made offline to one record remain a single intentional update.
  Operation existing=null;for(Operation p:pending)if(p.subject.equals(op.subject)&&!inFlight.contains(p.opId)&&!Set.of("MISSION","ALERT",TichyPlan.PLAN,TichyPlan.MEASURE,TichyPlan.DECISION,TichyExercise.RUN).contains(op.record.kind))existing=p;
  List<Operation> backup=new ArrayList<>(pending);
  if(existing!=null){op.mode=existing.mode;op.baseVersion=existing.baseVersion;int index=pending.indexOf(existing);pending.set(index,op);}
  else pending.add(op);
  rebuild();try{persist();}catch(RuntimeException e){pending.clear();pending.addAll(backup);rebuild();throw e;}
  last="Enregistré localement · "+pending.size()+" en attente";
 }
 private void rebuild(){local=remote.copy();for(Operation op:pending){if(remote.appliedOps.contains(op.opId))continue;Record r=op.record.copy();r.version=op.mode.equals("CREATE")?1:op.baseVersion+1;Record old=local.get(r.id);
 if(op.mode.equals("CREATE")&&Set.of("MISSION","PATIENT","EVACUATION","ADMISSION","ROAD").contains(r.kind)){
  Record event=local.get(r.f("eventId"));
  if(event!=null)r.put("exerciseId",TichyPlan.scope(event)).put("training",event.f("training"));
 }
 r.updated=op.time;local.records.put(r.id,r);
 if(r.kind.equals(TichyExercise.RUN)&&op.mode.equals("CREATE"))TichyExercise.seed(local,r,op.time);
 if(r.kind.equals(TichyPlan.DECISION)){r.put("decidedAt",java.time.Instant.ofEpochMilli(op.time));TichyPlan.applyDecision(local,r,op.time);}
 PlanWorkshop.compile(local,r,old,op.time);
 TichyAlerts.apply(local,r,old,op.time);
 if(r.kind.equals("EVACUATION")){
  if(old!=null&&!old.status.equals("ANNULÉE")){Record prev=local.get(old.f("shelterId"));if(prev!=null){prev.number=Math.max(0,prev.number-old.number);prev.version++;}}
  if(!r.status.equals("ANNULÉE")){Record centre=local.get(r.f("shelterId"));if(centre!=null){centre.number+=r.number;centre.version++;}}
 }
 if(r.kind.equals("ADMISSION")&&op.mode.equals("CREATE")){Record target=local.get(r.f("destinationId"));if(target!=null){target.number+=r.number;target.version++;}for(String id:Catalog.ids(r.f("patientIds"))){Record victim=local.get(id);if(victim!=null){victim.put("destinationId",r.f("destinationId"));if(target!=null&&target.kind.equals("FACILITY")){victim.put("facilityId",target.id);victim.status="HOSPITALISÉ";}victim.version++;}}}}Set<String> origins=new HashSet<>();for(Record v:local.byKind("PATIENT"))if(!v.f("missionId").isBlank())origins.add(v.f("missionId"));for(String id:origins){Record m=local.get(id);if(m==null)continue;m.number=(int)local.byKind("PATIENT").stream().filter(v->v.f("missionId").equals(id)).count();Record known=remote.get(id);int parent=known==null?0:known.version;long children=pending.stream().filter(o->o.mode.equals("CREATE")&&o.record.kind.equals("PATIENT")&&o.record.f("missionId").equals(id)).count();long ownEdits=pending.stream().filter(o->o.record.id.equals(id)).count();m.version=Math.max(m.version,parent+(int)children+(int)ownEdits);}}

 public synchronized void discardFirstConflict(){if(pending.isEmpty())return;Operation first=pending.remove(0);pending.removeIf(o->o.subject.equals(first.subject));conflicts.clear();rebuild();persist();}
 public synchronized void retryFirstWithServerVersion(){if(pending.isEmpty())return;Operation o=pending.get(0);Record r=remote.get(o.subject);if(r==null||!o.mode.equals("EDIT"))throw new IllegalArgumentException("Ce rejet ne peut pas être rebasé; corrigez ou abandonnez l'opération");if(o.record.kind.equals("MISSION")&&role!=Role.PC01){Record merged=r.copy();merged.status=o.record.status;merged.number=o.record.number;for(String k:List.of("teams","resources","departure","arrival","result","report","reason","mapX","mapY","latitude","longitude","progress"))merged.put(k,o.record.f(k));o.record=merged;}int next=r.version;for(Operation p:pending)if(p.subject.equals(o.subject)){p.baseVersion=next++;p.opId=UUID.randomUUID().toString();}conflicts.clear();rebuild();persist();}
 public String sync(){synchronized(syncLock){
  if(forcedOffline){synchronized(this){return last="Hors ligne simulé · "+pending.size()+" en attente";}}
  List<Operation> batch;
  synchronized(this){batch=new ArrayList<>(pending);batch.forEach(o->inFlight.add(o.opId));conflicts.clear();}
  try{
   var initial=http.send(builder("/api/snapshot").GET().build(),HttpResponse.BodyHandlers.ofByteArray());if(initial.statusCode()!=200)throw new IOException("HTTP "+initial.statusCode());State first=Codec.state(initial.body());if(!first.verifyJournal())throw new IOException("Journal invalide");
   synchronized(this){String run=Exercise.run(first);if(!run.isBlank()&&!run.equals(Exercise.run(remote))){persist();dbFile=Path.of(System.getProperty("user.home"),".orsec-sprint4-exercises",run,role.name().toLowerCase()+".sqlite");pending.clear();remote=new State();local=new State();load();Files.createDirectories(pointer().getParent());Files.writeString(pointer(),run);}else if(run.isBlank()&&!Exercise.run(remote).isBlank()){persist();dbFile=AppPaths.data().resolve(role.name().toLowerCase()+".sqlite");pending.clear();remote=new State();local=new State();load();Files.deleteIfExists(pointer());}remote=first;rebuild();persist();batch=new ArrayList<>(pending);inFlight.clear();batch.forEach(o->inFlight.add(o.opId));Record ex=Exercise.current(remote);if(ex!=null&&ex.status.equals("ACTIVE")&&ex.number==9&&Set.of(Role.PC02,Role.PC05).contains(role)&&!cutApplied.equals(run)&&!Files.exists(dbFile.resolveSibling(role+"-cut-applied"))){Files.writeString(dbFile.resolveSibling(role+"-cut-applied"),run);cutApplied=run;forceOffline(true);connected=false;return last="Coupure d’exercice · travail local · reconnecter après le bilan";}}
   for(Operation o:batch){if(forcedOffline)break;var response=http.send(builder("/api/apply").POST(HttpRequest.BodyPublishers.ofByteArray(Codec.operation(o))).build(),HttpResponse.BodyHandlers.ofByteArray());if(response.statusCode()!=200)throw new IOException("HTTP "+response.statusCode());Result res=Codec.result(response.body());
    synchronized(this){if(res.ok()){pending.removeIf(p->p.opId.equals(o.opId));persist();}else{conflicts.add(o.subject+" · "+res.code+" · "+res.detail);break;}}
   }
   if(forcedOffline){synchronized(this){return last="Hors ligne simulé · "+pending.size()+" en attente";}}
   var response=http.send(builder("/api/snapshot").GET().build(),HttpResponse.BodyHandlers.ofByteArray());if(response.statusCode()!=200)throw new IOException("HTTP "+response.statusCode());State received=Codec.state(response.body());if(!received.verifyJournal())throw new IOException("Journal invalide");
   synchronized(this){remote=received;rebuild();for(Record m:local.byKind("MESSAGE"))if(!m.id.startsWith("MODELE-")&&Communications.recipients(m).contains(role.name())&&!Communications.has(local,m,role,"REÇU"))perform(Operation.create(role,Communications.receipt(m,role,"REÇU")));connected=true;last="En ligne · révision "+remote.revision+" · "+pending.size()+" en attente";persist();return last;}
  }catch(Exception e){synchronized(this){connected=false;return last="Hors ligne · "+pending.size()+" en attente · "+e.getClass().getSimpleName();}}
  finally{synchronized(this){inFlight.clear();}}
 }}
 public String exercise(String action,String scenario){synchronized(syncLock){try{String path="/api/exercise?action="+java.net.URLEncoder.encode(action,java.nio.charset.StandardCharsets.UTF_8)+"&scenario="+java.net.URLEncoder.encode(scenario,java.nio.charset.StandardCharsets.UTF_8);var response=http.send(builder(path).POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofByteArray());if(response.statusCode()!=200)return "Commande refusée : HTTP "+response.statusCode();return Codec.result(response.body()).detail;}catch(Exception e){return "Serveur indisponible : "+e.getMessage();}}}
 public synchronized void receipt(Record m,String stage){if(!Communications.has(local,m,role,stage))perform(Operation.create(role,Communications.receipt(m,role,stage)));}
 public String resetServer(){synchronized(syncLock){synchronized(this){if(!pending.isEmpty())return "Synchronisez ou abandonnez les opérations locales avant de réinitialiser";}try{var res=http.send(builder("/api/reset").POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofByteArray());return res.statusCode()==200?"Exercice réinitialisé. Les autres postes doivent synchroniser.":res.statusCode()==409?"Utilisez Simulation : démarrer / recommencer un scénario partagé.":"Échec HTTP "+res.statusCode();}catch(Exception e){return "Serveur indisponible";}}}
 private synchronized HttpRequest.Builder builder(String path){return HttpRequest.newBuilder(URI.create("http://"+host+":4178"+path)).timeout(Duration.ofSeconds(4)).header("X-ORSEC-DEMO-KEY",key).header("X-ORSEC-ROLE",role.name()).header("X-ORSEC-RUN",Exercise.run(remote));}
 private synchronized void load(){try{remote=dz.orsec.platform.cache.SqliteCache.load(dbFile,remote,pending);rebuild();}catch(Exception e){throw new IllegalStateException("Cache SQLite indisponible : "+e.getMessage(),e);}}
 private synchronized void persist(){try{dz.orsec.platform.cache.SqliteCache.save(dbFile,remote,pending);}catch(Exception e){throw new IllegalStateException("Échec d'écriture SQLite; opération non garantie : "+e.getMessage(),e);}}
}
