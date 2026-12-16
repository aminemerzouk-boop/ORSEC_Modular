package dz.orsec.core;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import dz.orsec.core.Domain.Record;
/** Shared vocabulary, links and map anchors; validation also runs on the server. */
public final class Catalog {
 private Catalog(){}
 public static final List<String> TYPES=List.of("Inondation","Incendie","Séisme","Glissement de terrain","Accident industriel","Accident routier majeur","Explosion","Pollution","Épidémie","Rupture d'infrastructure","Catastrophe climatique","Incident maritime","Incident ferroviaire","Incident aérien","Autre événement majeur");
 public static final List<String> PRIORITIES=List.of("Normale","Prioritaire","Urgente","Critique");
 public static final List<String> PHASES=List.of("Prévention","Préparation","Alerte","Intervention","Planification","Stabilisation","Retour à la normale","Retour d'expérience");
 public static final List<String> SEVERITIES=List.of("0 · Situation normale","1 · Incident mineur","2 · Incident significatif","3 · Crise locale","4 · Crise majeure","5 · Catastrophe majeure");
 public static final Map<String,double[]> COMMUNES=new LinkedHashMap<>();
 static{try(var r=new BufferedReader(new InputStreamReader(Catalog.class.getResourceAsStream("/dz/orsec/core/map/communes.csv"),StandardCharsets.UTF_8))){r.readLine();String l;while((l=r.readLine())!=null){String[] p=l.split(";");COMMUNES.put(p[0],new double[]{Double.parseDouble(p[1]),Double.parseDouble(p[2])});}}catch(Exception e){throw new ExceptionInInitializerError(e);}}
 public static List<String> states(String k){return switch(k){
 case ServiceRegister.KIND->ServiceRegister.STATES;
 case "REPORT"->List.of("NON_VÉRIFIÉ","CONFIRMÉ","REJETÉ");
 case "EVENT"->List.of("SURVEILLANCE","ACTIF","STABILISÉ","CLOS");
 case "MISSION"->List.of("À AFFECTER","AFFECTÉE","ACCEPTÉE","EN PRÉPARATION","EN COURS","SUSPENDUE","TERMINÉE","ANNULÉE");
 case "TEAM"->List.of("DISPONIBLE","RÉSERVÉ","EN MISSION","INDISPONIBLE");
 case "PERSON"->List.of("DISPONIBLE","INDISPONIBLE");
 case "RESOURCE"->List.of("DISPONIBLE","RÉSERVÉ","EN MISSION","EN MAINTENANCE","HORS SERVICE");
 case "ROAD"->List.of("OUVERTE","RESTREINTE","BLOQUÉE","INCONNUE");
 case "FACILITY"->List.of("OUVERT","SATURÉ","FERMÉ");
 case "SHELTER"->List.of("PRÊT","OUVERT","SATURÉ","FERMÉ");
 case "PATIENT"->List.of("À PRENDRE EN CHARGE","PRIS EN CHARGE","TRANSPORTÉ","HOSPITALISÉ","SORTI");
 case "ADMISSION"->List.of("CONFIRMÉE","ANNULÉE");
 case "EVACUATION"->List.of("PLANIFIÉE","EN COURS","TERMINÉE","ANNULÉE");
 case "PLAN"->List.of("BROUILLON","APPROUVÉ","ARCHIVÉ");
 case CaseAssignments.KIND->List.of("AFFECTÉ","LIBÉRÉ");
 case "ALERT"->List.of("ACTIVE","LEVÉE","BROUILLON");
 case TichyPlan.PLAN->TichyPlan.STATUSES; case TichyPlan.MEASURE->List.of("EN SERVICE","RETIRÉE");
 case TichyPlan.DECISION->TichyPlan.DECISIONS; case TichyExercise.RUN->TichyExercise.RUN_STATES;
 case TichyExercise.CHECK->List.of("COMPLET","MANQUANT"); case TichyExercise.REVIEW->TichyExercise.REVIEW_STATES;
 case TichyAlerts.CONTACT->TichyAlerts.CONTACTS; case TichyGeo.FEATURE->TichyGeo.STATES;
 case "MESSAGE"->List.of("ENVOYÉ","LU");
 case HumanitarianWorkspace.TASK_KIND->HumanitarianWorkspace.TASK_STATES;
 case HumanitarianWorkspace.UPDATE_KIND->List.of("ENREGISTRÉ");
 case "AUDIT_CORRECTION"->List.of("ENREGISTRÉ");
 case "RECEIPT"->TichyAlerts.STAGES;case "EXERCISE"->List.of("ACTIVE","PAUSE","TERMINÉ","ARRÊTÉ");case "EXERCISE_ACK"->List.of("PRÊT");
 default->List.of("SIGNALÉ","VÉRIFIÉ");};}
 public static boolean closed(Record r){return Set.of("TERMINÉE","ANNULÉE","CLOS","LEVÉE").contains(r.status);}
 public static Set<String> ids(String csv){var s=new LinkedHashSet<String>();for(String x:csv.split(","))if(!x.isBlank())s.add(x.trim());return s;}
 public static Map<String,Integer> allocations(Record r){Map<String,Integer> m=new LinkedHashMap<>();for(String x:r.f("resources").split(",")){if(x.isBlank())continue;String[] p=x.split(":");try{m.put(p[0],p.length==2?Integer.parseInt(p[1]):1);}catch(Exception e){throw new IllegalArgumentException("Quantité de ressource invalide");}}return m;}
 public static String pretty(String s){return s.replace('_',' ');}
 public static String kindName(String k){return switch(k){case ServiceRegister.KIND->"Entrée de service";case TerritoryAtlas.NOTE->"Objet cartographique";case "REPORT"->"Signalement";case "EVENT"->"Événement";case "MISSION"->"Mission";case "TEAM"->"Équipe";case "PERSON"->"Intervenant";case "RESOURCE"->"Ressource";case "ROAD"->"Axe routier";case "FACILITY"->"Établissement de santé";case "SHELTER"->"Centre d'accueil";case "PATIENT"->"Prise en charge anonymisée";case "ADMISSION"->"Admission / accueil";case "RECEIPT"->"Accusé de transmission";case "EXERCISE"->"Exercice partagé";case "EXERCISE_ACK"->"Présence exercice";case "EVACUATION"->"Évacuation";case "PLAN"->"Plan d'urgence";case CaseAssignments.KIND->"Affectation de victime";
 case HumanitarianWorkspace.TASK_KIND->"Tâche humanitaire ORSEC 05";case HumanitarianWorkspace.UPDATE_KIND->"Compte rendu partenaire";case "AUDIT_CORRECTION"->"Rectification d’audit";
 case "ALERT"->"Alerte";case "MESSAGE"->"Communication";default->"Repère";};}
 public static int used(Domain.State s,String id,String except){return s.byKind("MISSION").stream().filter(m->!m.id.equals(except)&&!closed(m)).mapToInt(m->allocations(m).getOrDefault(id,0)).sum();}
 public static boolean teamBusy(Domain.State s,String id,String except){return s.byKind("MISSION").stream().anyMatch(m->!m.id.equals(except)&&!closed(m)&&ids(m.f("teams")).contains(id));}
 public static boolean transition(String from,String to){if(from.equals(to))return true;return switch(from){
 case "À AFFECTER"->Set.of("AFFECTÉE","ANNULÉE").contains(to);
 case "AFFECTÉE"->Set.of("ACCEPTÉE","EN PRÉPARATION","SUSPENDUE","ANNULÉE").contains(to);
 case "ACCEPTÉE"->Set.of("EN PRÉPARATION","EN COURS","SUSPENDUE","ANNULÉE").contains(to);
 case "EN PRÉPARATION"->Set.of("EN COURS","SUSPENDUE","ANNULÉE").contains(to);
 case "EN COURS"->Set.of("SUSPENDUE","TERMINÉE","ANNULÉE").contains(to);
 case "SUSPENDUE"->Set.of("AFFECTÉE","EN PRÉPARATION","EN COURS","ANNULÉE").contains(to);
 default->false;};}
 public static boolean inCircuit(Record victim,String destinationKind){String needs=victim.f("needs").toLowerCase(Locale.ROOT);return destinationKind.equals("FACILITY")?needs.contains("santé"):needs.contains("hébergement");}
 public static boolean needsDestination(Domain.State state,Record victim,String kind){String needs=victim.f("needs").toLowerCase(java.util.Locale.ROOT);boolean requested=needs.equals("à évaluer")||(kind.equals("FACILITY")?needs.contains("santé"):needs.contains("hébergement"));return requested&&state.byKind("ADMISSION").stream().noneMatch(a->a.f("destinationKind").equals(kind)&&Catalog.ids(a.f("patientIds")).contains(victim.id));}

}
