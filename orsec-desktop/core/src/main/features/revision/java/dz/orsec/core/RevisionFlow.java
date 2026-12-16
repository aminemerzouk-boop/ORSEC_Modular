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
    static final String[] STEPS={"Ouvrir la révision","Collecter les contributions","Vérifier les équipes","Vérifier les moyens","Rédiger les modules","Relier les services","Préparer la réunion","Décider en réunion","Vérifier les preuves","Générer le document","Visas et diffusion","Simuler et améliorer"};
    static final LinkedHashMap<String,String> FIELDS=new LinkedHashMap<>();
    static {FIELDS.put("trigger","Signal de déclenchement");FIELDS.put("authority","Autorité qui donne l’ordre");FIELDS.put("call","Premier interlocuteur");FIELDS.put("assembly","Point de rassemblement");FIELDS.put("team","Équipe affectée");FIELDS.put("destination","Destinataire du compte rendu");FIELDS.put("fallback","Solution de repli");FIELDS.put("evidence","Source et référence");FIELDS.put("checkDate","Date de vérification");}
    static void validate(State s,Role role,Record m){
        String type=m.f("workType");Record p=s.get(m.f("workPlan"));String code=m.f("module");
        var history=PlanWorkshop.history(s,p);
        String to=m.f("recipients");
        if(AFTER.contains(type))check(p.status.equals(TichyPlan.APPROVED),"La version doit porter les deux visas.");
        switch(type){
            case ASK->{check(role==Role.PC01&&!code.isEmpty()&&post(code)==Role.parse(to),"Destinataire du module requis.");LocalDate.parse(m.f("due"));check(!m.f("lead").isBlank()&&!m.f("deputy").isBlank(),"Indiquez le titulaire et son suppléant.");}
            case READ,STARTED->{Record source=parent(s,m,ASK);check(code.equals(source.f("module"))&&post(code)==role,"Suivi réservé au responsable du module.");}
            case SUPPORT->{check(role==Role.PC01||role==post(code),"Demande réservée au service concerné.");check(!code.equals(m.f("provider")),"Choisissez un service différent.");post(m.f("provider"));LocalDate.parse(m.f("due"));check(!m.f("quantity").isBlank()&&!m.f("place").isBlank(),"Précisez quantité et lieu.");}
            case ACCEPT->{Record source=parent(s,m,SUPPORT);check(post(source.f("provider"))==role&&source.f("provider").equals(code),"Seul le fournisseur peut répondre.");check(Set.of("Accepté","Refusé").contains(m.f("result")),"Indiquez la réponse.");}
            case PROOF->{Record pv=parent(s,m,PlanWorkshop.MINUTES);check(pv.id.equals(PlanWorkshop.last(history,PlanWorkshop.MINUTES,"").id),"La décision a changé.");check(Set.of("3","8").contains(code)&&post(code)==role,"Vérification réservée à Santé ou Travaux publics.");check(Set.of("À vérifier","Confirmé","Rejeté").contains(m.f("result")),"Résultat de vérification inconnu.");check(!pv.f("routeB").isBlank()&&pv.f("routeB").equals(m.f("routeB")),"Tronçon à vérifier absent.");LocalDate.parse(m.f("day"));check(!m.f("author").isBlank()&&!m.f("source").isBlank(),"Identifiez le vérificateur et sa preuve.");}
            case FINAL->{Record pv=parent(s,m,PlanWorkshop.MINUTES);check(role==Role.PC01&&pv.id.equals(PlanWorkshop.last(history,PlanWorkshop.MINUTES,"").id),"Décision du secrétariat général requise.");check(!pv.f("routeB").isBlank()&&pv.f("routeB").equals(m.f("routeB")),"Le trajet doit correspondre au PV.");for(String c:List.of("3","8")){Record e=linked(history,PROOF,pv.id,c);check(e!=null&&"Confirmé".equals(e.f("result"))&&m.f("proof"+c).equals(e.id),"Preuve favorable attendue de "+Portal.service(c).shortName());}check(!m.f("fallback").isBlank(),"Précisez le repli.");}
            case DISTRIBUTE->{check(role==Role.PC01,"Diffusion réservée au secrétariat général.");}
            case RUN->{check(role==Role.PC01,"Le secrétariat général lance l’exercice.");post(code);}
            case GAP->{parent(s,m,RUN);post(code);check(role==Role.PC01||role==post(code),"Service non concerné.");check(!m.f("target").isBlank(),"Indiquez le paragraphe, l’objet ou la ressource à réviser.");}
            default->throw new IllegalArgumentException("Type de contribution inconnu.");
        }
    }
    static Role post(String code){int n;try{n=Integer.parseInt(code);}catch(Exception e){throw new IllegalArgumentException("Module inconnu.");}
        check(n>=1&&n<=13,"Module inconnu.");return Role.valueOf(TichyPlan.baseMeasure(TichyPlan.REFERENCE,n).f("post"));}
    static Record parent(State s,Record r,String type){Record base=s.get(r.f("parent"));check(base!=null&&base.f("workType").equals(type)&&base.f("workPlan").equals(r.f("workPlan")),"Pièce source absente de cette version.");return base;}
    static Record linked(List<Record> history,String type,String id,String code){Record result=null;for(Record r:history)if(r.f("workType").equals(type)&&r.f("parent").equals(id)&&(code.isEmpty()||r.f("module").equals(code)))result=r;return result;}
    static List<String> gaps(State s,Record plan){
        List<String> out=new ArrayList<>();List<Record> h=PlanWorkshop.history(s,plan);
        for(Record request:h)if(request.f("workType").equals(SUPPORT)){Record response=linked(h,ACCEPT,request.id,"");if(response==null||!"Accepté".equals(response.f("result")))out.add("Accord attendu · "+Portal.service(request.f("provider")).shortName()+" · "+request.detail);}
        Record pv=PlanWorkshop.last(h,PlanWorkshop.MINUTES,"");
        if(pv!=null&&!pv.f("routeB").isBlank()){
            for(String c:List.of("3","8")){Record proof=linked(h,PROOF,pv.id,c);if(proof==null||!"Confirmé".equals(proof.f("result")))out.add("Confirmer le trajet B · "+Portal.service(c).shortName()+" · "+pv.f("routeB"));}
            Record result=linked(h,FINAL,pv.id,"");
            if(result==null)out.add("Secrétariat général · arrêter le trajet et le repli après les deux contrôles.");
            else for(String c:List.of("3","8")){Record proof=linked(h,PROOF,pv.id,c);if(proof!=null&&!proof.id.equals(result.f("proof"+c)))out.add("Revoir la décision après la nouvelle preuve de "+Portal.service(c).shortName());}
        }
        if("2".equals(plan.f("workflow"))){Map<String,String> allocated=new HashMap<>();
            for(Record m:PlanWorkshop.modules(s,plan)){Record f=PlanWorkshop.last(h,PlanWorkshop.SHEET,m.f("code"));if(f==null)continue;
                String team=f.f("team").strip().toLowerCase(Locale.ROOT);if(!team.isEmpty()){String previous=allocated.putIfAbsent(team,m.title);
                    if(previous!=null)out.add("Équipe déclarée deux fois · "+f.f("team")+" · "+previous+" et "+m.title);}
                for(int i=0;i<3;i++)if(!f.f("lead"+i).isBlank()&&f.f("lead"+i).strip().equalsIgnoreCase(f.f("deputy"+i).strip()))
                    out.add(m.title+" · distinguer le titulaire du suppléant en phase "+TichyPlan.PHASES.get(i));}}
        return out;
    }
    static String evidenceText(Record r){StringBuilder t=new StringBuilder(r.f("workType")+" · "+r.id+"\n"+r.detail);
        for(String k:List.of("routeA","routeB","source","day","author","result","fallback","proof3","proof8","parent","target","quantity","place","due","reason","expected"))
            if(!r.f(k).isBlank())t.append("\n").append(switch(k){case "routeA"->"Tronçon initial";case "routeB"->"Tronçon alternatif";case "source"->"Source";case "day"->"Date";case "author"->"Vérificateur";case "result"->"Résultat";case "fallback"->"Repli";case "parent"->"Pièce liée";case "target"->"Objet concerné";case "quantity"->"Quantité";case "place"->"Lieu";case "due"->"Échéance";case "reason"->"Motif";case "expected"->"Preuve attendue";default->"Preuve "+k.substring(5);}).append(" · ").append(r.f(k));return t.toString();}
}
