package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.text.Normalizer;
import java.util.*;

final class TichyKnowledge {
    private record Note(String title,String reference,String content,String keywords) {}
    private static final List<Note> NOTES=List.of(
        new Note("Cartes thématiques","Fiche 01, pp. 16–28","Les planches couvrent topographie, administration, aménagement, sols, géologie, pluie, mouvements de terrain, inondations, aléas, feu, habitat et zonage sismique.","carte planche atlas topographie pluie flood"),
        new Note("Sélection des mesures","Fiche 02","La matrice du plan croise la nature de la catastrophe et trois phases : urgence, évaluation et contrôle, réhabilitation et/ou reconstruction.","mesure activation aléa phase choix recommandé disaster"),
        new Note("Responsabilités et suppléance","Fiches 03, 06 et 07","Les responsables et suppléants sont prévus par phase. Les noms et canaux se consultent dans une version du plan renseignée par le commandement.","responsable suppléant contact chef personne lead deputy responsible"),
        new Note("Préalerte et lancement","Fiches 04, 05 et 07","L’autorité communale met en préalerte les responsables de mesure. Chaque responsable vérifie ses moyens, mobilise les équipes et rend compte au commandement après la décision de lancement.","décision préalerte lancement levée déclenchement activate"),
        new Note("Poste fixe et poste opérationnel","Fiche 06","Le président de l’APC ou son représentant pilote depuis le PCF. En urgence, le chef de l’unité de Protection civile du secteur dirige le PCO, coordonne le terrain et rend compte au PCF.","pcf pco commandement poste communication command"),
        new Note("Base logistique","Fiches 04 et 07","La base logistique soutient l’intervention. Le plan décrit le rôle du responsable de base, du responsable du matériel et du responsable des effectifs.","base logistique ressources moyens équipement arrivée equipment"),
        new Note("Registre de mobilisation","Fiche 09 et rapport de visite, § 5","Les ressources humaines et matérielles sont structurées par mesure et phase. La visite indique que les quantités disponibles le jour de l’intervention peuvent être inférieures à l’inventaire.","inventaire matériel ressource quantité disponibilité pompe camion panne"),
        new Note("Approbation et actualisation","Fiche 10 et rapport de visite, § 3","Le plan est présenté à l’APC puis transmis au chef de daïra. La mairie indique un rythme de mise à jour de deux ans.","apc daïra approbation visa mise à jour version update"),
        new Note("Appels et présence","Rapport de visite, § 5.3–5.4","La commune signale des exercices avec du matériel manquant et un suivi par appels en cascade pour joindre les responsables et confirmer l’arrivée.","alerte cascade arrivée relance suppléant exercise alert"));

    static String find(State s,Record plan,Role role,String phase,String question) {
        List<Note> notes=new ArrayList<>(NOTES);
        int idx=TichyPlan.PHASES.indexOf(phase);
        for(Record m:TichyPlan.measures(s,plan)){
            String named=role==Role.PC01&&!m.f("lead"+idx).isBlank()?" Responsable : "+m.f("lead"+idx)+".":"";
            String needs=m.f("needs"+idx).isBlank()?"":" Moyens validés dans cette version : "+m.f("needs"+idx)+".";
            notes.add(new Note(m.title,m.f("source"),"Organisme : "+m.f("organisation")+". "+m.detail+named+needs,
                m.title+" "+m.f("organisation")+" mesure "+m.f("code")));
        }
        Set<String> terms=tokens(question);
        if(terms.isEmpty())return "Saisissez une question sur le plan de Tichy.";
        List<Note> matches=notes.stream().filter(n->score(n,terms)>0).sorted(Comparator.comparingInt((Note n)->score(n,terms)).reversed()).limit(3).toList();
        if(matches.isEmpty())return "Aucun extrait indexé ne répond à cette demande. Consultez la fiche concernée.";
        return "Plan consulté · "+plan.f("edition")+" · "+plan.status+" · "+phase+"\n\n"
            +String.join("\n\n",matches.stream().map(n->n.title+"\n"+n.content+"\nSource · "+n.reference).toList());
    }

    private static Set<String> tokens(String s) {
        Set<String> stop=Set.of("qui","que","quoi","quel","quelle","dans","pour","avec","est","sont","les","des","une",
            "du","de","la","le","sur","tichy","plan","comment","when","what","who","the","and","this","with","where","during");
        String clean=Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
        Set<String> result=new LinkedHashSet<>();
        for(String word:clean.split("[^a-z0-9]+")) if(word.length()>=3&&!stop.contains(word))
            result.add(word.endsWith("s")&&word.length()>=5?word.substring(0,word.length()-1):word);
        return result;
    }

    private static int score(Note note,Set<String> query){
        Set<String> important=tokens(note.title+" "+note.keywords);
        Set<String> content=tokens(note.content);
        int score=0;
        for(String term:query) score+=important.contains(term)?4:content.contains(term)?1:0;
        return score;
    }
}
