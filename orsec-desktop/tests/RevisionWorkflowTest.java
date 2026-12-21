package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static dz.orsec.core.PlanWorkshop.*;
import static dz.orsec.core.RevisionFlow.*;

public class RevisionWorkflowTest{
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("OK "+label);}
    static void send(ServerEngine server,Role role,Record r,boolean expect){
        Record old=server.snapshot().get(r.id);Result result=server.apply(old==null?Operation.create(role,r):Operation.edit(role,r,old.version));
        check(result.ok()==expect,r.f("workType")+" "+r.status+" "+result.detail);
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("revision-orsec-");System.setProperty("user.home",root.toString());System.setProperty("orsec.dataset","true");
        ServerEngine server=new ServerEngine(root.resolve("state.bin"));State s=server.snapshot();
        long count=s.byKind(TichyPlan.PLAN).stream().filter(p->p.f("template").equals("Oui")).count();check(count==3,"Trois modèles présents");
        Record p=s.get("DEMO-SG-TICHY");check(p!=null,"Atelier chargé");
        String a=s.get("DEMO-FICHE-3").f("routeA");check(!a.isBlank(),"Observation liée à une géométrie");
        Record request=message(p,Role.PC04,SUPPORT,ModuleCatalog.HEALTH,
            String.join(",",ModuleCatalog.GENERAL_SECRETARIAT,ModuleCatalog.TRANSPORT,ModuleCatalog.HEALTH),
            "Mobiliser le minibus de l’exercice").put("provider",ModuleCatalog.TRANSPORT).put("quantity","1").put("place","Point A").put("due","2026-11-28");
        send(server,Role.PC04,request,true);check(gaps(server.snapshot(),p).size()==1,"Demande sans accord bloquante");
        Record answer=message(p,Role.PC06,ACCEPT,ModuleCatalog.TRANSPORT,
            String.join(",",ModuleCatalog.GENERAL_SECRETARIAT,ModuleCatalog.HEALTH),
            "Minibus réservé · registre pédagogique").put("parent",request.id).put("result","Accepté");
        send(server,Role.PC04,answer,false);send(server,Role.PC06,answer,true);
        Record invitation=message(p,Role.PC01,MEETING,"",ALL,"Examiner l’objection Santé").put("date","2026-11-25T14:00");send(server,Role.PC01,invitation,true);
        String b=TerritoryData.load(TerritoryData.TICHY.get(1)).join().stream().filter(f->!f.key.equals(a)).findFirst().get().key;
        Record pv=message(p,Role.PC01,MINUTES,"",ALL,"Vérifier B avant toute décision").put("meeting",invitation.id).put("attendees","Santé, TP, SG")
            .put(PlanWorkshop.moduleField("sheet",ModuleCatalog.HEALTH),"DEMO-FICHE-3")
            .put(PlanWorkshop.moduleField("decision",ModuleCatalog.HEALTH),"Deux reconnaissances attendues").put("routeA",a).put("routeB",b);
        send(server,Role.PC01,pv,true);check(gaps(server.snapshot(),p).size()==3,"Deux preuves et arbitrage attendus");
        Record choice=message(p,Role.PC01,FINAL,"",ALL,"Trajet retenu pour l’exercice").put("parent",pv.id).put("routeB",b).put("fallback","Demander un nouvel accès au SG");
        send(server,Role.PC01,choice,false);
        for(String module:ROUTE_PROOF_MODULES){Role actor=ModuleCatalog.executionContext(module);
            Record proof=message(p,actor,PROOF,module,String.join(",",ModuleCatalog.GENERAL_SECRETARIAT,ModuleCatalog.HEALTH,ModuleCatalog.PUBLIC_WORKS),
                "Constat de simulation").put("parent",pv.id).put("routeB",b).put("source","PV terrain "+module).put("result","Confirmé")
                .put("day","2026-11-25").put("author","Responsable "+module);send(server,actor,proof,true);
            choice.put(PlanWorkshop.moduleField("proof",module),proof.id);}
        send(server,Role.PC01,choice,true);check(gaps(server.snapshot(),p).isEmpty(),"Arbitrage après deux preuves");
        p=server.snapshot().get(p.id).copy()
            .put(PlanWorkshop.moduleField("editorial",ModuleCatalog.HEALTH),"Contrôle sanitaire du passage et des admissions.")
            .put("editorial9","Vérification du débit du point d’eau.")
            .put("compiled",signature(server.snapshot(),p));send(server,Role.PC01,p,true);
        p=server.snapshot().get(p.id).copy();p.status=TichyPlan.READY;p.put("reviewDigest",TichyPlanReview.inspect(server.snapshot(),p).digest());send(server,Role.PC01,p,true);
        Path doc=root.resolve("plan.docx");TichyPlanReview.export(server.snapshot(),server.snapshot().get(p.id),doc);
        try(var zip=new ZipFile(doc.toFile())){String xml=new String(zip.getInputStream(zip.getEntry("word/document.xml")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);check(xml.contains(b)&&xml.contains(choice.f(PlanWorkshop.moduleField("proof",ModuleCatalog.HEALTH)))&&xml.contains(choice.f("fallback")),"Référence SIG, preuves et repli dans le Word");
            check(xml.contains("Contrôle sanitaire du passage et des admissions.")&&xml.contains("Vérification du débit du point d’eau."),"L’export inclut les clés éditoriales canoniques et lit encore leur ancien champ numérique");}
        Record template=s.get("MODELE-CRUE");Record run=message(template,Role.PC01,RUN,ModuleCatalog.HEALTH,ALL,"Exercice sur table · route coupée").put("target",b);send(server,Role.PC01,run,true);
        Record gap=message(template,Role.PC04,GAP,ModuleCatalog.HEALTH,ModuleCatalog.GENERAL_SECRETARIAT,"Prévoir une nouvelle reconnaissance").put("parent",run.id).put("target",b);send(server,Role.PC04,gap,true);
        TichyPlanReview.export(server.snapshot(),template,root.resolve("modele-apres-exercice.docx"));
        Record register=Record.of("TEST-REG-ENERGIE",ServiceRegister.KIND,"Alimentation centre","PC05","Confirmé","","Sétif",0,0).put("module","6").put("first","Site exercice").put("second","Groupe de secours");
        send(server,Role.PC05,register,false);register.put("author","Vérificateur énergie").put("source","Feuille 1");send(server,Role.PC05,register,true);
        Record changed=register.copy().put("module","8");send(server,Role.PC05,changed,false);
        State recovered=new ServerEngine(root.resolve("state.bin")).snapshot();check(recovered.get(gap.id)!=null&&recovered.get(register.id)!=null,"Persistance après réouverture");
    }
}
