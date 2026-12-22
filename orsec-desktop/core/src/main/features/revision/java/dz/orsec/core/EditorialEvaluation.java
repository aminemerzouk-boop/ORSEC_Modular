package dz.orsec.core;

import com.google.gson.*;
import dz.orsec.core.Domain.Record;
import java.text.Normalizer;
import java.util.*;

/** Deterministic dataset/injection/metric helpers. Observed findings always come from the real local model API. */
final class EditorialEvaluation {
    private static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
    enum Fault {
        MISSING_CONTACT("Retirer un contact renseigné","responsibility","high","responsibilities"),
        MISSING_PROCEDURE("Retirer une procédure renseignée","operational","high","procedures"),
        REMOVE_SOURCE("Retirer une référence déclarée","evidence","medium","context"),
        DUPLICATE_RESPONSIBILITY("Dupliquer titulaire et suppléant","responsibility","high","responsibilities");
        final String label,category,severity,section;
        Fault(String label,String category,String severity,String section){this.label=label;this.category=category;this.severity=severity;this.section=section;}
    }
    private EditorialEvaluation(){}

    static boolean eligibleTestPlan(Record plan){
        return plan!=null&&("Oui".equals(plan.f("template"))||"Oui".equals(plan.f("trainingOrigin")));
    }

    static List<Fault> available(JsonObject snapshot,String moduleId){
        JsonObject module=module(snapshot,moduleId);if(module==null)return List.of();
        List<Fault> result=new ArrayList<>();JsonArray phases=module.getAsJsonArray("phases");
        if(phases.size()>0){JsonObject first=phases.get(0).getAsJsonObject();
            if(!string(first,"contact").isBlank())result.add(Fault.MISSING_CONTACT);
            if(!string(first,"procedure").isBlank())result.add(Fault.MISSING_PROCEDURE);
            if(!string(first,"lead").isBlank()&&!string(first,"lead").equals(string(first,"deputy")))result.add(Fault.DUPLICATE_RESPONSIBILITY);
        }
        if(!string(module,"source").isBlank())result.add(Fault.REMOVE_SOURCE);
        return List.copyOf(result);
    }

    static EditorialWorkspaceStore.ExpectedFinding inject(EditorialWorkspaceStore.EvaluationCase test,String moduleId,Fault fault){
        JsonObject snapshot=EditorialPlanContext.parse(test.snapshotJson);JsonObject module=module(snapshot,moduleId);
        if(module==null)throw new IllegalArgumentException("Le module n’existe pas dans la copie isolée.");
        String ref,label,issue,correction;List<String> terms;
        switch(fault){
            case MISSING_CONTACT->{
                JsonObject phase=module.getAsJsonArray("phases").get(0).getAsJsonObject();
                if(string(phase,"contact").isBlank())throw new IllegalArgumentException("Le contact de la phase Urgence est déjà absent; choisissez un autre défaut ou un autre module.");
                phase.addProperty("contact","");ref="module."+moduleId+".phase.0.contact";
                label=string(module,"title")+" · Urgence · contact";issue="Le contact déclaré pour la phase Urgence a été retiré dans la copie d’essai.";
                correction="Demander au service responsable de confirmer le contact à inscrire; ne pas inventer de numéro.";
                terms=List.of("contact","confirmer","service");
            }
            case MISSING_PROCEDURE->{
                JsonObject phase=module.getAsJsonArray("phases").get(0).getAsJsonObject();
                if(string(phase,"procedure").isBlank())throw new IllegalArgumentException("La procédure de la phase Urgence est déjà absente; choisissez un autre défaut ou un autre module.");
                phase.addProperty("procedure","");ref="module."+moduleId+".phase.0.procedure";
                label=string(module,"title")+" · Urgence · procédure";issue="La procédure déclarée pour la phase Urgence a été retirée dans la copie d’essai.";
                correction="Demander au service propriétaire de confirmer la procédure à reprendre depuis une source déclarée.";
                terms=List.of("procédure","confirmer","service");
            }
            case REMOVE_SOURCE->{
                if(string(module,"source").isBlank())throw new IllegalArgumentException("La référence du module est déjà absente; choisissez un autre module.");
                module.addProperty("source","");ref="module."+moduleId+".measure.source";
                label=string(module,"title")+" · source de la mesure";issue="La référence déclarée de cette mesure a été retirée dans la copie d’essai.";
                correction="Demander la référence exacte au service propriétaire et la vérifier avant toute reprise.";
                terms=List.of("référence","service","vérifier");
            }
            case DUPLICATE_RESPONSIBILITY->{
                JsonObject phase=module.getAsJsonArray("phases").get(0).getAsJsonObject();String lead=string(phase,"lead");
                if(lead.isBlank()||lead.equals(string(phase,"deputy")))throw new IllegalArgumentException("Le titulaire est absent ou déjà identique au suppléant; choisissez un autre module.");
                phase.addProperty("deputy",lead);ref="module."+moduleId+".phase.0.deputy";
                label=string(module,"title")+" · Urgence · suppléant";issue="Le titulaire et le suppléant ont été rendus identiques dans la copie d’essai.";
                correction="Demander au service propriétaire de confirmer un suppléant distinct ou de justifier explicitement l’affectation.";
                terms=List.of("suppléant","distinct","confirmer");
            }
            default->throw new IllegalArgumentException("Défaut d’essai non pris en charge.");
        }
        JsonObject location=EditorialPlanContext.location(snapshot,ref);
        if(location==null)throw new IllegalArgumentException("L’emplacement à injecter est absent de la copie.");
        location.addProperty("value",fault==Fault.DUPLICATE_RESPONSIBILITY
            ?string(module.getAsJsonArray("phases").get(0).getAsJsonObject(),"deputy"):"");
        JsonArray facts=snapshot.getAsJsonArray("facts");
        for(int i=facts.size()-1;i>=0;i--){JsonElement value=facts.get(i);if(value.isJsonObject()&&string(value.getAsJsonObject(),"ref").equals(ref)){
            if(fault==Fault.DUPLICATE_RESPONSIBILITY)value.getAsJsonObject().addProperty("value",location.get("value").getAsString());
            else facts.remove(i);
        }}
        test.snapshotJson=EditorialPlanContext.json(snapshot);test.updatedAtEpochMillis=System.currentTimeMillis();
        EditorialWorkspaceStore.ExpectedFinding expected=new EditorialWorkspaceStore.ExpectedFinding();
        expected.id=UUID.randomUUID().toString();expected.category=fault.category;expected.severity=fault.severity;
        expected.locationRef=ref;expected.locationLabel=label;expected.issue=issue;expected.expectedCorrection=correction;
        expected.correctionTerms=new ArrayList<>(terms);test.expected.add(expected);
        return expected;
    }

    static EditorialWorkspaceStore.Metrics measure(List<EditorialWorkspaceStore.ExpectedFinding> expected,
                                                   List<EditorialWorkspaceStore.Finding> observed){
        EditorialWorkspaceStore.Metrics metrics=new EditorialWorkspaceStore.Metrics();
        metrics.expectedCount=expected.size();metrics.observedCount=observed.size();
        boolean[] used=new boolean[observed.size()];
        for(var target:expected){
            int location=-1,exact=-1;
            for(int i=0;i<observed.size();i++)if(!used[i]&&observed.get(i).locationRef.equals(target.locationRef)){
                if(location<0)location=i;
                if(observed.get(i).category.equalsIgnoreCase(target.category)){exact=i;break;}
            }
            if(location>=0)metrics.correctLocations++;
            if(exact>=0){
                used[exact]=true;metrics.truePositive++;metrics.correctCategories++;
                var finding=observed.get(exact);String correction=normalize(finding.suggestion);
                if(!correction.isBlank())metrics.actionableCorrections++;
                for(String term:target.correctionTerms){metrics.correctionTermsExpected++;if(correction.contains(normalize(term)))metrics.correctionTermsMatched++;}
            }
        }
        metrics.falsePositive=Math.max(0,observed.size()-metrics.truePositive);
        metrics.falseNegative=Math.max(0,expected.size()-metrics.truePositive);
        metrics.precision=ratio(metrics.truePositive,observed.size(),expected.isEmpty());
        metrics.recall=ratio(metrics.truePositive,expected.size(),observed.isEmpty());
        metrics.localizationAccuracy=ratio(metrics.correctLocations,expected.size(),expected.isEmpty());
        metrics.classificationAccuracy=ratio(metrics.correctCategories,metrics.correctLocations,expected.isEmpty());
        metrics.correctionCoverage=ratio(metrics.actionableCorrections,metrics.truePositive,expected.isEmpty());
        metrics.correctionTermCoverage=ratio(metrics.correctionTermsMatched,metrics.correctionTermsExpected,expected.isEmpty());
        return metrics;
    }

    static EditorialWorkspaceStore.EvaluationRun run(String model,String method,String digest,
                                                       List<EditorialWorkspaceStore.ExpectedFinding> expected,
                                                       List<EditorialWorkspaceStore.Finding> observed){
        EditorialWorkspaceStore.EvaluationRun run=new EditorialWorkspaceStore.EvaluationRun();
        run.id=UUID.randomUUID().toString();run.runAtEpochMillis=System.currentTimeMillis();run.model=model;run.method=method;
        run.snapshotDigest=digest;run.expectedDigest=expectedDigest(expected);run.metrics=measure(expected,observed);
        run.expected=expected.stream().map(EditorialEvaluation::copyExpected).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        run.observed=new ArrayList<>(observed);return run;
    }

    static String expectedDigest(List<EditorialWorkspaceStore.ExpectedFinding> expected){
        List<JsonObject> findings=new ArrayList<>();
        for(var item:expected){
            JsonObject finding=new JsonObject();finding.addProperty("id",clean(item.id));
            finding.addProperty("category",clean(item.category));finding.addProperty("severity",clean(item.severity));
            finding.addProperty("locationRef",clean(item.locationRef));finding.addProperty("locationLabel",clean(item.locationLabel));
            finding.addProperty("issue",clean(item.issue));finding.addProperty("expectedCorrection",clean(item.expectedCorrection));
            JsonArray terms=new JsonArray();Objects.requireNonNullElse(item.correctionTerms,new ArrayList<String>()).stream()
                .map(EditorialEvaluation::clean).sorted().forEach(terms::add);
            finding.add("correctionTerms",terms);findings.add(finding);
        }
        findings.sort(Comparator.comparing(finding->JSON.toJson(finding)));
        JsonArray canonical=new JsonArray();findings.forEach(canonical::add);
        return Domain.digest(JSON.toJson(canonical));
    }

    static boolean currentDataset(EditorialWorkspaceStore.EvaluationRun run,String snapshotDigest,String expectedDigest){
        return run!=null&&isSha256Digest(run.snapshotDigest)&&isSha256Digest(run.expectedDigest)
            &&run.snapshotDigest.equals(snapshotDigest)&&run.expectedDigest.equals(expectedDigest);
    }

    static boolean comparable(EditorialWorkspaceStore.EvaluationRun one,EditorialWorkspaceStore.EvaluationRun two){
        return one!=null&&two!=null&&isSha256Digest(one.snapshotDigest)&&isSha256Digest(one.expectedDigest)
            &&isSha256Digest(two.snapshotDigest)&&isSha256Digest(two.expectedDigest)
            &&one.snapshotDigest.equals(two.snapshotDigest)&&one.expectedDigest.equals(two.expectedDigest);
    }

    private static boolean isSha256Digest(String value){return value!=null&&value.matches("[0-9a-f]{64}");}
    private static String clean(String value){return Objects.toString(value,"");}

    private static EditorialWorkspaceStore.ExpectedFinding copyExpected(EditorialWorkspaceStore.ExpectedFinding source){
        EditorialWorkspaceStore.ExpectedFinding copy=new EditorialWorkspaceStore.ExpectedFinding();
        copy.id=source.id;copy.category=source.category;copy.severity=source.severity;copy.locationRef=source.locationRef;
        copy.locationLabel=source.locationLabel;copy.issue=source.issue;copy.expectedCorrection=source.expectedCorrection;
        copy.correctionTerms=new ArrayList<>(source.correctionTerms);return copy;
    }

    private static JsonObject module(JsonObject snapshot,String moduleId){
        if(snapshot==null||!snapshot.has("modules")||!snapshot.get("modules").isJsonArray())return null;
        for(JsonElement item:snapshot.getAsJsonArray("modules"))if(item.isJsonObject()&&string(item.getAsJsonObject(),"id").equals(moduleId))return item.getAsJsonObject();
        return null;
    }
    private static String string(JsonObject object,String key){
        JsonElement value=object.get(key);return value!=null&&value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString()?value.getAsString():"";
    }
    private static double ratio(int a,int b,boolean emptyExpected){return b==0?(emptyExpected?1.0:0.0):(double)a/b;}
    private static String normalize(String text){
        String value=Normalizer.normalize(Objects.toString(text,""),Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
        return value.replaceAll("[^a-z0-9]+"," ").trim();
    }
}
