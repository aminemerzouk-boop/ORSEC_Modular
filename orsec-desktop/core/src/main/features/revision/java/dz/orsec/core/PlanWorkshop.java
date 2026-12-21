package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import java.util.*;
import java.time.LocalDateTime;
import static dz.orsec.core.TichyPlan.check;

/** Immutable correspondence is the source of each editorial decision. */
final class PlanWorkshop {
    static final String REQUEST="Collecte", SHEET="Fiche module", MEETING="Réunion", MINUTES="Compte rendu";
    static final String ALL=String.join(",",ModuleCatalog.measureModules());
    static final String LEGACY_ALL="PC02,PC03,PC04,PC05,PC06";
    static Record draft(String edition,String hazard) {
        check(!edition.isBlank()&&edition.length()<=100,"Indiquez une version de 1 à 100 caractères.");
        Record p=TichyPlan.reference();
        p.id=TichyUi.newId("PLAN"); p.status=TichyPlan.DRAFT;
        return p.put("base",TichyPlan.REFERENCE).put("edition",edition).put("guided","Oui").put("hazard",hazard);
    }
    static List<Record> modules(State s,Record p){
        return TichyPlan.measures(s,p).stream().filter(m->m.status.equals("EN SERVICE")).toList();
    }
    static List<Record> history(State s,Record p){
        return s.byKind("MESSAGE").stream().filter(m->m.f("workPlan").equals(p.id))
            .sorted(Comparator.comparingLong((Record m)->m.updated).thenComparing(m->m.id)).toList();
    }
    static String moduleIdentity(String value){
        if(value==null||value.isBlank())return "";
        String canonical=ModuleCatalog.moduleForLegacyMeasure(value);
        return canonical==null?value.trim():canonical;
    }
    static String moduleField(String prefix,String module){
        String identity=moduleIdentity(module);
        if(ModuleCatalog.measureIndex(identity)==0)throw new IllegalArgumentException("Module de mesure inconnu.");
        return prefix+"."+identity;
    }
    static String moduleFieldValue(Record record,String prefix,String module){
        String identity=moduleIdentity(module);
        if(ModuleCatalog.measureIndex(identity)==0)return "";
        String canonical=record.f(moduleField(prefix,identity));
        return canonical.isBlank()?record.f(prefix+ModuleCatalog.measureIndex(identity)):canonical;
    }
    static Record last(List<Record> history,String type,String module){
        Record result=null;String wanted=moduleIdentity(module);
        for(Record m:history)if(type.equals(m.f("workType"))&&wanted.equals(moduleIdentity(m.f("module"))))result=m;
        return result;
    }
    static Record message(Record p,Role actor,String type,String module,String to,String body){
        String identity=module==null||module.isBlank()?"":moduleIdentity(module);
        String recipients=LEGACY_ALL.equals(to)?LEGACY_ALL:ModuleCatalog.canonicalPlanRecipients(to);
        String moduleLabel=identity.isBlank()?"":ModuleCatalog.label(identity);
        return Record.of(TichyUi.newId("SG"),"MESSAGE",type+" · "+p.f("edition")+(moduleLabel.isBlank()?"":" · "+moduleLabel),
            actor.name(),"ENVOYÉ",body,"Tichy",0,0).put("workPlan",p.id).put("workType",type).put("module",identity)
            .put("recipients",recipients).put("ackRequired","Oui");
    }
    static String inventory(State s,String module,String scope){
        List<String> lines=new ArrayList<>();
        for(Record r:s.records.values()){
            if(!ModuleCatalog.recordBelongsToModule(r,module)||!"Tichy".equals(r.location)||!TichyPlan.scope(r).equals(scope))continue;
            String availability=switch(r.kind){
                case "TEAM" -> Catalog.teamBusy(s,r.id,"")?"déjà affectée":r.status;
                case "RESOURCE" -> TichyInventory.free(s,r,"")+" disponible(s) / "+r.capacity+" déclaré(s)";
                case "SHELTER","FACILITY" -> TichyInventory.admissionPlaces(s,r)+" place(s) disponible(s)";
                default -> null;
            };
            if(availability!=null)lines.add(r.title+" ["+r.id+"] · "+availability+" · "+(TichyInventory.verified(r)?"vérifié par "+r.f("verifiedBy"):"à vérifier"));
        }
        return lines.isEmpty()?"Aucun moyen renseigné pour ce module à Tichy.":String.join("\n",lines);
    }
    /** Compatibility view for callers which only have the old workstation role. */
    @Deprecated static String inventory(State s,Role post,String scope){
        List<String> lines=new ArrayList<>();
        for(Record r:s.records.values()){
            if(!post.name().equals(r.owner)||!"Tichy".equals(r.location)||!TichyPlan.scope(r).equals(scope))continue;
            String availability=switch(r.kind){
                case "TEAM" -> Catalog.teamBusy(s,r.id,"")?"déjà affectée":r.status;
                case "RESOURCE" -> TichyInventory.free(s,r,"")+" disponible(s) / "+r.capacity+" déclaré(s)";
                case "SHELTER","FACILITY" -> TichyInventory.admissionPlaces(s,r)+" place(s) disponible(s)";
                default -> null;
            };
            if(availability!=null)lines.add(r.title+" ["+r.id+"] · "+availability+" · "+(TichyInventory.verified(r)?"vérifié par "+r.f("verifiedBy"):"à vérifier"));
        }
        return lines.isEmpty()?"Aucun moyen renseigné pour ce poste à Tichy.":String.join("\n",lines);
    }
    static void validate(State s,Role role,Record r){validate(s,role,r,"");}
    static void validate(State s,Role role,Record r,String activeModule){
        if(!r.kind.equals("MESSAGE")||r.f("workType").isBlank())return;
        Record p=s.get(r.f("workPlan"));
        check(p!=null&&p.kind.equals(TichyPlan.PLAN)&&(p.status.equals(TichyPlan.DRAFT)||RevisionFlow.AFTER.contains(r.f("workType"))),"Cette collecte est close.");
        check(!r.detail.isBlank(),"Précisez le contenu.");
        var h=history(s,p);
        for(String ref:List.of(r.f("routeA"),r.f("routeB")))if(!ref.isBlank())check(TerritoryData.load(TerritoryData.TICHY.get(1)).join().stream().anyMatch(f->f.key.equals(ref)),"Tronçon absent du référentiel de Tichy.");
        switch(r.f("workType")){
            case SHEET -> {
                String owner=moduleIdentity(r.f("module"));
                check(modules(s,p).stream().anyMatch(m->owner.equals(moduleIdentity(m.f("module")))
                    ||owner.equals(moduleIdentity(m.f("code")))),"Le module ciblé est absent de cette version.");
                boolean routedToCommand=ModuleCatalog.planRecipientModules(r.f("recipients")).contains(ModuleCatalog.GENERAL_SECRETARIAT);
                check(RevisionFlow.moduleActor(role,owner,activeModule)&&routedToCommand,
                    "Cette fiche appartient au module affecté.");
                for(int i=0;i<3;i++)for(String k:List.of("lead","deputy","contact","procedure"))
                    check(!r.f(k+i).isBlank(),"Complétez les responsables, contacts et consignes des trois phases.");
                if("2".equals(p.f("workflow"))){for(var field:RevisionFlow.FIELDS.entrySet())check(!r.f(field.getKey()).isBlank(),field.getValue()+" à compléter.");java.time.LocalDate.parse(r.f("checkDate"));}
                check(!r.f("inventory").isBlank()&&!r.f("means").isBlank(),"Confirmez les moyens retenus.");
            }
            case REQUEST,MEETING,MINUTES -> {
                check(RevisionFlow.commandActor(role,activeModule),"Action réservée au Secrétariat général.");
                boolean allModules=LEGACY_ALL.equals(r.f("recipients"))
                    ||ModuleCatalog.reachesAllMeasureModules(r.f("recipients"))
                    ||ModuleCatalog.hasFullLegacyPlanAudience(r.f("recipients"));
                check(r.f("module").isEmpty()&&allModules,
                    "Les modules contributeurs doivent être destinataires.");
                if(r.f("workType").equals(MEETING))LocalDateTime.parse(r.f("date"));
                if(r.f("workType").equals(MINUTES)){
                    Record meeting=last(h,MEETING,"");
                    check(meeting!=null&&meeting.id.equals(r.f("meeting")),"Sélectionnez la réunion actuelle.");
                    if("2".equals(p.f("workflow"))){for(String k:List.of("reason","followOwner","due","expected"))check(!r.f(k).isBlank(),"Précisez le motif, le responsable, l’échéance et la preuve attendue.");
                        if(!r.f("routeA").isBlank())check(!r.f("routeB").isBlank()&&!r.f("routeB").equals(r.f("routeA")),"Choisissez un tronçon alternatif distinct.");}
                    check(!r.f("attendees").isBlank(),"Précisez les participants.");
                    for(Record m:modules(s,p)){
                        String module=ModuleCatalog.moduleForMeasure(m);
                        Record sheet=last(h,SHEET,module);
                        if(sheet!=null&&!sheet.f("objection").isBlank())
                            check(!moduleFieldValue(r,"decision",module).isBlank()
                                &&moduleFieldValue(r,"sheet",module).equals(sheet.id),"Consignez une décision pour "+m.title+".");
                    }
                }
            }
            default -> RevisionFlow.validate(s,role,r,activeModule);
        }
    }
    static String signature(State s,Record p){
        return Domain.digest(String.join("|",history(s,p).stream().filter(r->!RevisionFlow.AFTER.contains(r.f("workType"))).map(r->r.id).sorted().toList()));
    }
    static List<String> pending(State s,Record p){
        List<String> notes=new ArrayList<>();var h=history(s,p);
        Record meeting=last(h,MEETING,""),pv=last(h,MINUTES,"");
        if(meeting==null)notes.add("Convoquer les responsables de modules.");
        if(pv==null||meeting==null||!meeting.id.equals(pv.f("meeting")))notes.add("Consigner les décisions de la réunion actuelle.");
        for(Record m:modules(s,p)){
            String module=ModuleCatalog.moduleForMeasure(m); Record f=last(h,SHEET,module);
            if(f==null)notes.add(m.title+" · fiche attendue de "+ModuleCatalog.label(module));
            else if(!f.f("objection").isBlank()&&(pv==null||!moduleFieldValue(pv,"sheet",module).equals(f.id)
                ||moduleFieldValue(pv,"decision",module).isBlank()))
                notes.add(m.title+" · objection à arbitrer");
        }
        notes.addAll(RevisionFlow.gaps(s,p));return notes;
    }
    static String preview(State s,Record p){
        var h=history(s,p);var pv=last(h,MINUTES,"");StringBuilder b=new StringBuilder("Aléa étudié · "+p.f("hazard")+"\n");
        for(Record m:modules(s,p)){
            String module=ModuleCatalog.moduleForMeasure(m);Record f=last(h,SHEET,module);
            b.append("\n").append(Portal.service(module).shortName()).append(" · ").append(m.title).append("\n");
            if(f==null){b.append("Fiche attendue.\n");continue;}
            b.append(f.detail).append("\nMoyens retenus · ").append(f.f("means")).append("\n");
            for(int i=0;i<3;i++)b.append(TichyPlan.PHASES.get(i)).append(" · ").append(f.f("lead"+i)).append(" / ").append(f.f("deputy"+i)).append(" · ").append(f.f("procedure"+i)).append("\n");
            for(var k:RevisionFlow.FIELDS.entrySet())if(!f.f(k.getKey()).isBlank())b.append(k.getValue()).append(" · ").append(f.f(k.getKey())).append("\n");
            if(!f.f("objection").isBlank())b.append("Objection · ").append(f.f("objection")).append("\nSolution proposée · ").append(f.f("alternative")).append("\nDécision · ").append(pv==null?"En attente":moduleFieldValue(pv,"decision",module)).append("\n");
        }
        if(pv!=null)b.append("\nCompte rendu · ").append(pv.detail).append("\nParticipants · ").append(pv.f("attendees"));
        for(Record item:h)if(List.of(RevisionFlow.FINAL,RevisionFlow.PROOF,RevisionFlow.ACCEPT).contains(item.f("workType")))b.append("\n\n").append(RevisionFlow.evidenceText(item));
        return b.toString();
    }
    static void compile(State s,Record p,Record old,long time){
        if(!p.kind.equals(TichyPlan.PLAN)||p.f("compiled").isBlank()||old!=null&&old.f("compiled").equals(p.f("compiled")))return;
        var h=history(s,p);var pv=last(h,MINUTES,"");
        for(Record measure:modules(s,p)){
            String module=ModuleCatalog.moduleForMeasure(measure);Record f=last(h,SHEET,module);if(f==null)continue;
            String decision=pv==null?"":moduleFieldValue(pv,"decision",module);
            if(measure.f("workSheet").equals(f.id)&&measure.f("decision").equals(decision))continue;
            Record m=measure.copy();m.owner="PC01";
            for(int i=0;i<3;i++)for(String k:List.of("lead","deputy","contact","procedure"))m.put(k+i,f.f(k+i));
            m.put("workSheet",f.id).put("means",f.f("means")).put("inventory",f.f("inventory"))
                .put("objection",f.f("objection")).put("alternative",f.f("alternative")).put("decision",decision);
            for(String k:RevisionFlow.FIELDS.keySet())m.put(k,f.f(k));for(String k:List.of("routeA","specific1","specific2"))m.put(k,f.f(k));
            m.detail=f.detail;
            Record existing=s.get(m.id);m.version=existing==null?1:existing.version+1;m.updated=time;s.records.put(m.id,m);
        }
    }
}
