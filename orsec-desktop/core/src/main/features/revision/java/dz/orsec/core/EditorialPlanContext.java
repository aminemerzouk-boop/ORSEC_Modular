package dz.orsec.core;

import com.google.gson.*;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;
import java.nio.file.*;
import java.util.*;

/** Builds a source-addressable editorial view; AI clients enforce a separate aggregate request cap. */
final class EditorialPlanContext {
    private static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
    static final int MAX_CONTEXT_BYTES=160*1024;
    static final int MAX_OVERVIEW_CHARS=16_000;
    static final int MAX_STRUCTURED_BUNDLE_CHARS=15_000;
    static final List<Section> SECTIONS=List.of(
        new Section("overview","Présentation et finalité","editorial"),
        new Section("context","Contexte et périmètre","editorial_context"),
        new Section("responsibilities","Organisation et coordination","editorial_responsibilities"),
        new Section("resources","Moyens et prérequis","editorial_resources"),
        new Section("procedures","Déroulé et consignes","editorial_procedures"),
        new Section("followup","Vérification et retour d’expérience","editorial_followup")
    );

    record Section(String id,String label,String prefix) {}

    private EditorialPlanContext() {}

    static Section section(String id){return SECTIONS.stream().filter(s->s.id().equals(id)).findFirst().orElse(SECTIONS.get(0));}

    static String fieldKey(String sectionId,String module){
        Section selected=section(sectionId);
        return PlanWorkshop.moduleField(selected.id().equals("overview")?selected.prefix():"editorial_sections",module);
    }

    static String content(Record plan,String sectionId,String module){
        Section selected=section(sectionId);
        if(selected.id().equals("overview"))return PlanWorkshop.moduleFieldValue(plan,selected.prefix(),module);
        String packed=plan.f(fieldKey(sectionId,module));
        if(!packed.isBlank())try{
            JsonElement parsed=JsonParser.parseString(packed);
            if(parsed.isJsonObject()){
                JsonElement value=parsed.getAsJsonObject().get(sectionId);
                if(value!=null&&value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString())return value.getAsString();
            }
        }catch(RuntimeException ignored){}
        return plan.f(legacyFieldKey(selected,module));
    }

    static void putContent(Record plan,String sectionId,String module,String content){
        Map<String,String> values=new LinkedHashMap<>();for(Section selected:SECTIONS)values.put(selected.id(),content(plan,selected.id(),module));
        values.put(section(sectionId).id(),Objects.toString(content,""));putContents(plan,module,values);
    }

    static void putContents(Record plan,String module,Map<String,String> contents){
        String overview=Objects.toString(contents.get("overview"),"");
        if(overview.length()>MAX_OVERVIEW_CHARS)throw new IllegalArgumentException("La présentation dépasse la limite de 16 000 caractères du champ de plan.");
        int measure=ModuleCatalog.measureIndex(PlanWorkshop.moduleIdentity(module));
        String overviewKey=PlanWorkshop.moduleField("editorial",module);
        String bundleKey=PlanWorkshop.moduleField("editorial_sections",module);
        List<String> legacyKeys=SECTIONS.stream().filter(selected->!selected.id().equals("overview"))
            .map(selected->legacyFieldKey(selected,module)).toList();
        JsonObject bundle=new JsonObject();boolean any=false;
        for(Section selected:SECTIONS)if(!selected.id().equals("overview")){
            String value=Objects.toString(contents.get(selected.id()),"");bundle.addProperty(selected.id(),value);any|=!value.isBlank();
        }
        String serialized=JSON.toJson(bundle);
        if(serialized.length()>MAX_STRUCTURED_BUNDLE_CHARS)
            throw new IllegalArgumentException("Les sections structurées dépassent la limite locale de 15 000 caractères par module.");

        // Validate and serialize everything before mutating the record so a rejected save is atomic.
        if(overview.isBlank())plan.fields.remove(overviewKey);else plan.put(overviewKey,overview);
        if(measure>0)plan.fields.remove("editorial"+measure);
        if(any)plan.put(bundleKey,serialized);else plan.fields.remove(bundleKey);
        for(String legacyKey:legacyKeys)plan.fields.remove(legacyKey);
    }

    static boolean withinPlanFieldLimits(Map<String,String> contents){
        if(Objects.toString(contents.get("overview"),"").length()>MAX_OVERVIEW_CHARS)return false;
        return structuredBundleLength(contents)<=MAX_STRUCTURED_BUNDLE_CHARS;
    }

    static boolean canEditWithinPlanFieldLimits(Map<String,String> current,Map<String,String> candidate){
        if(withinPlanFieldLimits(candidate))return true;
        if(withinPlanFieldLimits(current))return false;
        int currentOverview=Objects.toString(current.get("overview"),"").length();
        int candidateOverview=Objects.toString(candidate.get("overview"),"").length();
        int currentBundle=structuredBundleLength(current),candidateBundle=structuredBundleLength(candidate);
        return candidateOverview<=currentOverview&&candidateBundle<=currentBundle
            &&(candidateOverview<currentOverview||candidateBundle<currentBundle);
    }

    static int structuredBundleLength(Map<String,String> contents){
        JsonObject bundle=new JsonObject();for(Section selected:SECTIONS)if(!selected.id().equals("overview"))
            bundle.addProperty(selected.id(),Objects.toString(contents.get(selected.id()),""));
        return JSON.toJson(bundle).length();
    }

    private static String legacyFieldKey(Section selected,String module){return PlanWorkshop.moduleField(selected.prefix(),module);}

    static JsonObject snapshot(State state,Record plan){
        Objects.requireNonNull(state);Objects.requireNonNull(plan);
        JsonObject root=new JsonObject();root.addProperty("schemaVersion",1);
        JsonObject planJson=new JsonObject();
        put(planJson,"id",plan.id);put(planJson,"version",plan.version);put(planJson,"status",plan.status);
        put(planJson,"title",plan.title);put(planJson,"edition",plan.f("edition"));put(planJson,"detail",plan.detail);
        put(planJson,"location",plan.location);put(planJson,"hazard",plan.f("hazard"));put(planJson,"source",plan.f("source"));
        put(planJson,"base",plan.f("base"));put(planJson,"scope",plan.f("scope"));put(planJson,"reason",plan.f("reason"));
        for(String key:List.of("pcf","pco","logistics","procedure0","procedure1","procedure2"))put(planJson,key,plan.f(key));
        root.add("plan",planJson);
        JsonArray modules=new JsonArray(),facts=new JsonArray(),locations=new JsonArray(),sources=new JsonArray();
        addFact(facts,"plan.title","Plan · intitulé",plan.title);addFact(facts,"plan.detail","Plan · description",plan.detail);
        addLocation(locations,"plan.title","","Plan","plan","title","Plan · intitulé",plan.title,plan.id);
        addLocation(locations,"plan.detail","","Plan","plan","detail","Plan · description",plan.detail,plan.id);
        for(String key:List.of("edition","location","hazard","base","scope","reason")){
            String label=switch(key){case "edition"->"Édition";case "location"->"Territoire";case "hazard"->"Aléa déclaré";
                case "base"->"Version de base";case "scope"->"Périmètre";default->"Motif de la révision";};
            String value=key.equals("location")?plan.location:plan.f(key),ref="plan."+key;
            addFact(facts,ref,"Plan · "+label,value);addLocation(locations,ref,"","Plan","plan",key,"Plan · "+label,value,plan.id);
        }
        for(String key:List.of("source","pcf","pco","logistics","procedure0","procedure1","procedure2")){
            String label=switch(key){case "source"->"Source du plan";case "pcf"->"PCF";case "pco"->"PCO";case "logistics"->"Base logistique";default->"Procédure · "+key.substring("procedure".length());};
            addFact(facts,"plan."+key,label,plan.f(key));
            addLocation(locations,"plan."+key,"","Plan","plan",key,label,plan.f(key),plan.id);
        }
        addSource(sources,"plan.source",plan.f("source"),"Référence déclarée du plan");
        List<Record> history=PlanWorkshop.history(state,plan);
        List<Record> measures=TichyPlan.measures(state,plan).stream().filter(m->m.status.equals("EN SERVICE")).toList();
        for(Record measure:measures){
            String module=ModuleCatalog.moduleForMeasure(measure);
            if(module==null||!ModuleCatalog.isModule(module))continue;
            String title=Portal.service(module).shortName();
            JsonObject moduleJson=new JsonObject();
            put(moduleJson,"id",module);put(moduleJson,"code",measure.f("code"));put(moduleJson,"title",measure.title);
            put(moduleJson,"status",measure.status);put(moduleJson,"detail",measure.detail);put(moduleJson,"organization",measure.f("organisation"));
            put(moduleJson,"post",measure.f("post"));put(moduleJson,"specialty",measure.f("specialty"));
            put(moduleJson,"source",measure.f("source"));put(moduleJson,"maps",measure.f("maps"));
            JsonObject editorial=new JsonObject();
            for(Section section:SECTIONS){
                String text=content(plan,section.id(),module);editorial.addProperty(section.id(),text);
                String ref="module."+module+".editorial."+section.id();
                addFact(facts,ref,title+" · "+section.label(),text);
                addLocation(locations,ref,module,title,section.id(),fieldKey(section.id(),module),title+" · "+section.label(),text,plan.id);
            }
            moduleJson.add("editorial",editorial);
            for(String key:List.of("source","organisation","detail","maps","post","specialty","status")){
                String suffix=key.equals("organisation")?"organization":key;
                String label=switch(key){case "source"->"source de la mesure";case "organisation"->"organisme déclaré";
                    case "detail"->"mission déclarée";case "maps"->"cartes déclarées";case "post"->"poste déclaré";
                    case "specialty"->"spécialité déclarée";default->"statut de la mesure";};
                String value=key.equals("detail")?measure.detail:measure.f(key),ref="module."+module+".measure."+suffix;
                addFact(facts,ref,title+" · "+label,value);
                addLocation(locations,ref,module,title,"context",key,title+" · "+label,value,plan.id);
                if(key.equals("source"))addSource(sources,ref,value,title+" · référence déclarée de la mesure");
            }
            JsonArray phases=new JsonArray();
            for(int i=0;i<TichyPlan.PHASES.size();i++){
                String phase=TichyPlan.PHASES.get(i);JsonObject row=new JsonObject();
                put(row,"phase",phase);
                for(String key:List.of("lead","deputy","contact","procedure","needs")){
                    String value=measure.f(key+i);put(row,key,value);
                    String ref="module."+module+".phase."+i+"."+key;
                    String label=title+" · "+phase+" · "+switch(key){case "lead"->"responsable";case "deputy"->"suppléant";case "contact"->"contact";case "procedure"->"procédure";default->"moyens";};
                    addFact(facts,ref,label,value);
                    String editorSection=switch(key){case "lead","deputy","contact"->"responsibilities";case "procedure"->"procedures";default->"resources";};
                    addLocation(locations,ref,module,title,editorSection,"phase."+i+"."+key,label,value,plan.id);
                }
                phases.add(row);
            }
            moduleJson.add("phases",phases);
            Record contribution=PlanWorkshop.last(history,PlanWorkshop.SHEET,module);
            JsonObject contributionJson=new JsonObject();
            if(contribution!=null){
                put(contributionJson,"id",contribution.id);put(contributionJson,"title",contribution.title);
                List<String> contributionKeys=new ArrayList<>(List.of("detail","source","means","inventory","objection","alternative","decision","checkDate",
                    "trigger","authority","call","assembly","team","destination","fallback","evidence","specific1","specific2","routeA","routeB"));
                for(int i=0;i<TichyPlan.PHASES.size();i++)for(String key:List.of("lead","deputy","contact","procedure","needs"))contributionKeys.add(key+i);
                for(String key:contributionKeys){
                    String value=key.equals("detail")?contribution.detail:contribution.f(key);put(contributionJson,key,value);
                    int phaseIndex=-1;String phaseKey="";
                    for(String candidate:List.of("lead","deputy","contact","procedure","needs"))if(key.matches(candidate+"[0-2]")){
                        phaseKey=candidate;phaseIndex=Character.digit(key.charAt(key.length()-1),10);break;
                    }
                    String section=phaseIndex<0?switch(key){case "means","inventory"->"resources";
                        case "objection","alternative","decision","checkDate"->"followup";default->"context";}
                        :switch(phaseKey){case "lead","deputy","contact"->"responsibilities";case "procedure"->"procedures";default->"resources";};
                    String label=phaseIndex<0?title+" · contribution · "+key
                        :title+" · contribution · "+TichyPlan.PHASES.get(phaseIndex)+" · "+switch(phaseKey){
                            case "lead"->"responsable";case "deputy"->"suppléant";case "contact"->"contact";
                            case "procedure"->"procédure";default->"moyens";};
                    String ref="module."+module+".contribution."+(phaseIndex<0?key:"phase."+phaseIndex+"."+phaseKey);
                    addFact(facts,ref,label,value);addLocation(locations,ref,module,title,section,key,label,value,plan.id);
                }
                addFact(facts,"module."+module+".contribution.id",title+" · identifiant de contribution",contribution.id);
                addSource(sources,"module."+module+".contribution."+contribution.id,contribution.f("source"),title+" · fiche transmise · "+contribution.id);
            }
            moduleJson.add("contribution",contributionJson);modules.add(moduleJson);
        }
        root.add("modules",modules);root.add("facts",facts);root.add("locations",locations);root.add("sources",sources);
        return root;
    }

    static String json(JsonObject snapshot){return JSON.toJson(snapshot);}
    static String draftJson(Map<String,String> contents){
        JsonObject object=new JsonObject();for(Section section:SECTIONS)object.addProperty(section.id(),Objects.toString(contents.get(section.id()),""));
        return JSON.toJson(object);
    }
    static Map<String,String> draftContents(String serialized,Map<String,String> fallback){
        Map<String,String> result=new LinkedHashMap<>();
        for(Section section:SECTIONS)result.put(section.id(),Objects.toString(fallback.get(section.id()),""));
        try{
            JsonElement parsed=JsonParser.parseString(serialized);
            if(parsed.isJsonObject()){
                JsonObject object=parsed.getAsJsonObject();
                for(Section section:SECTIONS){JsonElement value=object.get(section.id());if(value!=null&&value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString())result.put(section.id(),value.getAsString());}
                return result;
            }
        }catch(RuntimeException ignored){}
        // The earlier recovery format was a plain paragraph stored in the `overview` field.
        result.put("overview",Objects.toString(serialized,""));return result;
    }
    static JsonObject parse(String json){
        JsonElement value=JsonParser.parseString(json);
        if(!value.isJsonObject())throw new IllegalArgumentException("Copie d’évaluation invalide.");
        return value.getAsJsonObject();
    }
    static String digest(JsonObject snapshot){return Domain.digest(json(snapshot));}

    static Path localDeclaredSource(String reference,Path workingDirectory){
        if(reference==null||reference.isBlank()||workingDirectory==null)return null;
        try{
            if(!Path.of(reference).getFileName().toString().equalsIgnoreCase("ORSEC TICHY 2026.docx"))return null;
            Path cwd=workingDirectory.toAbsolutePath().normalize();
            String relative="docs/Documents_DOCX/Sprint 5/Les plans ORSEC obtenus/ORSEC TICHY 2026.docx";
            for(Path candidate:List.of(cwd.resolve(relative),cwd.resolve("orsec-desktop").resolve(relative),
                cwd.resolve("../orsec-desktop").resolve(relative).normalize()))
                if(isSafeRegularFile(candidate))return candidate;
        }catch(RuntimeException ignored){}
        return null;
    }

    static boolean isSafeRegularFile(Path candidate){
        if(candidate==null)return false;
        try{
            Path absolute=candidate.toAbsolutePath().normalize();if(!Files.isRegularFile(absolute,LinkOption.NOFOLLOW_LINKS))return false;
            Path cursor=absolute.getRoot();if(cursor==null)return false;
            for(Path part:cursor.relativize(absolute)){cursor=cursor.resolve(part);if(Files.isSymbolicLink(cursor))return false;}
            return true;
        }catch(RuntimeException ignored){return false;}
    }

    static JsonObject location(JsonObject snapshot,String ref){
        JsonArray locations=snapshot.getAsJsonArray("locations");
        for(JsonElement item:locations)if(item.isJsonObject()&&item.getAsJsonObject().get("ref").getAsString().equals(ref))return item.getAsJsonObject();
        return null;
    }
    static void setSnapshotEditorialContent(JsonObject snapshot,String module,String section,String content){
        String clean=Objects.toString(content,"");JsonObject selected=null;
        for(JsonElement item:snapshot.getAsJsonArray("modules"))if(item.isJsonObject()&&item.getAsJsonObject().get("id").getAsString().equals(module))selected=item.getAsJsonObject();
        if(selected==null)throw new IllegalArgumentException("Module absent du contexte éditorial.");
        selected.getAsJsonObject("editorial").addProperty(section,clean);
        String ref="module."+module+".editorial."+section;JsonObject location=location(snapshot,ref);
        if(location!=null)location.addProperty("value",limit(clean,2400));
        JsonArray facts=snapshot.getAsJsonArray("facts");JsonObject found=null;
        for(JsonElement item:facts)if(item.isJsonObject()&&item.getAsJsonObject().get("ref").getAsString().equals(ref))found=item.getAsJsonObject();
        if(clean.isBlank()){if(found!=null)facts.remove(found);}
        else if(found!=null)found.addProperty("value",limit(clean,1600));
        else{JsonObject fact=new JsonObject();fact.addProperty("ref",ref);fact.addProperty("label",selected.get("title").getAsString()+" · "+section(section).label());fact.addProperty("value",limit(clean,1600));facts.add(fact);}
    }

    private static void addFact(JsonArray facts,String ref,String label,String value){
        if(value==null||value.isBlank())return;
        JsonObject fact=new JsonObject();fact.addProperty("ref",ref);fact.addProperty("label",label);fact.addProperty("value",limit(value,1600));facts.add(fact);
    }
    private static void addLocation(JsonArray locations,String ref,String module,String moduleTitle,String section,String field,
                                    String label,String value,String planId){
        JsonObject location=new JsonObject();location.addProperty("ref",ref);location.addProperty("planId",planId);
        location.addProperty("moduleId",module);location.addProperty("moduleTitle",moduleTitle);location.addProperty("sectionId",section);
        location.addProperty("fieldKey",field);location.addProperty("label",label);location.addProperty("value",limit(Objects.toString(value,""),2400));
        locations.add(location);
    }
    private static void addSource(JsonArray sources,String ref,String title,String context){
        if(title==null||title.isBlank())return;
        JsonObject source=new JsonObject();source.addProperty("ref",ref);source.addProperty("title",limit(title,240));
        source.addProperty("context",context);source.addProperty("status","Référence déclarée dans l’application · contenu du document non chargé par l’assistant");sources.add(source);
    }
    private static void put(JsonObject object,String key,String value){object.addProperty(key,Objects.toString(value,""));}
    private static void put(JsonObject object,String key,int value){object.addProperty(key,value);}
    private static String limit(String value,int max){return value.length()<=max?value:value.substring(0,max)+"…";}
}
