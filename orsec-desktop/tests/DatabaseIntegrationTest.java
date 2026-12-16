package dz.orsec.core;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.sql.*;
import java.nio.file.*;

public final class DatabaseIntegrationTest{
 static int count;
 static void yes(boolean ok,String message){if(!ok)throw new AssertionError(message);System.out.println("PASS "+(++count)+" "+message);}
 public static void main(String[] args)throws Exception{
  String url=System.getProperty("orsec.db.url");
  try(Connection c=DriverManager.getConnection(url,"postgres","");Statement q=c.createStatement()){
   if(args.length>0&&args[0].equals("smoke")){
    q.execute(Files.readString(Path.of("database/compatibility.sql")));
    q.execute(Files.readString(Path.of("database/ORSEC_Tichy_Sprint6_Smoke_Tests.sql")));
    System.out.println("SQL SMOKE TESTS PASSED");return;
   }
  }
  System.setProperty("user.home",Files.createTempDirectory("orsec-pg-test").toString());
  System.setProperty("orsec.dataset","true");
  ServerEngine engine=new ServerEngine(AppPaths.data().resolve("server/state.bin"));
  State state=engine.snapshot();
  yes(state.records.size()>500,"rich data loaded");
  yes(state.byKind("TEAM").size()>=45,"multiple teams per service");
  yes(state.byKind("PATIENT").size()==120,"120 anonymous cases");
  yes(state.verifyJournal(),"journal valid");
  String planId="DEMO-PLAN-TICHY";
  Record plan=state.get(planId);
  yes(TichyPlanReview.inspect(state,plan).missing().isEmpty(),"demo plan has complete phase assignments");
  Record patient=state.byKind("PATIENT").get(0);
  Record assignment=state.byKind(CaseAssignments.KIND).get(0);
  Record invalid=assignment.copy();invalid.put("teamId","DEMO-EQ-5-1");
  Result rejected=engine.apply(Operation.edit(Role.PC01,invalid,assignment.version));
  yes(!rejected.ok(),"cannot assign another service's team");
  String answer=TichyAnswers.ask(state,Role.PC01,plan,TichyPlan.PHASES.get(0),state.get("DEMO-TICHY-2026"),"Pourquoi manque-t-il des places ?");
  yes(answer.contains("40 places"),"assistant calculates the live shortage");
  yes(TichyAnswers.ask(state,Role.PC01,plan,TichyPlan.PHASES.get(0),null,"Bonjour").startsWith("Bonjour"),"assistant greets naturally");
  Record team=state.get("DEMO-EQ-5-8");Record edit=team.copy();edit.put("contact","RADIO-TEST-PERSIST");
  yes(engine.apply(Operation.edit(Role.PC05,edit,team.version)).ok(),"normal API persists to PostgreSQL");
  Record logistics=engine.snapshot().get("DEMO-MIS-5-1");
  Record allocate=logistics.copy().put("resources","DEMO-RES-5-5:2");
  yes(engine.apply(Operation.edit(Role.PC05,allocate,logistics.version)).ok(),"mission reserves two pump units through the normal API");
  Record careMission=engine.snapshot().get("DEMO-MIS-4-1");
  String caseId=Catalog.ids(careMission.f("patientIds")).iterator().next();
  Record caseLink=CaseAssignments.assignment(engine.snapshot(),careMission.id,caseId);
  Record admission=Record.of("TEST-ADMISSION","ADMISSION","Admission de vérification","PC04","CONFIRMÉE","","Tichy",1,0)
   .put("missionId",careMission.id).put("eventId",careMission.f("eventId"))
   .put("destinationId","DEMO-TICHY-2026-FS").put("patientIds",caseId).put("teamId",caseLink.f("teamId"));
  yes(engine.apply(Operation.create(Role.PC04,admission)).ok(),"medical team admits its assigned victim");
  try(Connection c=DriverManager.getConnection(url,"postgres","");Statement q=c.createStatement()){
   try(ResultSet r=q.executeQuery("SELECT sum(committed_quantity) FROM orsec.resources")){r.next();yes(r.getInt(1)==2,"relational reservations match the application");}
   try(ResultSet r=q.executeQuery("SELECT count(*) FROM orsec.admissions WHERE status='admitted'")){r.next();yes(r.getInt(1)==1,"relational admission recorded");}
   try(ResultSet r=q.executeQuery("SELECT occupied FROM orsec.health_facilities WHERE facility_id='"+PostgresStore.id("presentation|DEMO-TICHY-2026-FS")+"'")){
    r.next();yes(r.getInt(1)==5,"medical occupancy counted once in PostgreSQL");
   }
  }
  ServerEngine restarted=new ServerEngine(AppPaths.data().resolve("server/state.bin"));
  yes(restarted.snapshot().get(team.id).f("contact").equals("RADIO-TEST-PERSIST"),"reload from PostgreSQL after restart");
  Record resource=state.get("DEMO-RES-5-5");
  Record bad=resource.copy();bad.capacity=0;
  yes(!engine.apply(Operation.edit(Role.PC05,bad,resource.version)).ok(),"invalid stock change rejected");
  try(Connection c=DriverManager.getConnection(url,"postgres","");Statement q=c.createStatement()){
   try(ResultSet r=q.executeQuery("SELECT count(*) FROM orsec.teams")){r.next();yes(r.getInt(1)>=45,"relational teams populated");}
   try(ResultSet r=q.executeQuery("SELECT count(*) FROM orsec.victims")){r.next();yes(r.getInt(1)==120,"relational victims populated");}
   try(ResultSet r=q.executeQuery("SELECT count(*) FROM orsec.measure_responsibilities")){r.next();yes(r.getInt(1)==39,"39 phase responsibilities populated");}
  }
  Record newer=restarted.snapshot().get(team.id);Record conflict=newer.copy();conflict.put("contact","new server");
  yes(restarted.apply(Operation.edit(Role.PC05,conflict,newer.version)).ok(),"second engine creates newer generation");
  Record stale=engine.snapshot().get(team.id);stale.put("contact","stale");
  yes(!engine.apply(Operation.edit(Role.PC05,stale,stale.version)).ok(),"stale server transaction cannot overwrite newer generation");
  System.out.println("ALL "+count+" DATABASE CHECKS PASSED");
 }
}
