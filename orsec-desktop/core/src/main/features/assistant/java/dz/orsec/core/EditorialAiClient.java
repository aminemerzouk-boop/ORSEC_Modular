package dz.orsec.core;

import com.google.gson.*;
import dz.orsec.assistant.rag.RagConfig;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** Local Ollama editorial client. It never calls the documentary /api/ask route. */
final class EditorialAiClient {
    private static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
    private final RagConfig config;
    private final HttpClient http;

    record Proposal(String text,List<EditorialWorkspaceStore.Evidence> evidence,List<String> missingInformation,
                    String uncertainty,String model,String method) {
        Proposal {evidence=List.copyOf(evidence);missingInformation=List.copyOf(missingInformation);}
    }

    EditorialAiClient(){this(RagConfig.load());}
    EditorialAiClient(RagConfig config){
        this.config=Objects.requireNonNull(config);
        http=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(config.connectTimeout()).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    CompletableFuture<EditorialWorkspaceStore.Analysis> analyze(JsonObject snapshot,int planVersion){
        if(snapshot==null)return CompletableFuture.failedFuture(new IllegalArgumentException("Contexte du plan manquant."));
        String text=EditorialPlanContext.json(snapshot);
        if(text.getBytes(StandardCharsets.UTF_8).length>EditorialPlanContext.MAX_CONTEXT_BYTES)
            return CompletableFuture.failedFuture(new IllegalArgumentException("Le contexte dépasse la limite locale de 160 Kio."));
        JsonObject body=new JsonObject();body.add("snapshot",snapshot.deepCopy());
        return send("/api/editorial/analyze",body).thenApply(root->{
            requireMethod(root,"analysis_method");
            EditorialWorkspaceStore.Analysis result=new EditorialWorkspaceStore.Analysis();
            result.id=UUID.randomUUID().toString();result.snapshotDigest=EditorialPlanContext.digest(snapshot);
            result.planVersion=planVersion;result.analyzedAtEpochMillis=System.currentTimeMillis();
            result.model=requiredString(root,"model",120);result.method=requiredString(root,"analysis_method",80);
            result.status=requiredString(root,"review_status",80);result.summary=requiredString(root,"summary",1200);
            Map<String,JsonObject> locationMap=objectIndex(snapshot.getAsJsonArray("locations"),"ref");
            Map<String,JsonObject> facts=objectIndex(snapshot.getAsJsonArray("facts"),"ref");
            JsonArray findings=array(root,"findings"),missing=array(root,"missing_information");
            if(findings.size()+missing.size()>80)throw invalid();
            for(JsonElement item:findings){
                if(!item.isJsonObject())throw invalid();
                result.findings.add(parseFinding(item.getAsJsonObject(),locationMap,facts,false));
            }
            for(JsonElement item:missing){
                if(!item.isJsonObject())throw invalid();JsonObject value=item.getAsJsonObject();
                String ref=requiredString(value,"location_ref",240);JsonObject location=locationMap.get(ref);
                if(location==null)throw invalid();
                EditorialWorkspaceStore.Finding finding=new EditorialWorkspaceStore.Finding();
                String question=requiredString(value,"question",600);
                finding.id=Domain.digest(result.snapshotDigest+"|missing|"+ref+"|"+question).substring(0,24);
                finding.category="completeness";finding.severity="medium";finding.locationRef=ref;
                setLocation(finding,location);finding.issue="Information à confirmer · "+question;
                finding.suggestion="Demander la donnée au responsable compétent; ne pas compléter par supposition.";
                finding.uncertainty="Information signalée comme manquante par le modèle local; vérification humaine requise.";
                finding.confidence=.5;finding.missingInformation=true;
                finding.evidence=new ArrayList<>(parseEvidence(array(value,"evidence_refs"),facts));result.findings.add(finding);
            }
            return result;
        });
    }

    CompletableFuture<Proposal> suggest(JsonObject snapshot,String locationRef,String request){
        if(snapshot==null)return CompletableFuture.failedFuture(new IllegalArgumentException("Contexte du plan manquant."));
        if(locationRef==null||EditorialPlanContext.location(snapshot,locationRef)==null)
            return CompletableFuture.failedFuture(new IllegalArgumentException("La section cible n’appartient pas à ce plan."));
        if(request==null||request.isBlank()||request.codePointCount(0,request.length())>1200)
            return CompletableFuture.failedFuture(new IllegalArgumentException("Décrivez une demande de 1 à 1200 caractères."));
        String encoded=EditorialPlanContext.json(snapshot);
        if(encoded.getBytes(StandardCharsets.UTF_8).length>EditorialPlanContext.MAX_CONTEXT_BYTES)
            return CompletableFuture.failedFuture(new IllegalArgumentException("Le contexte dépasse la limite locale de 160 Kio."));
        JsonObject body=new JsonObject();body.add("snapshot",snapshot.deepCopy());body.addProperty("location_ref",locationRef);body.addProperty("request",request.strip());
        return send("/api/editorial/suggest",body).thenApply(root->{
            requireMethod(root,"generation_method");
            String text=requiredString(root,"proposal",6000);
            List<EditorialWorkspaceStore.Evidence> evidence=parseEvidence(array(root,"evidence_refs"),
                objectIndex(snapshot.getAsJsonArray("facts"),"ref"));
            List<String> missing=new ArrayList<>();for(JsonElement value:array(root,"missing_information")){
                if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString())throw invalid();
                missing.add(bounded(value.getAsString(),400));
            }
            return new Proposal(text,evidence,missing,requiredString(root,"uncertainty",800),
                requiredString(root,"model",120),requiredString(root,"generation_method",80));
        });
    }

    private CompletableFuture<JsonObject> send(String path,JsonObject body){
        HttpRequest request=HttpRequest.newBuilder(config.baseUri().resolve(path)).timeout(config.requestTimeout())
            .header("Accept","application/json").header("Content-Type","application/json; charset=UTF-8")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(),StandardCharsets.UTF_8)).build();
        CompletableFuture<HttpResponse<String>> transport=http.sendAsync(request,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        CompletableFuture<JsonObject> result=transport.thenApply(response->{
            if(response.statusCode()!=200)throw apiError(response.statusCode(),response.body());
            if(response.body().length()>1_048_576)throw invalid();
            try{JsonElement parsed=JsonParser.parseString(response.body());if(!parsed.isJsonObject())throw invalid();return parsed.getAsJsonObject();}
            catch(RuntimeException error){if(error instanceof EditorialAiException)throw error;throw invalid();}
        });
        result.whenComplete((value,error)->{if(result.isCancelled())transport.cancel(true);});
        return result;
    }

    private static void requireMethod(JsonObject root,String key){
        if(!"unverified".equals(requiredString(root,"review_status",80)))throw invalid();
        String method=requiredString(root,key,80);if(!method.equals("local_model_no_rag"))throw invalid();
    }
    private static EditorialWorkspaceStore.Finding parseFinding(JsonObject value,Map<String,JsonObject> locations,
                                                                 Map<String,JsonObject> facts,boolean missing){
        EditorialWorkspaceStore.Finding finding=new EditorialWorkspaceStore.Finding();
        finding.category=requiredString(value,"category",40);finding.severity=requiredString(value,"severity",20);
        finding.locationRef=requiredString(value,"location_ref",240);JsonObject location=locations.get(finding.locationRef);
        if(location==null)throw invalid();setLocation(finding,location);
        finding.issue=requiredString(value,"issue",900);finding.suggestion=requiredString(value,"correction",1200);
        finding.uncertainty=requiredString(value,"uncertainty",600);finding.missingInformation=missing;
        JsonElement confidence=value.get("confidence");
        if(confidence==null||!confidence.isJsonPrimitive()||!confidence.getAsJsonPrimitive().isNumber())throw invalid();
        finding.confidence=confidence.getAsDouble();if(!Double.isFinite(finding.confidence)||finding.confidence<0||finding.confidence>1)throw invalid();
        finding.evidence=new ArrayList<>(parseEvidence(array(value,"evidence_refs"),facts));
        finding.id=Domain.digest(finding.locationRef+"|"+finding.category+"|"+finding.issue+"|"+finding.evidence.stream().map(e->e.ref).toList()).substring(0,24);
        return finding;
    }
    private static void setLocation(EditorialWorkspaceStore.Finding finding,JsonObject location){
        finding.locationLabel=requiredString(location,"label",400);finding.moduleId=optionalString(location,"moduleId",120);
        finding.moduleTitle=optionalString(location,"moduleTitle",200);finding.sectionId=optionalString(location,"sectionId",80);
        finding.fieldKey=optionalString(location,"fieldKey",240);finding.editableLocation=finding.locationRef.contains(".editorial.");
    }
    private static List<EditorialWorkspaceStore.Evidence> parseEvidence(JsonArray refs,Map<String,JsonObject> facts){
        if(refs.size()>12)throw invalid();List<EditorialWorkspaceStore.Evidence> result=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(JsonElement item:refs){
            if(!item.isJsonPrimitive()||!item.getAsJsonPrimitive().isString())throw invalid();
            String ref=item.getAsString();JsonObject fact=facts.get(ref);if(fact==null||!seen.add(ref))throw invalid();
            result.add(new EditorialWorkspaceStore.Evidence(ref,optionalString(fact,"label",400),optionalString(fact,"value",1600)));
        }
        return List.copyOf(result);
    }
    private static Map<String,JsonObject> objectIndex(JsonArray array,String key){
        Map<String,JsonObject> result=new HashMap<>();for(JsonElement item:array){
            if(!item.isJsonObject())throw invalid();JsonObject object=item.getAsJsonObject();String ref=requiredString(object,key,240);
            if(result.putIfAbsent(ref,object)!=null)throw invalid();
        }return result;
    }
    private static JsonArray array(JsonObject object,String key){
        JsonElement value=object.get(key);if(value==null||!value.isJsonArray())throw invalid();return value.getAsJsonArray();
    }
    private static String requiredString(JsonObject object,String key,int max){
        String value=optionalString(object,key,max);if(value.isBlank())throw invalid();return value;
    }
    private static String optionalString(JsonObject object,String key,int max){
        JsonElement value=object.get(key);if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString())throw invalid();
        String text=value.getAsString();if(text.length()>max)throw invalid();return text;
    }
    private static RuntimeException apiError(int status,String body){
        String detail="";
        try{JsonElement value=JsonParser.parseString(body);if(value.isJsonObject()&&value.getAsJsonObject().get("detail").isJsonPrimitive())
            detail=value.getAsJsonObject().get("detail").getAsString();}catch(RuntimeException ignored){}
        if(detail.length()>240)detail=detail.substring(0,240)+"…";
        return new EditorialAiException(switch(status){
            case 422->"Le service local a refusé le contexte ou la section cible. "+detail;
            case 413->"Le contexte du plan dépasse la limite du service local. "+detail;
            case 502->"Le modèle local a renvoyé un résultat invalide; aucun constat n’a été enregistré. "+detail;
            case 503->"Modèle IA local indisponible; le plan et les autres fonctions restent inchangés. "+detail;
            default->"Erreur du service IA local (HTTP "+status+"). "+detail;
        });
    }
    private static EditorialAiException invalid(){return new EditorialAiException("Réponse IA éditoriale invalide ou non rattachée au plan transmis.");}
    private static String bounded(String value,int max){return value.length()<=max?value:value.substring(0,max);}

    static final class EditorialAiException extends RuntimeException {
        EditorialAiException(String message){super(message);}
    }
}
