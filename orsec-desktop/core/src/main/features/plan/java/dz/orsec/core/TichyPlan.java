package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.time.Instant;
import java.util.*;

final class TichyPlan {
    static final String REFERENCE = "TICHY-REFERENCE";
    static final String PLAN = "TICHY_PLAN", MEASURE = "TICHY_MEASURE", DECISION = "TICHY_DECISION";
    static final String DRAFT = "BROUILLON", READY = "PRÊT POUR VISA APC", APC = "VISA APC", APPROVED = "VISA DAÏRA";
    static final String PRE = "PRÉALERTE", ACTIVE = "LANCEMENT", LIFT = "LEVÉE";
    static final String RECOMMENDED = "Selon la fiche 02", FULL = "Toutes les mesures";
    static final List<String> PHASES = List.of("Urgence", "Évaluation et contrôle", "Réhabilitation / reconstruction");
    static final List<String> HAZARDS = List.of(
        "Séismes et risques géologiques", "Inondations", "Risques climatiques", "Feux de forêt",
        "Risques industriels et énergétiques", "Risques radiologiques et nucléaires",
        "Santé humaine", "Santé animale et végétale", "Pollution", "Grands rassemblements");
    static final List<String> STATUSES = List.of(DRAFT, READY, APC, APPROVED);
    static final List<String> DECISIONS = List.of(PRE, ACTIVE, LIFT);

    private record Seed(String title, Role post, String organisation, String task, String skill, String maps) {}
    private static final List<Seed> SEEDS = List.of(
        new Seed("Secours, sauvetage et évacuation", Role.PC02, "Unité de Protection civile", "Rechercher, secourir, évacuer et rendre compte au PCO.", "Sauvetage", "Risque, routes, points de secours"),
        new Seed("Ordre et sécurité publique", Role.PC03, "Gendarmerie nationale et sûreté de daïra", "Sécuriser les périmètres, accès et itinéraires.", "Sécurité", "Périmètres, axes"),
        new Seed("Santé, soutien psychologique et salubrité", Role.PC04, "Établissement de santé de proximité et service d’hygiène", "Organiser l’orientation sanitaire, les soins et la salubrité.", "Médical", "Établissements de santé, triage"),
        new Seed("Communication et information", Role.PC06, "Secrétariat général de la commune", "Diffuser les consignes validées et communiquer avec le PCF.", "Logistique", "PCF, secteurs"),
        new Seed("Solidarité, assistance humanitaire et ravitaillement", Role.PC06, "Vice-présidence APC et affaires sociales", "Recenser les besoins et coordonner le ravitaillement.", "Logistique", "Dépôts, centres"),
        new Seed("Énergie", Role.PC05, "Commission communale et service technique", "Évaluer l’état de l’alimentation et organiser un appui technique.", "Travaux", "Réseau électrique"),
        new Seed("Hébergement provisoire", Role.PC06, "Vice-présidence APC et service d’urbanisme", "Vérifier les sites, organiser l’accueil et suivre les places.", "Logistique", "Centres, rassemblement"),
        new Seed("Travaux publics", Role.PC05, "Commission communale et subdivision des travaux publics", "Évaluer les dégâts, préparer le dégagement et le rétablissement des voies.", "Travaux", "Axes, ouvrages, aléas"),
        new Seed("Approvisionnement en eau potable", Role.PC05, "Service technique, ressources en eau et Algérienne des eaux", "Vérifier la disponibilité de l’eau et organiser l’appui nécessaire.", "Travaux", "Réseau d’eau, centres"),
        new Seed("Équipements et matériels divers", Role.PC05, "Vice-présidence APC, comptabilité et secteur des forêts", "Recenser et mobiliser les moyens vérifiés.", "Travaux", "Dépôts, base logistique"),
        new Seed("Liaisons et communications filaires et sans fil", Role.PC05, "Algérie Télécom", "Contrôler les liaisons et prévoir des moyens de secours.", "Travaux", "Liaisons, commandement"),
        new Seed("Transport", Role.PC06, "Vice-présidence APC et parc communal", "Vérifier les véhicules et suivre les itinéraires et rotations.", "Logistique", "Routes, rassemblement, centres"),
        new Seed("Expertise, évaluation et bilan", Role.PC05, "Vice-présidence APC et service des affaires générales et statistiques", "Évaluer les dommages et consolider le bilan.", "Travaux", "Zones touchées, infrastructures")
    );

    // Fiche 02, tables in document order. Each bit is one column in HAZARDS.
    private static final String[] FIRST = {"1111111111","1111111111","1111111011","1111111111",
        "1110001010","1111111111","1111110001","1111110011","1111111010","1111110011",
        "1111000011","1111111111","1111111111"};
    private static final String[] LAST = {"0000000000","0000000000","0000000000","1111111111",
        "0000000000","1111111111","1111110001","1110100001","1111111111","0000000000",
        "1111000011","1111111111","1111111111"};

    static Record reference() {
        return record(REFERENCE, PLAN, "ORSEC communal de Tichy", "RÉFÉRENCE", "Transcription pédagogique des fiches 02 à 10.")
            .put("edition", "Document 2026").put("source", "ORSEC TICHY 2026.docx")
            .put("pcf", "Président de l’APC ou son représentant, assisté des responsables des mesures (fiche 06).")
            .put("pco", "En urgence, chef de l’unité de Protection civile du secteur. En reconstruction, pilotage désigné par le président de l’APC (fiche 06).")
            .put("logistics", "Recenser, répartir et réapprovisionner les moyens. Emplacement à confirmer (fiches 04 et 07).")
            .put("procedure0", "Vérifier le signalement, mettre les intervenants en préalerte, confirmer les moyens puis coordonner depuis le PCF et le PCO.")
            .put("procedure1", "Évaluer les dommages, vérifier les moyens restants et transmettre la synthèse au PCF.")
            .put("procedure2", "Établir le bilan, planifier le rétablissement et actualiser le plan.");
    }

    static List<Record> versions(State state) {
        List<Record> versions = new ArrayList<>(state.byKind(PLAN));
        versions.sort(Comparator.comparingLong((Record r) -> r.updated).reversed());
        versions.add(reference());
        return versions;
    }

    static Record version(State state, String id) {
        return REFERENCE.equals(id) ? reference() : state.get(id);
    }

    static Record baseMeasure(String plan, int index) {
        Seed seed = SEEDS.get(index - 1);
        return record(measureId(plan, index), MEASURE, seed.title, "EN SERVICE", seed.task)
            .put("planId", plan).put("code", index).put("module", ModuleCatalog.measureModule(index))
            .put("post", seed.post.name())
            .put("organisation", seed.organisation).put("specialty", seed.skill).put("maps", seed.maps)
            .put("rules", FIRST[index-1]+"/"+FIRST[index-1]+"/"+LAST[index-1])
            .put("source", "ORSEC Tichy, fiches 02, 03, 06, 07 et 09-"+String.format("%02d", index));
    }

    static String measureId(String plan, int index) { return plan+"-M"+index; }

    static List<Record> measures(State state, Record plan) {
        Map<Integer,Record> result=new TreeMap<>();
        for(int i=1;i<=SEEDS.size();i++) result.put(i,baseMeasure(plan.id,i));
        ArrayDeque<String> ancestors=new ArrayDeque<>();
        for(Record current=plan;current!=null;current=version(state,current.f("base"))) ancestors.addFirst(current.id);
        List<Record> overrides=state.byKind(MEASURE);
        for(String layer:ancestors) for(Record item:overrides) {
            if(!item.f("planId").equals(layer)) continue;
            Record copy=item.copy();
            copy.id=measureId(plan.id,item.intField("code"));
            String module=ModuleCatalog.moduleForMeasure(copy);
            if(module!=null)copy.put("module",module);
            result.put(item.intField("code"),copy.put("planId",plan.id));
        }
        return List.copyOf(result.values());
    }

    static List<Record> recommend(State state, Record plan, String phase, String hazard, boolean full) {
        int p = PHASES.indexOf(phase), h = HAZARDS.indexOf(hazard);
        return measures(state, plan).stream().filter(r -> r.status.equals("EN SERVICE"))
            .filter(r -> full || (p >= 0 && h >= 0 && r.f("rules").split("/")[p].charAt(h)=='1')).toList();
    }

    static String hazard(Record event) {
        if(event == null) return HAZARDS.get(1);
        return switch (event.f("type")) {
            case "Séisme", "Glissement de terrain" -> HAZARDS.get(0);
            case "Inondation" -> HAZARDS.get(1);
            case "Catastrophe climatique" -> HAZARDS.get(2);
            case "Incendie" -> HAZARDS.get(3);
            case "Accident industriel", "Explosion" -> HAZARDS.get(4);
            case "Épidémie" -> HAZARDS.get(6);
            case "Pollution" -> HAZARDS.get(8);
            default -> "";
        };
    }

    static Record latest(State state, String event) {
        Record latest=null;
        for (Record r : state.byKind(DECISION)) if (r.f("eventId").equals(event)) latest=r;
        return latest;
    }

    static Record record(String id, String kind, String title, String status, String detail) {
        return Record.of(id,kind,title,Role.PC01.name(),status,detail,"Tichy",0,0);
    }

    static boolean exercise(Record r) { return r != null && r.f("training").equals("Tichy"); }
    static String scope(Record r) { return r == null ? "" : r.f("exerciseId"); }
    static boolean sameScope(Record one, Record other) { return scope(one).equals(scope(other)); }

    static void check(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }

    static Record require(State s, String id, String kind) {
        Record r=s.get(id);
        check(r!=null&&r.kind.equals(kind), "Dossier requis ou introuvable : "+id);
        return r;
    }

    static void validate(State s, Operation op, Record r, Record old) {
        switch (r.kind) {
            case PLAN -> validatePlan(s, r, old);
            case MEASURE -> validateMeasure(s, r, old);
            case DECISION -> validateDecision(s, op, r, old);
            default -> { }
        }
    }

    private static void validatePlan(State s, Record r, Record old) {
        check(!r.f("edition").isBlank()&&!r.f("source").isBlank(), "Indiquez la version et la source.");
        if(r.status.equals(DRAFT))
            check(TichyPlanReview.APPROVAL_FIELDS.stream().allMatch(k->r.f(k).isBlank()),"Les visas sont consignés après la préparation.");
        if(old!=null&&"Oui".equals(old.f("guided")))check("Oui".equals(r.f("guided")),"Le circuit de collecte reste actif.");
        if(!r.f("compiled").isBlank()&&(old==null||!r.f("compiled").equals(old.f("compiled"))))
            check(r.status.equals(DRAFT)&&PlanWorkshop.signature(s,r).equals(r.f("compiled")),"La collecte a changé. Relisez la synthèse.");
        if(old==null) {
            check(r.status.equals(DRAFT)&&!r.id.equals(REFERENCE), "Créez une version brouillon.");
            if(!r.f("base").isBlank()&&!r.f("base").equals(REFERENCE)) {
                Record base=require(s,r.f("base"),PLAN);
                check(base.status.equals(APPROVED), "Choisissez la référence ou une version approuvée.");
            }
            return;
        }
        check(r.f("base").equals(old.f("base")), "Version d’origine immuable.");
        check(!old.status.equals(APPROVED), "Version approuvée figée. Créez une nouvelle version.");
        if(r.status.equals(old.status)) {
            check(r.status.equals(DRAFT), "Version soumise figée.");
            return;
        }
        if(old.status.equals(DRAFT)) {
            check(r.status.equals(READY), "Préparez le dossier avant le visa APC.");
            unchanged(old,r,Set.of("reviewDigest"));
            TichyPlanReview.Review review=TichyPlanReview.inspect(s,old);
            check(review.missing().isEmpty(), "Complétez les informations indiquées dans le contrôle du dossier.");
            check(review.digest().equals(r.f("reviewDigest")), "Le contenu a changé. Relancez le contrôle du dossier.");
            return;
        }
        if(old.status.equals(READY)&&r.status.equals(DRAFT)) {
            unchanged(old,r,Set.of("reviewDigest"));
            check(r.f("reviewDigest").isBlank(), "Relancez la préparation après correction.");
            return;
        }
        boolean apc=old.status.equals(READY);
        String prefix=apc?"apc":"daira";
        check(r.status.equals(apc?APC:APPROVED), "Visa APC puis visa de la daïra.");
        for(String k:List.of("authority","ref","date")) check(!r.f(prefix+k).isBlank(),"Visa : autorité, référence et date requises.");
        try { java.time.LocalDate.parse(r.f(prefix+"date")); }
        catch (RuntimeException e) { throw new IllegalArgumentException("Date du visa invalide."); }
        if(!apc) check(r.f("dairadate").compareTo(old.f("apcdate"))>=0,"Le visa de la daïra suit celui de l’APC.");
        unchanged(old,r,Set.of(prefix+"authority",prefix+"ref",prefix+"date"));
    }

    private static void unchanged(Record old,Record next,Set<String> allowed) {
        Set<String> keys=new HashSet<>(old.fields.keySet());
        keys.addAll(next.fields.keySet());
        keys.removeAll(allowed);
        check(next.title.equals(old.title)&&next.detail.equals(old.detail)
            &&keys.stream().allMatch(k->next.f(k).equals(old.f(k))),
            "La transition ne modifie pas le contenu de la version.");
    }

    private static void validateMeasure(State s, Record r, Record old) {
        Record plan=require(s,r.f("planId"),PLAN);
        check(plan.status.equals(DRAFT),"Mesures modifiables dans un brouillon.");
        int code=r.intField("code");
        check(code>=1&&code<=60&&r.id.equals(measureId(plan.id,code)), "Code de mesure invalide (1 à 60).");
        String module=ModuleCatalog.moduleForMeasure(r);
        check(module!=null&&ModuleCatalog.isModule(module), "Affectez cette mesure à un module ORSEC.");
        if(old!=null)check(old.f("planId").equals(r.f("planId"))&&old.intField("code")==code
            &&module.equals(ModuleCatalog.moduleForMeasure(old)), "Version, code et module propriétaire immuables.");
        r.put("module",module);
        check(r.f("rules").matches("[01]{10}/[01]{10}/[01]{10}"), "Matrice incomplète.");
        check((r.f("post").isBlank()||r.f("post").matches("PC0[2-6]"))
            &&!r.f("organisation").isBlank()&&!r.f("source").isBlank(), "Module, organisme et source requis.");
        for(int p=0;p<PHASES.size();p++) TichyExercise.requirements(r.f("needs"+p));
    }

    private static void validateDecision(State s, Operation op, Record r, Record old) {
        check(old==null,"Une décision est conservée dans l’historique.");
        Record e=require(s,r.f("eventId"),"EVENT"), plan=version(s,r.f("planId"));
        check(e.location.equals("Tichy")&&!Catalog.closed(e),"Choisissez un événement Tichy en cours.");
        check(plan==null||(!plan.f("template").equals("Oui")&&!plan.f("trainingOrigin").equals("Oui"))||exercise(e),"Ce modèle pédagogique est réservé aux exercices.");
        check(plan!=null&&plan.kind.equals(PLAN)&&(plan.status.equals(APPROVED)||exercise(e)&&plan.id.equals(REFERENCE)),
            "Sélectionnez un plan visé ou utilisez la référence dans un exercice.");
        Record last=latest(s,e.id);
        check(r.f("previous").equals(last==null?"":last.id),"La dernière décision a changé. Rouvrez le dossier.");
        check(last==null?r.status.equals(PRE):switch(last.status) {
            case PRE -> r.status.equals(ACTIVE)||r.status.equals(LIFT);
            case ACTIVE -> r.status.equals(LIFT);
            default -> false;
        },"Transition attendue : préalerte, lancement puis levée.");
        check(last==null||last.f("planId").equals(plan.id),"La version du plan reste attachée à l’événement.");
        check(PHASES.contains(r.f("phase"))&&HAZARDS.contains(r.f("hazard")),"Phase et aléa requis.");
        check(!r.detail.isBlank()&&!r.f("authority").isBlank()&&!r.f("reference").isBlank(),"Autorité, référence et motif requis.");
        check(!r.f("pcf").isBlank()&&!r.f("pco").isBlank()&&!r.f("logistics").isBlank(),"Indiquez le PCF, le PCO et la base logistique.");
        check(Set.of(RECOMMENDED,FULL).contains(r.f("mode")),"Choisissez le mode d’activation.");
        List<Record> selected=recommend(s,plan,r.f("phase"),r.f("hazard"),r.f("mode").equals(FULL));
        check(!selected.isEmpty()||r.status.equals(LIFT),"Aucune mesure proposée pour cette combinaison. Vérifiez le plan.");
        r.put("selected", String.join(",",selected.stream().map(m->m.f("code")).toList()))
         .put("excluded", String.join(",",measures(s,plan).stream().filter(m->selected.stream().noneMatch(x->x.id.equals(m.id))).map(m->m.f("code")).toList()))
         .put("decidedAt",Instant.ofEpochMilli(op.time)).put("exerciseId",scope(e));
    }

    static void applyDecision(State s, Record r, long time) {
        Record event=s.get(r.f("eventId"));
        if(event==null) return;
        event.put("tichyDecision",r.id).put("tichyPhase",r.f("phase")).put("tichyState",r.status);
        event.version++;
        event.updated=time;
    }

    static Record mission(Record event, Record plan, Record measure) {
        return Record.of("T6MIS-"+Domain.digest(event.id+"|"+measure.f("code")).substring(0,20),
            "MISSION", measure.title, measure.f("post"), "À AFFECTER", measure.detail, "Tichy",0,0)
            .put("eventId",event.id).put("planId",plan.id).put("measureCode",measure.f("code"))
            .put("priority","Prioritaire").put("exerciseId",scope(event)).put("training",event.f("training"))
            .put("area",event.f("area")).put("latitude",event.f("latitude")).put("longitude",event.f("longitude"));
    }
}
