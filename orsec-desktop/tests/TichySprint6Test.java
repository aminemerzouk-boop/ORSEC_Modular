package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Result;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

public final class TichySprint6Test {
    private static int checks;
    private static void yes(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
        System.out.println("PASS "+(++checks)+": "+message);
    }
    private static void ok(ServerEngine engine,Role actor,Record record,Record previous){
        Result response=engine.apply(previous==null?Operation.create(actor,record):Operation.edit(actor,record,previous.version));
        yes(response.ok(),record.kind+" "+record.status+" · "+response.detail);
    }

    public static void main(String[] args)throws Exception {
        System.setProperty("orsec.demo","false");
        System.setProperty("user.home",Files.createTempDirectory("orsec-tichy-s6-").toString());
        Path path=AppPaths.data().resolve("server/state.bin");
        ServerHost host=new ServerHost(path,"tichy-test");
        try{
            host.start(4178);
            ServerEngine server=host.engine();
            State s=server.snapshot();
            Record reference=TichyPlan.reference();
            yes(TichyPlan.measures(s,reference).size()==13,"13 Fiche 09 measures");
            yes(TichyPlan.recommend(s,reference,TichyPlan.PHASES.get(0),TichyPlan.HAZARDS.get(1),false).size()==13,"Fiche 02 emergency flood");
            yes(TichyPlan.recommend(s,reference,TichyPlan.PHASES.get(2),TichyPlan.HAZARDS.get(1),false).size()==8,"Fiche 02 reconstruction flood");
            yes(TichyPlan.recommend(s,reference,TichyPlan.PHASES.get(2),TichyPlan.HAZARDS.get(1),true).size()==13,"full activation uses all enabled measures");
            yes(TichyMapsPane.SHEETS.size()==12&&TichyMapsPane.SHEETS.stream().allMatch(x->TichyMapsPane.class.getResource("tichy/"+x.page()+".jpg")!=null),"12 map files packaged");
            yes(TichyGeo.base().stream().filter(g->g.layer()==TichyGeo.Layer.ROADS).count()>700,"Tichy offline road coverage");
            yes(TichyKnowledge.find(s,reference,Role.PC01,TichyPlan.PHASES.get(0),"Qui est responsable de l’eau potable ?").contains("Algérienne des eaux"),"indexed source-backed response");

            Record plan=reference.copy();
            plan.id="T6PLAN-TEST";plan.status=TichyPlan.DRAFT;plan.put("base",reference.id).put("edition","Test");
            ok(server,Role.PC01,plan,null);
            Record measure=TichyPlan.baseMeasure(plan.id,8).put("needs0","Pompe=1;Tuyaux=2")
                .put("lead0","Indicatif interne").put("deputy0","Relais").put("contact0","Canal privé");
            ok(server,Role.PC01,measure,null);
            yes(server.snapshotFor(Role.PC05).get(measure.id).f("lead0").isBlank(),"lead contact hidden in subordinate snapshot");
            Record stored=server.snapshot().get(plan.id);
            Record wrong=stored.copy();wrong.status=TichyPlan.APPROVED;
            yes(!server.apply(Operation.edit(Role.PC01,wrong,stored.version)).ok(),"cannot skip APC");
            Record premature=stored.copy();premature.status=TichyPlan.APC;
            yes(!server.apply(Operation.edit(Role.PC01,premature,stored.version)).ok(),"cannot skip the review");
            TichyPlanReview.Review incomplete=TichyPlanReview.inspect(server.snapshot(),stored);
            yes(incomplete.missing().size()==38,"finds incomplete assignments in each phase");
            String analysedPlanId=stored.id;int analysedPlanVersion=stored.version;
            yes(incomplete.findings().size()==incomplete.missing().size()
                &&incomplete.findings().stream().allMatch(f->f.readinessBlocking()&&f.planId().equals(analysedPlanId)
                    &&f.planVersion()==analysedPlanVersion&&f.contentDigest().equals(incomplete.digest())),
                "each deterministic blocker is structured and bound to the analysed plan snapshot");
            yes(incomplete.findings().stream().anyMatch(f->f.category()==TichyPlanReview.FindingCategory.RESPONSIBILITY
                &&f.target()==TichyPlanReview.FindingTarget.CONTRIBUTIONS&&f.module().equals(ModuleCatalog.PUBLIC_WORKS)),
                "responsibility findings carry a canonical module navigation target");
            String stableId=incomplete.findings().get(0).id();
            yes(stableId.equals(TichyPlanReview.inspect(server.snapshot(),stored).findings().get(0).id()),
                "finding identifiers are deterministic for the same plan snapshot");
            Record ready=stored.copy();ready.status=TichyPlan.READY;
            ready.put("reviewDigest",incomplete.digest());
            yes(!server.apply(Operation.edit(Role.PC01,ready,stored.version)).ok(),"incomplete version cannot be prepared");
            for(Record row:TichyPlan.measures(server.snapshot(),stored)) {
                Record previous=server.snapshot().get(row.id);
                for(int i=0;i<TichyPlan.PHASES.size();i++){
                    row.put("lead"+i,"Responsable test <&>").put("deputy"+i,"Suppléant test").put("contact"+i,"Canal exercice");
                }
                Result reply=server.apply(previous==null?Operation.create(Role.PC01,row):Operation.edit(Role.PC01,row,previous.version));
                if(!reply.ok())throw new AssertionError(reply.detail);
            }
            TichyPlanReview.Review complete=TichyPlanReview.inspect(server.snapshot(),stored);
            yes(complete.missing().isEmpty()&&complete.findings().isEmpty()&&complete.changes().size()>13,
                "complete directory clears deterministic blockers and preserves comparison with the base plan");
            yes(!server.apply(Operation.edit(Role.PC01,ready,stored.version)).ok(),"rejects an outdated review snapshot");
            ready.put("reviewDigest",complete.digest());
            ok(server,Role.PC01,ready,stored);
            stored=server.snapshot().get(plan.id);
            Record sealedMeasure=server.snapshot().get(measure.id);
            yes(!server.apply(Operation.edit(Role.PC01,sealedMeasure,sealedMeasure.version)).ok(),"prepared plan freezes assignments");
            Path word=Files.createTempFile("orsec-plan-review-",".docx");
            try{
                TichyPlanReview.export(server.snapshot(),stored,word);
                try(java.util.zip.ZipFile archive=new java.util.zip.ZipFile(word.toFile())) {
                    byte[] data=archive.getInputStream(archive.getEntry("word/document.xml")).readAllBytes();
                    String xml=new String(data,java.nio.charset.StandardCharsets.UTF_8);
                    yes(xml.contains("Responsable test &lt;&amp;&gt;")&&xml.contains("Chef de daïra")
                        &&xml.contains(complete.digest()),"Word dossier contains escaped assignments and approval information");
                    javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                        .parse(new java.io.ByteArrayInputStream(data));
                    if(args.length>0)Files.copy(word,Path.of(args[0]),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {Files.deleteIfExists(word);}
            Record reopened=stored.copy();reopened.status=TichyPlan.DRAFT;reopened.fields.remove("reviewDigest");
            ok(server,Role.PC01,reopened,stored);
            stored=server.snapshot().get(plan.id);
            ok(server,Role.PC01,ready,stored);
            stored=server.snapshot().get(plan.id);
            Record next=stored.copy();next.status=TichyPlan.APC;
            next.put("apcauthority","Autorité test").put("apcref","APC-TEST").put("apcdate","2026-11-01");
            ok(server,Role.PC01,next,stored);
            stored=server.snapshot().get(plan.id);
            next=stored.copy();next.status=TichyPlan.APPROVED;
            next.put("dairaauthority","Daïra test").put("dairaref","DA-TEST").put("dairadate","2026-11-02");
            ok(server,Role.PC01,next,stored);
            Record approved=server.snapshot().get(plan.id);
            yes(!server.apply(Operation.edit(Role.PC01,approved,approved.version)).ok(),"approved version is immutable");
            Record newPlan=reference.copy();newPlan.id="T6PLAN-NEW";newPlan.status=TichyPlan.DRAFT;
            newPlan.put("edition","Test 2").put("base",plan.id);
            ok(server,Role.PC01,newPlan,null);
            yes(TichyPlan.measures(server.snapshot(),newPlan).get(7).f("needs0").equals("Pompe=1;Tuyaux=2"),"new version inherits approved measure data");

            ClientService command=client(Role.PC01);
            command.forceOffline(true);
            Record run=TichyPlan.record("T6RUN-TEST",TichyExercise.RUN,"Inondation · atelier","EN COURS","Fictif");
            run.capacity=120;run.put("hazard",TichyPlan.HAZARDS.get(1)).put("medical",12)
              .put("impacts","10=Route bloquée;20=Équipe sans réponse;30=Pompe hors service;40=Centre indisponible");
            command.perform(Operation.create(Role.PC01,run));
            yes(command.queued()==1&&server.snapshot().get(run.id)==null,"training setup queues offline");
            command=client(Role.PC01);
            yes(command.forcedOffline()&&TichyExercise.simulate(command.getState(),run).gap()==40,"SQLite restart restores overlay and 120/80 capacity");
            command.forceOffline(false);command.sync();
            yes(command.queued()==0&&server.snapshot().get(run.id)!=null,"exercise setup synchronizes");
            s=server.snapshot();
            yes(TichyExercise.simulate(s,run).medical()==8,"healthcare capacity separated from shelter");
            Record event=TichyPlan.record(TichyExercise.id(run,"EVT"),"EVENT","Crise d’exercice","ACTIF","Fictif")
                .put("type","Inondation").put("phase","Alerte").put("orsec","Non").put("exerciseId",run.id)
                .put("training","Tichy").put("reports",TichyExercise.id(run,"SIG")).put("latitude",36.667).put("longitude",5.155);
            ok(server,Role.PC01,event,null);
            yes(server.snapshot().get(TichyExercise.id(run,"SIG")).f("eventId").equals(event.id),"report linked atomically");
            Record pre=decision("T6PRE",event,reference,TichyPlan.PRE,"");
            yes(!server.apply(Operation.create(Role.PC07,pre)).ok(),"activation restricted to command");
            ok(server,Role.PC01,pre,null);
            ok(server,Role.PC01,decision("T6ACT",event,reference,TichyPlan.ACTIVE,pre.id),null);
            s=server.snapshot();
            yes(s.get(event.id).f("tichyState").equals(TichyPlan.ACTIVE)&&s.get("T6ACT").f("selected").split(",").length==13,"launch journal and event status");
            Record mission=TichyPlan.mission(event,reference,TichyPlan.measures(s,reference).get(7));
            ok(server,Role.PC01,mission,null);

            Record a=TichyPlan.record("T6AL-TEST","ALERT","Alerte pour PC05","BROUILLON","Vérifier la pompe")
                .put("tracking","Tichy").put("recipients","PC05").put("eventId",event.id).put("priority","Urgente").put("remindMinutes",4);
            ok(server,Role.PC01,a,null);
            yes(server.snapshotFor(Role.PC05).get(a.id)==null,"draft hidden from recipient");
            Record draft=server.snapshot().get(a.id);
            a=draft.copy();a.status="ACTIVE";ok(server,Role.PC01,a,draft);
            ClientService field=client(Role.PC05);field.sync();
            Record msg=field.getState().get(TichyAlerts.messageId(a));
            yes(msg!=null&&Communications.has(field.getState(),msg,Role.PC05,"REÇU"),"receipt on download");
            yes(server.snapshotFor(Role.PC03).get(msg.id)==null,"alert message redacted for unrelated post");
            yes(!server.apply(Operation.create(Role.PC05,Communications.receipt(msg,Role.PC05,"ARRIVÉ"))).ok(),"arrival requires ordered milestones");
            field.forceOffline(true);
            for(String status:List.of("LU","ACCUSÉ","PARTI","ARRIVÉ"))field.receipt(msg,status);
            yes(field.queue().stream().filter(o->o.record.f("messageId").equals(msg.id)).count()==5,"four milestones plus application receipt persist offline");
            field=client(Role.PC05);
            yes(field.queue().stream().filter(o->o.record.f("messageId").equals(msg.id)).count()==5,"offline alert progress recovered from SQLite");
            field.forceOffline(false);field.sync();
            yes(field.queued()==0&&Communications.has(server.snapshot(),msg,Role.PC05,"ARRIVÉ"),"ack and arrival synchronize in order");

            Record before=server.snapshot().get(run.id);
            Record advanced=before.copy();advanced.number=40;
            ok(server,Role.PC01,advanced,before);
            s=server.snapshot();
            TichyExercise.Summary summary=TichyExercise.simulate(s,advanced);
            yes(summary.capacity()==50&&summary.gap()==70&&summary.failures().size()==4,"closure and four injected problems");
            String advice=TichyExercise.recommend(s,measure,TichyPlan.PHASES.get(0),mission,advanced).report();
            yes(advice.contains("Pompe : 1 requis / 0 proposés / 1 manquant")&&advice.contains("Aucune équipe Travaux"),"verified staff and equipment shortages");
            Record patient=Record.of("T6-PAT","PATIENT","Cas anonyme","PC02","PRIS EN CHARGE","","Tichy",0,0)
                .put("eventId",event.id).put("needs","Hébergement").put("triage","Vert");
            ok(server,Role.PC02,patient,null);
            yes(server.snapshotFor(Role.PC01).get(patient.id).f("triage").isBlank(),"victim details minimized outside care posts");

            Record evacuation=Record.of("T6-EVAC","EVACUATION","Évacuation d’exercice","PC06","EN COURS","","Tichy",51,120)
                .put("eventId",event.id).put("shelterId",TichyExercise.id(run,"A"));
            yes(!server.apply(Operation.create(Role.PC06,evacuation)).ok(),"overbooking rejected");
            evacuation.number=10;evacuation.put("shelterId",TichyExercise.id(run,"C"));
            yes(!server.apply(Operation.create(Role.PC06,evacuation)).ok(),"unverified shelter not counted");
            evacuation.put("shelterId",TichyExercise.id(run,"A"));
            ok(server,Role.PC06,evacuation,null);
            yes(server.snapshot().get(TichyExercise.id(run,"A")).number==20,"arrivals change occupancy");
            summary=TichyExercise.simulate(server.snapshot(),advanced);
            yes(summary.demand()==110&&summary.capacity()==40&&summary.gap()==70,"confirmed arrivals reduce need and free space together");
            Record geo=TichyPlan.record("T6GIS-TEST",TichyGeo.FEATURE,"Périmètre d’exercice","VÉRIFIÉ","")
                .put("exerciseId",run.id).put("eventId",event.id).put("layer","PERIMETER").put("shape","Polygone")
                .put("geometry","36.669,5.155;36.666,5.155;36.666,5.158").put("source","Exercice")
                .put("sourceDate","2026-11-17").put("precision","Exercice WGS84").put("verifiedDate","2026-11-17").put("verifiedBy","Test");
            ok(server,Role.PC01,geo,null);
            yes(TichyGeo.operational(server.snapshot(),run.id).stream().anyMatch(f->f.record().id.equals(geo.id))
                &&TichyGeo.operational(server.snapshot(),"").stream().noneMatch(f->f.record().id.equals(geo.id)),"exercise geometry scoped to training map");
            Record check=TichyPlan.record("T6CHECK-TEST",TichyExercise.CHECK,"Matériel","MANQUANT","Pompe absente").put("exerciseId",run.id).put("teamId",TichyExercise.id(run,"TP"));
            ok(server,Role.PC01,check,null);
            Record review=TichyPlan.record("T6REV-TEST",TichyExercise.REVIEW,"Renfort","RETENU","Demander une pompe").put("basis",advice).put("exerciseId",run.id);
            ok(server,Role.PC01,review,null);
            yes(TichyExercise.exerciseReport(server.snapshot(),advanced).contains("Pompe absente")&&server.snapshot().verifyJournal(),"review and checklist captured in report and journal");
            ok(server,Role.PC01,decision("T6LIFT",event,reference,TichyPlan.LIFT,"T6ACT"),null);
            yes(new ServerEngine(path).snapshot().get(event.id).f("tichyState").equals(TichyPlan.LIFT),"activation and lift retained after restart");
        }finally{host.stop();}
        System.out.println("ALL "+checks+" SPRINT 6 CHECKS PASSED");
    }

    private static ClientService client(Role role){
        ClientService client=new ClientService(role);
        client.configure("127.0.0.1","tichy-test");
        return client;
    }

    private static Record decision(String id,Record event,Record plan,String status,String previous){
        return TichyPlan.record(id,TichyPlan.DECISION,"Décision "+status,status,"Exercice")
            .put("eventId",event.id).put("planId",plan.id).put("previous",previous).put("phase",TichyPlan.PHASES.get(0))
            .put("hazard",TichyPlan.HAZARDS.get(1)).put("mode",TichyPlan.RECOMMENDED).put("authority","PC01")
            .put("reference","EX-1").put("pcf","PCF exercice").put("pco","PCO exercice").put("logistics","Base exercice");
    }
}
