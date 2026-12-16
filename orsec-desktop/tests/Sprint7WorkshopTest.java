package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

public final class Sprint7WorkshopTest {
    private static void verify(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("PASS "+label);}
    private static void apply(ServerEngine server,Role role,Record record){Record old=server.snapshot().get(record.id);
        Result result=server.apply(old==null?Operation.create(role,record):Operation.edit(role,record,old.version));
        verify(result.ok(),record.title+" / "+record.status+" / "+result.detail);}
    public static void main(String[] args)throws Exception{
        System.setProperty("orsec.dataset","true");Path folder=Files.createTempDirectory("orsec-sprint7-");
        ServerEngine server=new ServerEngine(folder.resolve("server.bin"));
        State s=server.snapshot();Record p=s.get("DEMO-SG-TICHY");verify(p!=null,"campagne fictive présente");
        Record f=s.get("DEMO-FICHE-3").copy();f.id=TichyUi.newId("FIX");f.put("alternative","Trajet B soumis à vérification");
        verify(!server.apply(Operation.create(Role.PC02,f)).ok(),"un autre poste ne peut pas signer la fiche santé");apply(server,Role.PC04,f);
        verify(!TichyPlanReview.inspect(server.snapshot(),p).missing().isEmpty(),"visa bloqué avant concertation");
        Record meeting=PlanWorkshop.message(p,Role.PC01,PlanWorkshop.MEETING,"",PlanWorkshop.ALL,"Réunion pour le trajet sanitaire").put("date","2026-11-25T09:00");apply(server,Role.PC01,meeting);
        Record pv=PlanWorkshop.message(p,Role.PC01,PlanWorkshop.MINUTES,"",PlanWorkshop.ALL,"PC05 vérifie le trajet B.").put("meeting",meeting.id).put("attendees","SG, responsables des modules");
        verify(!server.apply(Operation.create(Role.PC01,pv)).ok(),"objection sans décision refusée");
        pv.put("sheet3",f.id).put("decision3","Trajet B après contrôle par PC05");apply(server,Role.PC01,pv);
        s=server.snapshot();p=s.get(p.id).copy().put("compiled",PlanWorkshop.signature(s,p));apply(server,Role.PC01,p);
        s=server.snapshot();p=s.get(p.id).copy();verify(TichyPlanReview.inspect(s,p).missing().isEmpty(),"13 fiches et trois phases complètes");
        p.status=TichyPlan.READY;p.put("reviewDigest",TichyPlanReview.inspect(s,p).digest());apply(server,Role.PC01,p);
        State stored=new ServerEngine(folder.resolve("server.bin")).snapshot();Record saved=stored.get(p.id);
        Path doc=folder.resolve("plan.docx");TichyPlanReview.export(stored,saved,doc);
        try(ZipFile z=new ZipFile(doc.toFile())){String xml=new String(z.getInputStream(z.getEntry("word/document.xml")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            verify(xml.contains("Trajet B après contrôle par PC05")&&xml.contains(f.id)&&xml.contains("Suppléant M3"),"Word reprend décision, fiche et suppléant après redémarrage");}
        f.id=TichyUi.newId("FIX");verify(!server.apply(Operation.create(Role.PC04,f)).ok(),"modifications refusées sur la version figée");
        p=saved.copy();p.status=TichyPlan.APC;p.put("apcref","EX-1").put("apcdate","2026-11-25").put("apcauthority","Autorité fictive");apply(server,Role.PC01,p);
        p=server.snapshot().get(p.id).copy();p.status=TichyPlan.APPROVED;p.put("dairaref","EX-2").put("dairadate","2026-11-26").put("dairaauthority","Autorité fictive");apply(server,Role.PC01,p);
        for(var layers:List.of(TerritoryData.TICHY,TerritoryData.SETIF))for(var layer:layers)verify(!TerritoryData.load(layer).join().isEmpty(),layer.label()+" lisible hors ligne");
        var roads=TerritoryData.load(TerritoryData.TICHY.get(1)).join();
        verify(roads.size()==646&&TichyData.road(roads.get(0).id)!=null,"jointure des routes du SIG avec le référentiel opérationnel");
        var feature=roads.get(0);double[] first=feature.paths.get(0);
        var updated=new TerritoryData.Feature(feature,"0:0,"+(first[0]+.0001)+","+first[1]);
        Record correction=Record.of(feature.key,"ROAD",feature.title,"PC05","RESTREINTE","Correction du tracé pour le test","Tichy",0,0)
            .put("osmId",feature.id).put("sourceLayer",feature.layer.file()).put("coords_"+feature.layer.file(),"0:0,"+(first[0]+.0001)+","+first[1]);
        apply(server,Role.PC05,correction);
        verify(new ServerEngine(folder.resolve("server.bin")).snapshot().get(feature.key).status.equals("RESTREINTE"),"restriction cartographique persistante");
        Record invalid=server.snapshot().get(feature.key).copy().put("coords_"+feature.layer.file(),"9999:0,0,0");
        verify(!server.apply(Operation.edit(Role.PC05,invalid,invalid.version)).ok(),"correction hors du tracé refusée");
        verify(updated.paths.get(0)[0]!=first[0]&&feature.paths.get(0)[0]==first[0],"correction de sommet sans modifier la source");
    }
}
