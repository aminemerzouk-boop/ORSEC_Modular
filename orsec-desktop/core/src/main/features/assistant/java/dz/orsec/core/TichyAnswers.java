package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

final class TichyAnswers {
    private TichyAnswers(){}
    static String ask(State s,Role role,Record plan,String phase,Record run,String question){
        String q=Normalizer.normalize(question,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replace('’','\'').trim();
        if(q.isBlank())return "Posez une question sur le plan, les équipes, les moyens ou l’exercice sélectionné.";
        if(q.matches("(bonjour|salut|hello|hi|bonsoir)[ !?.]*"))
            return "Bonjour. Je peux expliquer le plan ORSEC de Tichy et comparer les équipes, les moyens et les places disponibles. Sélectionnez un exercice pour les questions sur sa situation.";
        if(q.contains("que peux")||q.contains("what can")||q.contains("aide"))
            return "Vous pouvez demander « Qu’est-ce que le plan ORSEC ? », « Qui dirige le PCO ? », « Pourquoi manque-t-il des places ? », « Quelles équipes sont disponibles ? » ou « Quels moyens pour les travaux publics ? ».";
        boolean places=q.matches(".*(place|heberg|abri|centre|shelter|capacity|capacite|victime|victim|personne).*");
        boolean teams=q.matches(".*(equipe|team|effectif).*");
        if((q.contains("combien")||q.contains("disponib")||q.contains("manqu")||q.contains("pourquoi")||q.contains("how many")
            ||q.contains("capacity")||q.contains("victim"))&&places){
            if(run==null)return "Choisissez un exercice dans Simulation avant d’interroger ses victimes ou ses capacités.";
            TichyExercise.Summary result=TichyExercise.simulate(s,run);
            long cases=s.byKind("PATIENT").stream().filter(r->TichyPlan.scope(r).equals(run.id)).count();
            return run.title+" · T+"+run.number+" min\n"+cases+" dossiers anonymisés enregistrés.\n"
                +result.demand()+" personnes restent à héberger pour "+result.capacity()+" places vérifiées.\n"
                +"Écart = max(0, "+result.demand()+" − "+result.capacity()+") = "+result.gap()+" places.\n"
                +"Santé : "+result.medicalNeed()+" orientations pour "+result.medical()+" places d’admission.\n\n"
                +TichyExercise.join(result.centres())+"\n\n"+TichyExercise.join(result.alternatives())
                +"\nSource · Dossiers et incidents de l’exercice sélectionné, révision "+s.revision+".";
        }
        if(teams&&(q.contains("disponib")||q.contains("available")||q.contains("combien"))){
            String scope=run==null?"":run.id;
            List<Record> all=s.byKind("TEAM").stream().filter(r->TichyPlan.scope(r).equals(scope))
                .filter(r->role==Role.PC01||r.owner.equals(role.name())).toList();
            List<Record> free=all.stream().filter(r->TichyInventory.verified(r)&&!r.status.equals("INDISPONIBLE")
                &&!Catalog.teamBusy(s,r.id,"")&&!TichyExercise.fails(s,r,"TP","Équipe sans réponse")).toList();
            return free.size()+" équipes vérifiées et libres sur "+all.size()+" dans le périmètre consulté.\n"
                +free.stream().limit(16).map(r->"• "+r.title+" · "+r.f("specialty")+" · "+r.number+" personnes").collect(Collectors.joining("\n"))
                +"\nSource · Registre des équipes et réservations des missions, révision "+s.revision+".";
        }
        if(q.contains("ressource")||q.contains("materiel")||q.contains("moyen")||q.contains("equipment")||q.contains("pump")){
            List<Record> measures=TichyPlan.measures(s,plan);
            Record chosen=null;
            for(Record m:measures){
                String title=Normalizer.normalize(m.title,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
                if(q.contains("travaux")&&m.intField("code")==8||q.contains("sante")&&m.intField("code")==3
                    ||q.contains("transport")&&m.intField("code")==12||q.contains("secours")&&m.intField("code")==1
                    ||q.contains("heberg")&&m.intField("code")==7||q.contains(title)){chosen=m;break;}
            }
            if(chosen==null)return "Précisez la mesure, par exemple « Quels moyens pour les travaux publics ? ». Vous pouvez aussi sélectionner une mission dans Missions et moyens pour tenir compte de ses réservations.";
            return TichyExercise.recommend(s,chosen,phase,null,run).report()+"\nSource · Plan sélectionné, registre et gabarit pédagogique dans les exercices.";
        }
        if(q.contains("plusieur")&&teams||q.contains("une equipe")||q.contains("responsable des victimes"))
            return "Une mission peut mobiliser plusieurs équipes. Dans la mission, l’onglet Répartition par équipe permet d’affecter chaque cas à une équipe de cette mission. L’affectation est suivie séparément dans le circuit santé ou hébergement. Source · Missions et affectations enregistrées.";
        if(q.contains("qu'est")&&q.contains("orsec")||q.contains("signifie orsec")||q.contains("what is orsec"))
            return "ORSEC signifie organisation des secours. Le plan communal précise les mesures d’intervention, les organismes, le commandement, les moyens et les procédures selon la catastrophe et la phase. Tichy prévoit 13 mesures initiales dans ce prototype. Source · Plan de Tichy, fiches 02 à 09.";
        if(q.contains("difference")&&q.contains("pcf")&&q.contains("pco"))
            return "Le PCF coordonne la réponse communale sous la direction du président de l’APC ou de son représentant. En urgence, le PCO organise les interventions sur le terrain sous la conduite de la Protection civile et rend compte au PCF. Source · Fiche 06.";
        if(q.contains("valider")||q.contains("validation")||q.contains("approuver"))
            return "Sur PC01, ouvrez Gestion du plan ORSEC → Validation. Complétez les responsables, suppléants et contacts par phase. Préparez la version, exportez le dossier Word puis consignez les visas reçus de l’APC et de la daïra. Source · Circuit du prototype, fiche 10 et rapport de visite.";
        if(q.contains("carte")||q.contains("map")||q.contains("satellite"))
            return "Carte SIG et Atlas Tichy utilisent la carte fournie avec Plan/Satellite, recherche et sélection des routes. Le satellite nécessite les tuiles en ligne ou leur cache local. Les scans de la fiche 01 restent consultables dans l’atlas. Source · Cartes et métadonnées intégrées.";
        return TichyKnowledge.find(s,plan,role,phase,question);
    }
}
