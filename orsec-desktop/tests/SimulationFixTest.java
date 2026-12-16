import dz.orsec.core.*;import dz.orsec.core.Domain.*;import dz.orsec.core.Domain.Record;import java.nio.file.*;import java.util.*;
public class SimulationFixTest{
 static int n;static void yes(boolean b,String m){if(!b)throw new AssertionError(m);System.out.println("CHECK "+(++n)+": "+m);}
 public static void main(String[] args)throws Exception{
 System.setProperty("orsec.demo","true");System.setProperty("user.home",Files.createTempDirectory("s4fix-").toString());
 ServerEngine engine=new ServerEngine(AppPaths.data().resolve("state.bin"));engine.exercise("start","Séisme","");String run=Exercise.run(engine.snapshot());
 yes(engine.exercise("jump","4",run).ok(),"PC7 jumps forward without clearing state");yes(Exercise.current(engine.snapshot()).number==3,"target step selected");
 Record m=Record.of("ORDER","MESSAGE","Ordre initial · PC01","PC01","ENVOYÉ","Test","Béjaïa",0,0).put("recipients","PC02,PC03,PC05").put("category","Ordre").put("priority","Urgente").put("ackRequired","Oui");
 yes(engine.apply(Operation.create(Role.PC01,m)).ok(),"initial order saved");
 State filtered=engine.snapshotFor(Role.PC07);yes(filtered.get("ORDER")==null,"private order remains private");yes(!Exercise.done(filtered),"old local check reproduces bug");yes(Exercise.confirmed(filtered),"server validation unblocks PC7 step4");yes(engine.exercise("next","",run).ok(),"server advances step4");yes(!Exercise.confirmed(engine.snapshotFor(Role.PC07)),"step5 still waits for acknowledgements");
 yes(engine.exercise("jump","10",run).ok(),"jump to10");yes(!Exercise.confirmed(engine.snapshotFor(Role.PC07)),"jump does not fabricate business conditions");yes(engine.exercise("jump","7",run).ok(),"jump backwards");yes(engine.snapshot().get("ORDER")!=null,"jump preserves saved records");yes(!engine.exercise("jump","17",run).ok(),"out of range jump rejected");yes(!engine.exercise("jump","4","stale").ok(),"stale session jump rejected");
 Record legacy=m.copy();legacy.put("recipients","PC01,PC02");yes(Communications.recipients(legacy).equals(Set.of("PC02")),"sender never owes itself an ack");yes(Communications.missing(engine.snapshot(),legacy).equals(Set.of("PC02")),"missing names identify recipients");
 Record e=FireDemo.base(FireDemo.EVENT,"EVENT","Event","PC01","ACTIF");State s=engine.snapshot();s.records.put(e.id,e);s.get("ORDER").put("eventId",e.id);
 yes(OrsecReview.blockers(s,e).stream().anyMatch(x->x.contains("PC02, PC03, PC05")),"review names exact missing recipients");
 Record correction=m.copy();correction.id="CORRECT";correction.put("correctionOf",m.id).put("eventId",e.id);s.records.put(correction.id,correction);
 yes(Communications.superseded(s,s.get("ORDER")),"full rectification supersedes ack duty of original");
 yes(OrsecReview.blockers(s,e).stream().filter(x->x.contains("Accusés manquants")).count()==1,"review does not double block corrected originals");
 yes(!BejaiaMap.inScope(s.get("DEMO-EQ-02-A"),s,true),"unassigned inventory hidden during simulation");
 yes(BejaiaMap.inScope(s.get("DEMO-HOP-PRINCIPAL"),s,true),"exercise centres stay visible");
 yes(BejaiaMap.inScope(s.get("DEMO-EQ-02-A"),s,false),"full map scope available");

 State ten=Exercise.seed("Séisme");Record ex=Exercise.newSession("Séisme");ex.number=9;ten.records.put(ex.id,ex);
 for(int i=1;i<=6;i++){Record v=FireDemo.base("V"+i,"PATIENT","Fictif","PC02","PRIS EN CHARGE");ten.records.put(v.id,v);}
 for(String pc:List.of("PC02","PC05")){Record mission=FireDemo.base("M"+pc,"MISSION","Mission",pc,"EN COURS").put("reportVictims",6).put("reportedRoadsOpen",1);ten.records.put(mission.id,mission);}
 Record road=FireDemo.base("ROAD","ROAD","Route","PC05","OUVERTE").put("osmId",FireDemo.road(1).id);ten.records.put(road.id,road);
 for(String pc:List.of("PC04","PC06")){Record msg=FireDemo.base("MSG"+pc,"MESSAGE","Disponibilités",pc,"ENVOYÉ").put("recipients","PC01");ten.records.put(msg.id,msg);}
 Path fixture=AppPaths.data().resolve("ten.bin");Files.write(fixture,Codec.state(ten));ServerEngine tenEngine=new ServerEngine(fixture);
 yes(Exercise.done(tenEngine.snapshot()),"step10 fixture satisfies full server checks");
 State privateTen=tenEngine.snapshotFor(Role.PC07);yes(privateTen.byKind("MESSAGE").isEmpty(),"PC7 cannot read health or shelter private messages");yes(Exercise.confirmed(privateTen),"step10 button uses server result despite filtered transmissions");
 yes(tenEngine.exercise("jump","8",Exercise.run(ten)).ok(),"jump persisted");ServerEngine restart=new ServerEngine(fixture);yes(Exercise.current(restart.snapshot()).number==7,"jump survives server restart");
 System.out.println("ALL "+n+" SIMULATION FIX CHECKS PASSED");
 }}
