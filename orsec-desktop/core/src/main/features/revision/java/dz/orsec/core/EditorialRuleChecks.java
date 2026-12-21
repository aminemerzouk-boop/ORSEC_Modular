package dz.orsec.core;

import com.google.gson.*;
import java.text.Normalizer;
import java.util.*;

/** Additional reproducible checks that report only literal, reviewable observations. */
final class EditorialRuleChecks {
    private static final Set<String> PLACEHOLDERS=Set.of("[a confirmer]","[a confirmer par le service competent]",
        "a confirmer","a renseigner","a completer","information manquante","nom a definir","contact a definir");
    private EditorialRuleChecks(){}

    static List<EditorialWorkspaceStore.Finding> inspect(JsonObject snapshot){
        List<EditorialWorkspaceStore.Finding> findings=new ArrayList<>();
        JsonArray facts=snapshot.getAsJsonArray("facts");Map<String,JsonObject> factIndex=new HashMap<>();
        for(JsonElement item:facts)if(item.isJsonObject())factIndex.put(text(item.getAsJsonObject(),"ref"),item.getAsJsonObject());
        for(JsonElement item:snapshot.getAsJsonArray("modules")){
            if(!item.isJsonObject())continue;JsonObject module=item.getAsJsonObject();String id=text(module,"id"),title=text(module,"title");
            JsonArray phases=module.getAsJsonArray("phases");
            for(int i=0;i<phases.size();i++){
                JsonObject phase=phases.get(i).getAsJsonObject();String lead=text(phase,"lead"),deputy=text(phase,"deputy");
                if(!lead.isBlank()&&!deputy.isBlank()&&normalize(lead).equals(normalize(deputy))){
                    String location="module."+id+".phase."+i+".deputy";EditorialWorkspaceStore.Finding finding=new EditorialWorkspaceStore.Finding();
                    finding.id=Domain.digest(snapshot.getAsJsonObject("plan").get("id").getAsString()+"|same-assignment|"+location+"|"+normalize(lead)).substring(0,24);
                    finding.category="responsibility";finding.severity="medium";finding.locationRef=location;finding.locationLabel=title+" · "+text(phase,"phase")+" · suppléant";
                    finding.moduleId=id;finding.moduleTitle=title;finding.sectionId="responsibilities";finding.fieldKey="phase."+i+".deputy";
                    finding.issue="Le champ titulaire et le champ suppléant sont textuellement identiques.";
                    finding.suggestion="Faire confirmer cette affectation par le service propriétaire; ne pas déduire qu’elle est invalide ni inventer un autre titulaire.";
                    finding.uncertainty="Contrôle d’égalité textuelle uniquement. L’acceptabilité de cette organisation relève du service et des règles applicables.";
                    finding.confidence=1.0;finding.reviewState="RULE";
                    addEvidence(finding,factIndex,"module."+id+".phase."+i+".lead");addEvidence(finding,factIndex,location);findings.add(finding);
                }
            }
            JsonObject editorial=module.getAsJsonObject("editorial");if(editorial==null)continue;
            for(var entry:editorial.entrySet()){
                if(!entry.getValue().isJsonPrimitive()||!entry.getValue().getAsJsonPrimitive().isString())continue;
                String value=entry.getValue().getAsString();String normalized=normalize(value);
                String marker=PLACEHOLDERS.stream().filter(normalized::contains).findFirst().orElse("");if(marker.isBlank())continue;
                String section=entry.getKey(),location="module."+id+".editorial."+section;
                EditorialWorkspaceStore.Finding finding=new EditorialWorkspaceStore.Finding();
                finding.id=Domain.digest(snapshot.getAsJsonObject("plan").get("id").getAsString()+"|placeholder|"+location+"|"+normalized).substring(0,24);
                finding.category="completeness";finding.severity="low";finding.locationRef=location;
                finding.locationLabel=title+" · "+EditorialPlanContext.section(section).label();finding.moduleId=id;finding.moduleTitle=title;
                finding.sectionId=section;finding.fieldKey=EditorialPlanContext.fieldKey(section,id);finding.editableLocation=true;
                finding.issue="Le texte contient un marqueur explicite de donnée à confirmer ou à compléter.";
                finding.suggestion="Confirmer l’information avec la source ou le service concerné avant de conserver cette formulation.";
                finding.uncertainty="Détection lexicale déterministe; les marqueurs ont pu être cités à titre d’exemple.";
                finding.confidence=.95;finding.reviewState="RULE";addEvidence(finding,factIndex,location);findings.add(finding);
            }
        }
        return List.copyOf(findings);
    }
    private static void addEvidence(EditorialWorkspaceStore.Finding finding,Map<String,JsonObject> facts,String ref){
        JsonObject fact=facts.get(ref);if(fact==null)return;
        finding.evidence.add(new EditorialWorkspaceStore.Evidence(ref,text(fact,"label"),text(fact,"value")));
    }
    private static String text(JsonObject object,String key){JsonElement value=object.get(key);return value!=null&&value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString()?value.getAsString():"";}
    private static String normalize(String value){return Normalizer.normalize(Objects.toString(value,""),Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("\\s+"," ").trim();}
}
