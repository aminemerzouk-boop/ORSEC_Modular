package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class TichyPlanReview {
    private TichyPlanReview() {}

    private static final Map<String,String> FIELDS=new LinkedHashMap<>();
    static final Set<String> APPROVAL_FIELDS=Set.of("reviewDigest","apcauthority","apcref","apcdate",
        "dairaauthority","dairaref","dairadate");
    static {
        FIELDS.put("edition","Version");
        FIELDS.put("source","Source");
        FIELDS.put("pcf","Poste de commandement fixe");
        FIELDS.put("pco","Poste de commandement opérationnel");
        FIELDS.put("logistics","Base logistique");
        for(int i=0;i<TichyPlan.PHASES.size();i++)
            FIELDS.put("procedure"+i,"Procédure · "+TichyPlan.PHASES.get(i));
    }

    enum FindingCategory { ADMINISTRATIVE, STRUCTURE, OPERATIONAL, CONTRIBUTION, RESPONSIBILITY, COORDINATION, EVIDENCE }
    enum FindingTarget { PLAN, CONTRIBUTIONS, DEPENDENCIES, PROOFS, MEETING }
    record Finding(String id,String ruleId,FindingCategory category,FindingTarget target,String module,
                   String location,String message,String detector,String planId,int planVersion,
                   String contentDigest,boolean readinessBlocking) {}
    private record FindingSeed(String ruleId,FindingCategory category,FindingTarget target,String module,
                               String location,String message,String detector) {}
    private record PendingRoute(FindingCategory category,FindingTarget target,String module,String location) {}
    record Review(List<String> missing,List<String> changes,String base,String digest,List<Finding> findings) {
        Review {
            missing=List.copyOf(missing);changes=List.copyOf(changes);findings=List.copyOf(findings);
        }
        Review(List<String> missing,List<String> changes,String base,String digest) {
            this(missing,changes,base,digest,List.of());
        }
    }

    static Review inspect(State state,Record plan) {
        List<String> missing=new ArrayList<>(), changes=new ArrayList<>();
        List<FindingSeed> findingSeeds=new ArrayList<>();
        Record origin=TichyPlan.version(state,plan.f("base"));
        if(origin==null)origin=TichyPlan.reference();
        List<Record> measures=TichyPlan.measures(state,plan);
        Map<String,Record> before=new LinkedHashMap<>();
        for(Record measure:TichyPlan.measures(state,origin))before.put(measure.f("code"),measure);
        if(plan.title.isBlank())block(missing,findingSeeds,"plan.title.required",FindingCategory.ADMINISTRATIVE,
            FindingTarget.PLAN,"","Plan · intitulé","Intitulé du plan","TichyPlanReview.inspect");
        if(!plan.title.equals(origin.title))changes.add("Intitulé du plan");
        if(!plan.detail.equals(origin.detail))changes.add("Description générale");
        for(var field:FIELDS.entrySet()){
            if(plan.f(field.getKey()).isBlank()){
                FindingCategory category=switch(field.getKey()){
                    case "edition"->FindingCategory.ADMINISTRATIVE;
                    case "source"->FindingCategory.EVIDENCE;
                    case "pcf","pco"->FindingCategory.COORDINATION;
                    case "logistics","procedure0","procedure1","procedure2"->FindingCategory.OPERATIONAL;
                    default->FindingCategory.STRUCTURE;
                };
                block(missing,findingSeeds,"plan.field."+field.getKey()+".required",category,
                    FindingTarget.PLAN,"","Plan · "+field.getValue(),field.getValue(),"TichyPlanReview.inspect");
            }
            if(!plan.f(field.getKey()).equals(origin.f(field.getKey())))changes.add(field.getValue());
        }
        if("Oui".equals(plan.f("guided"))){
            List<String> reviewGaps=PlanWorkshop.pending(state,plan);
            Set<String> revisionGaps=new HashSet<>(RevisionFlow.gaps(state,plan));
            for(String gap:reviewGaps){
                PendingRoute route=route(gap,measures);
                String detector=revisionGaps.contains(gap)?"RevisionFlow.gaps":"PlanWorkshop.pending";
                String rule=detector.equals("RevisionFlow.gaps")?"revisionflow.gap."+route.category().name().toLowerCase(Locale.ROOT)
                    :"planworkshop.pending."+route.category().name().toLowerCase(Locale.ROOT);
                block(missing,findingSeeds,rule,route.category(),route.target(),route.module(),route.location(),gap,detector);
            }
            if(!plan.f("compiled").equals(PlanWorkshop.signature(state,plan)))
                block(missing,findingSeeds,"plan.contributions.signature.current",FindingCategory.CONTRIBUTION,
                    FindingTarget.CONTRIBUTIONS,"","Contributions · synthèse","Générer la synthèse des dernières contributions.","PlanWorkshop.signature");
        }
        boolean active=false;
        for(Record measure:measures){
            String label=measure.f("code")+" · "+measure.title;
            Record previous=before.remove(measure.f("code"));
            if(previous==null)changes.add(label+" · ajoutée");
            else if(!identity(measure).equals(identity(previous)))changes.add(label+" · "+measureChanges(previous,measure));
            if(!measure.status.equals("EN SERVICE"))continue;
            active=true;
            for(int i=0;i<TichyPlan.PHASES.size();i++){
                List<String> absent=new ArrayList<>();
                if(measure.f("lead"+i).isBlank())absent.add("responsable");
                if(measure.f("deputy"+i).isBlank())absent.add("suppléant");
                if(measure.f("contact"+i).isBlank())absent.add("contact");
                if(!absent.isEmpty()){
                    String module=ModuleCatalog.moduleForMeasure(measure);
                    String location=measure.title+" · "+TichyPlan.PHASES.get(i);
                    String message=label+" / "+TichyPlan.PHASES.get(i)+" · "+String.join(", ",absent);
                    block(missing,findingSeeds,"plan.measure.phase.assignment.required",FindingCategory.RESPONSIBILITY,
                        FindingTarget.CONTRIBUTIONS,module,location,message,"TichyPlanReview.inspect");
                }
            }
        }
        for(Record previous:before.values())changes.add(previous.f("code")+" · "+previous.title+" · supprimée");
        if(!active)block(missing,findingSeeds,"plan.measure.active.required",FindingCategory.STRUCTURE,
            FindingTarget.PLAN,"","Mesures · état de service","Au moins une mesure en service","TichyPlanReview.inspect");
        StringBuilder snapshot=new StringBuilder();
        append(snapshot,plan.id);append(snapshot,plan.title);append(snapshot,plan.detail);
        new TreeMap<>(plan.fields).forEach((key,value)->{
            if(!APPROVAL_FIELDS.contains(key)){append(snapshot,key);append(snapshot,value);}
        });
        for(Record measure:measures)append(snapshot,identity(measure));
        String digest=Domain.digest(snapshot.toString());
        List<Finding> findings=findingSeeds.stream().map(seed->{
            String id=Domain.digest(plan.id+"|"+plan.version+"|"+digest+"|"+seed.ruleId()+"|"+seed.location()+"|"+seed.message()).substring(0,24);
            return new Finding(id,seed.ruleId(),seed.category(),seed.target(),seed.module(),seed.location(),seed.message(),
                seed.detector(),plan.id,plan.version,digest,true);
        }).toList();
        return new Review(missing,changes,origin.f("edition"),digest,findings);
    }

    private static void block(List<String> missing,List<FindingSeed> findings,String ruleId,
                               FindingCategory category,FindingTarget target,String module,String location,
                               String message,String detector){
        missing.add(message);
        findings.add(new FindingSeed(ruleId,category,target,module,location,message,detector));
    }

    private static PendingRoute route(String message,List<Record> measures){
        if(message.startsWith("Convoquer")||message.startsWith("Consigner les décisions"))
            return new PendingRoute(FindingCategory.COORDINATION,FindingTarget.MEETING,"","Réunion de concertation");
        if(message.startsWith("Accord attendu"))
            return new PendingRoute(FindingCategory.COORDINATION,FindingTarget.DEPENDENCIES,"","Appui interservices");
        if(message.startsWith("Confirmer le trajet")||message.startsWith("Revoir la décision")
            ||message.startsWith("Secrétariat général · arrêter"))
            return new PendingRoute(FindingCategory.EVIDENCE,FindingTarget.PROOFS,"","Preuves et arbitrage du trajet");
        if(message.startsWith("Équipe déclarée deux fois"))
            return new PendingRoute(FindingCategory.RESPONSIBILITY,FindingTarget.CONTRIBUTIONS,"","Affectations intermodules");
        for(Record measure:measures){
            if(!message.startsWith(measure.title))continue;
            String module=ModuleCatalog.moduleForMeasure(measure);
            if(message.contains("fiche attendue"))
                return new PendingRoute(FindingCategory.CONTRIBUTION,FindingTarget.CONTRIBUTIONS,module,measure.title);
            if(message.contains("objection à arbitrer"))
                return new PendingRoute(FindingCategory.COORDINATION,FindingTarget.MEETING,module,measure.title);
            if(message.contains("distinguer le titulaire"))
                return new PendingRoute(FindingCategory.RESPONSIBILITY,FindingTarget.CONTRIBUTIONS,module,measure.title);
        }
        return new PendingRoute(FindingCategory.COORDINATION,FindingTarget.CONTRIBUTIONS,"","Concertation interservices");
    }

    private static String measureChanges(Record before,Record after) {
        List<String> labels=new ArrayList<>();
        if(!before.title.equals(after.title))labels.add("intitulé");
        if(!before.detail.equals(after.detail))labels.add("missions");
        if(!before.status.equals(after.status))labels.add("statut");
        for(String key:List.of("organisation","post","specialty","maps","source","rules"))
            if(!before.f(key).equals(after.f(key)))labels.add(switch(key){
                case "post"->"poste"; case "specialty"->"spécialité"; case "maps"->"cartes"; case "rules"->"matrice"; default->key;
            });
        for(int i=0;i<TichyPlan.PHASES.size();i++){
            String phase=TichyPlan.PHASES.get(i);
            if(!before.f("lead"+i).equals(after.f("lead"+i))||!before.f("deputy"+i).equals(after.f("deputy"+i))
                ||!before.f("contact"+i).equals(after.f("contact"+i)))labels.add("responsabilités ("+phase+")");
            if(!before.f("needs"+i).equals(after.f("needs"+i)))labels.add("moyens ("+phase+")");
        }
        return labels.isEmpty()?"autres données modifiées":String.join(", ",labels);
    }

    private static String identity(Record record) {
        StringBuilder result=new StringBuilder();
        append(result,record.title);append(result,record.detail);append(result,record.status);
        new TreeMap<>(record.fields).forEach((key,value)->{
            if(!key.equals("planId")&&!value.isBlank()){append(result,key);append(result,value);}
        });
        return result.toString();
    }

    private static void append(StringBuilder out,String value) {out.append(value.length()).append(':').append(value);}

    static void export(State state,Record plan,Path path) throws IOException {
        write(state,plan,path,false);
    }
    static void exportDraft(State state,Record plan,Path path)throws IOException{
        TichyPlan.check(TichyPlan.DRAFT.equals(plan.status),"Choisissez une version brouillon.");
        State snapshot=state.copy();Record copy=plan.copy().put("compiled",PlanWorkshop.signature(snapshot,plan));snapshot.records.put(copy.id,copy);
        PlanWorkshop.compile(snapshot,copy,null,System.currentTimeMillis());write(snapshot,copy,path,true);
    }
    private static void write(State state,Record plan,Path path,boolean draft)throws IOException{
        Review review=inspect(state,plan);
        if(!draft)TichyPlan.check(Set.of(TichyPlan.READY,TichyPlan.APC,TichyPlan.APPROVED).contains(plan.status)
            &&review.missing().isEmpty()&&(plan.f("reviewDigest").isBlank()||review.digest().equals(plan.f("reviewDigest"))),
            "Préparez une version complète avant l’export.");
        StringBuilder body=new StringBuilder();
        if(draft){paragraph(body,"BROUILLON DE TRAVAIL • NON APPROUVÉ",32,true);paragraph(body,"Les données déclarées restent à confirmer. Contrôles en attente",24,true);for(String gap:review.missing())paragraph(body,"À confirmer · "+gap,20,false);}
        paragraph(body,"DOSSIER ORSEC · TICHY",16,true);
        paragraph(body,plan.title+" · "+plan.f("edition"),34,true);
        paragraph(body,"Version du dossier · v"+plan.version+" · "+plan.id,21,false);
        paragraph(body,"État administratif · "+plan.status,21,true);
        paragraph(body,statusMeaning(plan.status),20,false);
        paragraph(body,"Territoire · "+plan.location+" · Aléa · "+shown(plan.f("hazard")),20,false);
        paragraph(body,"Source déclarée du plan · "+shown(plan.f("source")),20,false);
        paragraph(body,"Document de travail destiné au circuit ORSEC local. Les contrôles de préparation et toute assistance IA restent distincts des visas et ne constituent pas une approbation administrative.",18,false);
        paragraph(body,"Empreinte du contenu exporté · "+review.digest(),16,false);
        paragraph(body,"Circuit de validation administrative",28,true);
        for(String prefix:List.of("apc","daira")){
            String authority=prefix.equals("apc")?"APC":"Chef de daïra";
            if(plan.f(prefix+"ref").isBlank())paragraph(body,authority+" · Décision, référence, date et signature à renseigner.",22,false);
            else paragraph(body,authority+" · "+plan.f(prefix+"authority")+" · "+plan.f(prefix+"ref")+" · "+plan.f(prefix+"date"),22,false);
        }
        if(!plan.f("reviewDigest").isBlank())paragraph(body,"Empreinte du contenu contrôlé · "+plan.f("reviewDigest"),18,false);
        paragraph(body,"Modifications depuis "+review.base(),28,true);
        if(review.changes().isEmpty())paragraph(body,"Aucune modification relevée.",22,false);
        for(String change:review.changes())paragraph(body,change,22,false);
        paragraph(body,"Organisation et procédures",28,true);
        for(var field:FIELDS.entrySet())paragraph(body,field.getValue()+" · "+plan.f(field.getKey()),22,false);
        if(!plan.detail.isBlank())paragraph(body,plan.detail,22,false);
        if("Oui".equals(plan.f("guided"))){
            paragraph(body,"Concertation des modules · "+plan.f("hazard"),28,true);
            Record minutes=PlanWorkshop.last(PlanWorkshop.history(state,plan),PlanWorkshop.MINUTES,"");
            if(minutes!=null){paragraph(body,"Participants · "+minutes.f("attendees"),22,false);paragraph(body,minutes.detail,22,false);}
        }
        for(Record item:PlanWorkshop.history(state,plan))if(List.of(RevisionFlow.FINAL,RevisionFlow.PROOF,RevisionFlow.ACCEPT,RevisionFlow.SUPPORT,PlanWorkshop.MINUTES).contains(item.f("workType")))
            for(String line:RevisionFlow.evidenceText(item).split("\\n"))paragraph(body,line,20,false);
        paragraph(body,"Mesures et responsabilités par phase",28,true);
        for(Record measure:TichyPlan.measures(state,plan)){
            paragraph(body,measure.f("code")+" · "+measure.title+" · "+measure.status,24,true);
            String module=ModuleCatalog.moduleForMeasure(measure);
            for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS){
                String editorial=EditorialPlanContext.content(plan,section.id(),module);
                if(!editorial.isBlank()){
                    paragraph(body,"Rédaction du secrétariat général · "+section.label(),22,true);
                    paragraph(body,editorial,21,false);
                }
            }
            paragraph(body,"Module · "+ModuleCatalog.label(module)
                +" | Contexte historique · "+shown(measure.f("post"))+" | "+measure.f("organisation")+" · "+measure.detail,22,false);
            paragraph(body,"Source · "+shown(measure.f("source"))+" | Cartes · "+shown(measure.f("maps")),20,false);
            for(var f:RevisionFlow.FIELDS.entrySet())if(!measure.f(f.getKey()).isBlank())paragraph(body,f.getValue()+" · "+measure.f(f.getKey()),20,false);
            var profile=Portal.service(module);for(int i=1;i<=2;i++)if(!measure.f("specific"+i).isBlank())paragraph(body,(i==1?profile.first():profile.second())+" · "+measure.f("specific"+i),20,false);
            if(!measure.f("workSheet").isBlank()){
                paragraph(body,"Contribution · "+measure.f("workSheet")+" | Moyens retenus · "+measure.f("means"),22,false);
                paragraph(body,"Inventaire déclaré · "+measure.f("inventory"),20,false);
                if(!measure.f("objection").isBlank())paragraph(body,"Objection · "+measure.f("objection")+" | Alternative · "+measure.f("alternative")+" | Décision · "+measure.f("decision"),22,false);
            }
            String[] rules=measure.f("rules").split("/");
            for(int i=0;i<TichyPlan.PHASES.size();i++){
                List<String> hazards=new ArrayList<>();
                for(int j=0;j<TichyPlan.HAZARDS.size();j++)if(rules[i].charAt(j)=='1')hazards.add(TichyPlan.HAZARDS.get(j));
                paragraph(body,TichyPlan.PHASES.get(i),22,true);
                if(!measure.f("procedure"+i).isBlank())paragraph(body,measure.f("procedure"+i),22,false);
                paragraph(body,"Responsable · "+shown(measure.f("lead"+i))+" | Suppléant · "+shown(measure.f("deputy"+i))
                    +" | Contact · "+shown(measure.f("contact"+i)),22,false);
                paragraph(body,"Moyens · "+shown(measure.f("needs"+i))+" | Aléas recommandés · "
                    +(hazards.isEmpty()?"Aucun":String.join(", ",hazards)),20,false);
            }
        }

        Record pv=PlanWorkshop.last(PlanWorkshop.history(state,plan),PlanWorkshop.MINUTES,"");
        byte[] inset=PlanMapAnnex.image(pv);
        if(inset!=null){paragraph(body,"Annexe cartographique · tronçons examinés",28,true);paragraph(body,"Réunion "+pv.id+" · "+plan.id,20,false);body.append(PlanMapAnnex.EMBED);}
        Path target=path.toAbsolutePath();
        Path temp=Files.createTempFile(target.getParent(),".orsec-",".docx");
        try {
            try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(temp))){
                item(zip,"[Content_Types].xml","""
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                    <Default Extension="png" ContentType="image/png"/>
                    <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                    <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                    <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
                    <Override PartName="/word/header1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>
                    <Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>
                    <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
                    <Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>
                    </Types>""");
                item(zip,"_rels/.rels","""
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                    <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
                    <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
                    </Relationships>""");
                item(zip,"word/styles.xml",stylesXml());
                item(zip,"word/header1.xml",headerXml(plan));
                item(zip,"word/footer1.xml",footerXml(plan));
                item(zip,"word/_rels/document.xml.rels",documentRelationships(inset!=null));
                item(zip,"docProps/core.xml",coreProperties(plan));
                item(zip,"docProps/app.xml","""
                    <Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"
                     xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">
                    <Application>ORSEC Modular</Application><AppVersion>7.0</AppVersion></Properties>""");
                if(inset!=null){zip.putNextEntry(new ZipEntry("word/media/troncons.png"));zip.write(inset);zip.closeEntry();}
                item(zip,"word/document.xml",documentXml(body.toString()));
            }
            try {Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(temp);}
    }

    private static String documentXml(String body){
        return "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" "
            +"xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><w:body>"
            +body+"<w:sectPr><w:headerReference w:type=\"default\" r:id=\"rHeader\"/>"
            +"<w:footerReference w:type=\"default\" r:id=\"rFooter\"/>"
            +"<w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:bottom=\"1134\" "
            +"w:left=\"1134\" w:right=\"1134\" w:header=\"560\" w:footer=\"560\" w:gutter=\"0\"/>"
            +"<w:cols w:space=\"425\"/><w:docGrid w:linePitch=\"360\"/></w:sectPr></w:body></w:document>";
    }

    private static String documentRelationships(boolean map){
        return "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            +"<Relationship Id=\"rStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
            +"<Relationship Id=\"rHeader\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/header\" Target=\"header1.xml\"/>"
            +"<Relationship Id=\"rFooter\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer\" Target=\"footer1.xml\"/>"
            +(map?"<Relationship Id=\"rMap\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/troncons.png\"/>":"")
            +"</Relationships>";
    }

    private static String stylesXml(){
        return """
            <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
             <w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Aptos" w:hAnsi="Aptos"/><w:lang w:val="fr-DZ"/></w:rPr></w:rPrDefault>
             <w:pPrDefault><w:pPr><w:spacing w:after="110" w:line="276" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>
             <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>
             <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:qFormat/>
              <w:pPr><w:spacing w:before="220" w:after="180"/><w:keepNext/></w:pPr>
              <w:rPr><w:b/><w:color w:val="123A4A"/><w:sz w:val="34"/></w:rPr></w:style>
             <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:qFormat/>
              <w:pPr><w:spacing w:before="280" w:after="140"/><w:keepNext/><w:outlineLvl w:val="0"/></w:pPr>
              <w:rPr><w:b/><w:color w:val="174959"/><w:sz w:val="28"/></w:rPr></w:style>
             <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:qFormat/>
              <w:pPr><w:spacing w:before="180" w:after="90"/><w:keepNext/><w:outlineLvl w:val="1"/></w:pPr>
              <w:rPr><w:b/><w:color w:val="24576B"/><w:sz w:val="22"/></w:rPr></w:style>
            </w:styles>""";
    }

    private static String headerXml(Record plan){
        return "<w:hdr xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:p>"
            +"<w:pPr><w:jc w:val=\"right\"/><w:pBdr><w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"5\" w:color=\"C7D7DD\"/></w:pBdr></w:pPr>"
            +"<w:r><w:rPr><w:color w:val=\"54717E\"/><w:sz w:val=\"16\"/></w:rPr><w:t>ORSEC · "
            +xml(plan.title)+" · "+xml(plan.f("edition"))+"</w:t></w:r></w:p></w:hdr>";
    }

    private static String footerXml(Record plan){
        return "<w:ftr xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:p>"
            +"<w:pPr><w:jc w:val=\"center\"/><w:pBdr><w:top w:val=\"single\" w:sz=\"4\" w:space=\"5\" w:color=\"C7D7DD\"/></w:pBdr></w:pPr>"
            +"<w:r><w:rPr><w:color w:val=\"54717E\"/><w:sz w:val=\"16\"/></w:rPr><w:t>Version v"+plan.version
            +" · "+xml(plan.id)+" · Page </w:t></w:r><w:fldSimple w:instr=\"PAGE\"><w:r><w:t>1</w:t></w:r></w:fldSimple>"
            +"</w:p></w:ftr>";
    }

    private static String coreProperties(Record plan){
        String now=java.time.Instant.now().toString();
        return "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" "
            +"xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:dcterms=\"http://purl.org/dc/terms/\" "
            +"xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"><dc:title>"+xml(plan.title+" · "+plan.f("edition"))
            +"</dc:title><dc:creator>ORSEC Modular</dc:creator><cp:lastModifiedBy>ORSEC Modular</cp:lastModifiedBy>"
            +"<dcterms:created xsi:type=\"dcterms:W3CDTF\">"+xml(now)+"</dcterms:created>"
            +"<dcterms:modified xsi:type=\"dcterms:W3CDTF\">"+xml(now)+"</dcterms:modified></cp:coreProperties>";
    }

    private static String statusMeaning(String status){
        return switch(status){
            case TichyPlan.DRAFT->"Brouillon non soumis · aucun visa administratif consigné.";
            case TichyPlan.READY->"Préparé pour visa APC · aucune approbation administrative consignée.";
            case TichyPlan.APC->"Visa APC consigné · visa de la daïra encore requis.";
            case TichyPlan.APPROVED->"Visas APC et daïra consignés selon les références ci-dessous.";
            default->"État administratif à vérifier dans le dossier source.";
        };
    }

    private static String shown(String value){return value.isBlank()?"À renseigner":value;}

    private static void paragraph(StringBuilder out,String text,int size,boolean bold) {
        String style=size>=32?"Title":bold&&size>=26?"Heading1":bold?"Heading2":"Normal";
        out.append("<w:p><w:pPr><w:pStyle w:val=\"").append(style).append("\"/><w:spacing w:after=\"110\"/>");
        if(bold)out.append("<w:keepNext/>");
        out.append("</w:pPr>");
        for(String line:text.split("\\R",-1)){
            out.append("<w:r><w:rPr>");
            if(bold)out.append("<w:b/><w:color w:val=\"174959\"/>");
            out.append("<w:sz w:val=\"").append(size).append("\"/></w:rPr><w:t xml:space=\"preserve\">")
                .append(xml(line)).append("</w:t><w:br/></w:r>");
        }
        int last=out.lastIndexOf("<w:br/>");
        out.delete(last,last+7).append("</w:p>");
    }

    private static String xml(String text){
        return text.replaceAll("[^\\x{9}\\x{A}\\x{D}\\x{20}-\\x{D7FF}\\x{E000}-\\x{FFFD}\\x{10000}-\\x{10FFFF}]","")
            .replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
    }

    private static void item(ZipOutputStream zip,String entry,String content)throws IOException{
        zip.putNextEntry(new ZipEntry(entry));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
