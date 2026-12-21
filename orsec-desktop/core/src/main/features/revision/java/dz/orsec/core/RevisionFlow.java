package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.util.*;
import java.time.LocalDate;
import static dz.orsec.core.TichyPlan.check;

final class RevisionFlow {
    static final String READ="Demande ouverte", STARTED="Contribution en cours", ASK="Demande au module", SUPPORT="Besoin interservices", ACCEPT="Réponse du fournisseur",
        PROOF="Vérification terrain", FINAL="Arbitrage vérifié", DISTRIBUTE="Diffusion de version",
        RUN="Simulation de version", GAP="Action de révision";
    static final Set<String> AFTER=Set.of(DISTRIBUTE,RUN,GAP);
    static final List<String> ROUTE_PROOF_MODULES=List.of(ModuleCatalog.HEALTH,ModuleCatalog.PUBLIC_WORKS);
    static final String[] STEPS={"Ouvrir la révision","Collecter les contributions","Vérifier les équipes","Vérifier les moyens","Rédiger les modules","Relier les services","Préparer la réunion","Décider en réunion","Vérifier les preuves","Générer le document","Visas et diffusion","Simuler et améliorer"};
    static final LinkedHashMap<String,String> FIELDS=new LinkedHashMap<>();
    static {FIELDS.put("trigger","Signal de déclenchement");FIELDS.put("authority","Autorité qui donne l’ordre");FIELDS.put("call","Premier interlocuteur");FIELDS.put("assembly","Point de rassemblement");FIELDS.put("team","Équipe affectée");FIELDS.put("destination","Destinataire du compte rendu");FIELDS.put("fallback","Solution de repli");FIELDS.put("evidence","Source et référence");FIELDS.put("checkDate","Date de vérification");}
    static void validate(State s,Role role,Record m){validate(s,role,m,"");}
    static void validate(State s,Role role,Record m,String activeModule){
        String type=m.f("workType");Record p=s.get(m.f("workPlan"));String code=m.f("module");
        var history=PlanWorkshop.history(s,p);
        String to=m.f("recipients");
        if(AFTER.contains(type))check(p.status.equals(TichyPlan.APPROVED),"La version doit porter les deux visas.");
        switch(type){
            case ASK->{check(commandActor(role,activeModule)&&ModuleCatalog.measureIndex(code)>0&&recipientMatches(to,code),"Destinataire du module requis.");LocalDate.parse(m.f("due"));check(!m.f("lead").isBlank()&&!m.f("deputy").isBlank(),"Indiquez le titulaire et son suppléant.");}
            case READ,STARTED->{Record source=parent(s,m,ASK);check(moduleIdentity(code).equals(moduleIdentity(source.f("module")))&&moduleActor(role,code,activeModule),"Suivi réservé au responsable du module.");}
            case SUPPORT->{check(commandActor(role,activeModule)||moduleActor(role,code,activeModule),"Demande réservée au service concerné.");check(!moduleIdentity(code).equals(moduleIdentity(m.f("provider"))),"Choisissez un service différent.");requireMeasureModule(m.f("provider"));LocalDate.parse(m.f("due"));check(!m.f("quantity").isBlank()&&!m.f("place").isBlank(),"Précisez quantité et lieu.");}
            case ACCEPT->{Record source=parent(s,m,SUPPORT);check(moduleIdentity(source.f("provider")).equals(moduleIdentity(code))&&moduleActor(role,source.f("provider"),activeModule),"Seul le fournisseur peut répondre.");check(Set.of("Accepté","Refusé").contains(m.f("result")),"Indiquez la réponse.");}
            case PROOF->{Record pv=parent(s,m,PlanWorkshop.MINUTES);check(pv.id.equals(PlanWorkshop.last(history,PlanWorkshop.MINUTES,"").id),"La décision a changé.");check(Set.of(ModuleCatalog.HEALTH,ModuleCatalog.PUBLIC_WORKS).contains(moduleIdentity(code))&&moduleActor(role,code,activeModule),"Vérification réservée à Santé ou Travaux publics.");check(Set.of("À vérifier","Confirmé","Rejeté").contains(m.f("result")),"Résultat de vérification inconnu.");check(!pv.f("routeB").isBlank()&&pv.f("routeB").equals(m.f("routeB")),"Tronçon à vérifier absent.");LocalDate.parse(m.f("day"));check(!m.f("author").isBlank()&&!m.f("source").isBlank(),"Identifiez le vérificateur et sa preuve.");}
            case FINAL->{Record pv=parent(s,m,PlanWorkshop.MINUTES);check(commandActor(role,activeModule)&&pv.id.equals(PlanWorkshop.last(history,PlanWorkshop.MINUTES,"").id),"Décision du secrétariat général requise.");check(!pv.f("routeB").isBlank()&&pv.f("routeB").equals(m.f("routeB")),"Le trajet doit correspondre au PV.");for(String module:ROUTE_PROOF_MODULES){Record e=linked(history,PROOF,pv.id,module);check(e!=null&&"Confirmé".equals(e.f("result"))&&PlanWorkshop.moduleFieldValue(m,"proof",module).equals(e.id),"Preuve favorable attendue de "+Portal.service(module).shortName());}check(!m.f("fallback").isBlank(),"Précisez le repli.");}
            case DISTRIBUTE->{check(commandActor(role,activeModule),"Diffusion réservée au secrétariat général.");}
            case RUN->{check(commandActor(role,activeModule),"Le secrétariat général lance l’exercice.");requireMeasureModule(code);}
            case GAP->{parent(s,m,RUN);requireMeasureModule(code);check(commandActor(role,activeModule)||moduleActor(role,code,activeModule),"Service non concerné.");check(!m.f("target").isBlank(),"Indiquez le paragraphe, l’objet ou la ressource à réviser.");}
            default->throw new IllegalArgumentException("Type de contribution inconnu.");
        }
    }
    static String moduleIdentity(String code){return PlanWorkshop.moduleIdentity(code);}
    static boolean commandActor(Role role,String activeModule){
        if(activeModule==null||activeModule.isBlank())return role==Role.PC01;
        return ModuleCatalog.GENERAL_SECRETARIAT.equals(moduleIdentity(activeModule));
    }
    static boolean moduleActor(Role role,String code,String activeModule){
        String module=moduleIdentity(code);if(module.isBlank())return false;
        if(activeModule!=null&&!activeModule.isBlank())return module.equals(moduleIdentity(activeModule));
        if(ModuleCatalog.measureIndex(module)==0)return false;
        return role==post(module)||role==ModuleCatalog.executionContext(module);
    }
    static boolean recipientMatches(String recipients,String code){
        String wanted=moduleIdentity(code);
        if(ModuleCatalog.measureIndex(wanted)==0)return false;
        if(ModuleCatalog.planRecipientModules(recipients).contains(wanted))return true;
        for(String value:Objects.toString(recipients,"").split(","))try{
            Role legacy=Role.valueOf(value.trim().toUpperCase(Locale.ROOT));
            if(legacy==post(wanted)||legacy==ModuleCatalog.executionContext(wanted))return true;
        }catch(IllegalArgumentException ignored){}
        return false;
    }
    static String requireMeasureModule(String code){
        String module=moduleIdentity(code);
        check(ModuleCatalog.measureIndex(module)>0,"Module inconnu.");
        return module;
    }
    /** Historical post lookup for the compatibility actor adapter and old fixtures only. */
    @Deprecated static Role post(String code){
        int n=ModuleCatalog.measureIndex(code);
        check(n>=1&&n<=13,"Module inconnu.");
        return Role.valueOf(TichyPlan.baseMeasure(TichyPlan.REFERENCE,n).f("post"));
    }
    static Record parent(State s,Record r,String type){Record base=s.get(r.f("parent"));check(base!=null&&base.f("workType").equals(type)&&base.f("workPlan").equals(r.f("workPlan")),"Pièce source absente de cette version.");return base;}
    static Record linked(List<Record> history,String type,String id,String code){Record result=null;String wanted=moduleIdentity(code);for(Record r:history)if(r.f("workType").equals(type)&&r.f("parent").equals(id)&&(wanted.isEmpty()||moduleIdentity(r.f("module")).equals(wanted)))result=r;return result;}
    static List<String> gaps(State s,Record plan){
        List<String> out=new ArrayList<>();List<Record> h=PlanWorkshop.history(s,plan);
        for(Record request:h)if(request.f("workType").equals(SUPPORT)){Record response=linked(h,ACCEPT,request.id,"");if(response==null||!"Accepté".equals(response.f("result")))out.add("Accord attendu · "+Portal.service(request.f("provider")).shortName()+" · "+request.detail);}
        Record pv=PlanWorkshop.last(h,PlanWorkshop.MINUTES,"");
        if(pv!=null&&!pv.f("routeB").isBlank()){
            for(String module:ROUTE_PROOF_MODULES){Record proof=linked(h,PROOF,pv.id,module);if(proof==null||!"Confirmé".equals(proof.f("result")))out.add("Confirmer le trajet B · "+Portal.service(module).shortName()+" · "+pv.f("routeB"));}
            Record result=linked(h,FINAL,pv.id,"");
            if(result==null)out.add("Secrétariat général · arrêter le trajet et le repli après les deux contrôles.");
            else for(String module:ROUTE_PROOF_MODULES){Record proof=linked(h,PROOF,pv.id,module);if(proof!=null&&!proof.id.equals(PlanWorkshop.moduleFieldValue(result,"proof",module)))out.add("Revoir la décision après la nouvelle preuve de "+Portal.service(module).shortName());}
        }
        if("2".equals(plan.f("workflow"))){Map<String,String> allocated=new HashMap<>();
            for(Record m:PlanWorkshop.modules(s,plan)){String module=ModuleCatalog.moduleForMeasure(m);Record f=PlanWorkshop.last(h,PlanWorkshop.SHEET,module);if(f==null)continue;
                String team=f.f("team").strip().toLowerCase(Locale.ROOT);if(!team.isEmpty()){String previous=allocated.putIfAbsent(team,m.title);
                    if(previous!=null)out.add("Équipe déclarée deux fois · "+f.f("team")+" · "+previous+" et "+m.title);}
                for(int i=0;i<3;i++)if(!f.f("lead"+i).isBlank()&&f.f("lead"+i).strip().equalsIgnoreCase(f.f("deputy"+i).strip()))
                    out.add(m.title+" · distinguer le titulaire du suppléant en phase "+TichyPlan.PHASES.get(i));}}
        return out;
    }
    static String evidenceText(Record r){
        StringBuilder text=new StringBuilder(r.f("workType")+" · "+r.id+"\n"+r.detail);
        for(String key:List.of("routeA","routeB","source","day","author","result","fallback","parent","target","quantity","place","due","reason","expected")){
            if(r.f(key).isBlank())continue;
            String label=switch(key){
                case "routeA"->"Tronçon initial";case "routeB"->"Tronçon alternatif";case "source"->"Source";
                case "day"->"Date";case "author"->"Vérificateur";case "result"->"Résultat";
                case "fallback"->"Repli";case "parent"->"Pièce liée";case "target"->"Objet concerné";
                case "quantity"->"Quantité";case "place"->"Lieu";case "due"->"Échéance";
                case "reason"->"Motif";default->"Preuve attendue";
            };
            text.append("\n").append(label).append(" · ").append(r.f(key));
        }
        for(String module:ROUTE_PROOF_MODULES){
            String proof=PlanWorkshop.moduleFieldValue(r,"proof",module);
            if(!proof.isBlank())text.append("\nPreuve · ").append(Portal.service(module).shortName()).append(" · ").append(proof);
        }
        return text.toString();
    }
}
