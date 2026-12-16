package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.time.*;
import java.util.*;

final class TichyAlerts {
    static final String DRAFT="BROUILLON", ACTIVE="ACTIVE", CLOSED="LEVÉE";
    static final String CONTACT="TICHY_CONTACT";
    static final List<String> STAGES=List.of("REÇU","LU","ACCUSÉ","PARTI","ARRIVÉ");
    static final List<String> CONTACTS=List.of("CONTACT ÉCHOUÉ","SUPPLÉANT CONTACTÉ","RELANCE");

    static boolean tracked(Record r) { return r.kind.equals("ALERT")&&r.f("tracking").equals("Tichy"); }
    static String messageId(Record r) { return "T6MSG-"+Domain.digest(r.id).substring(0,24); }

    static Record sent(Record alert,long now) {
        Record message=Record.of(messageId(alert),"MESSAGE",alert.title,alert.owner,"ENVOYÉ",alert.detail,alert.location,0,0)
            .put("recipients",alert.f("recipients")).put("alertId",alert.id).put("eventId",alert.f("eventId"))
            .put("ackRequired","Oui").put("dueAt",alert.f("dueAt")).put("priority",alert.f("priority"))
            .put("category","Alerte ORSEC").put("exerciseId",TichyPlan.scope(alert));
        message.updated=now;
        return message;
    }

    static void validate(State state,Record r,Record old) {
        if(r.kind.equals("ALERT")&&old!=null) TichyPlan.check(tracked(r)==tracked(old),"Type d’alerte immuable.");
        if(tracked(r)) {
            Record event=TichyPlan.require(state,r.f("eventId"),"EVENT");
            TichyPlan.check(event.location.equals("Tichy")&&(!Catalog.closed(event)||r.status.equals(CLOSED)),"Choisissez un événement Tichy en cours.");
            TichyPlan.check(r.owner.equals("PC01")&&!r.detail.isBlank()&&Catalog.PRIORITIES.contains(r.f("priority")),"Émetteur, consigne et priorité requis.");
            TichyPlan.check(!Communications.recipients(r).isEmpty(),"Sélectionnez les destinataires.");
            for(String recipient:Communications.recipients(r)) Role.valueOf(recipient);
            int minutes=r.intField("remindMinutes");
            TichyPlan.check(minutes>=1&&minutes<=1440,"Délai de relance de 1 à 1440 minutes.");
            if(old==null) TichyPlan.check(r.status.equals(DRAFT),"Créez d’abord un brouillon.");
            else if(!old.status.equals(DRAFT)) {
                TichyPlan.check(old.status.equals(ACTIVE)&&r.status.equals(CLOSED),"Alerte diffusée figée. Un rectificatif peut être envoyé.");
                TichyPlan.check(r.title.equals(old.title)&&r.detail.equals(old.detail)&&r.fields.equals(old.fields),"Les données de diffusion restent dans l’historique.");
            } else TichyPlan.check(Set.of(DRAFT,ACTIVE).contains(r.status),"Transition d’alerte invalide.");
            r.put("exerciseId",TichyPlan.scope(event));
        }
        if(r.kind.equals(CONTACT)) {
            Record alert=TichyPlan.require(state,r.f("alertId"),"ALERT");
            TichyPlan.check(old==null&&tracked(alert)&&alert.status.equals(ACTIVE)
                &&Communications.recipients(alert).contains(r.f("recipient"))&&!r.detail.isBlank(),"Destinataire actif et observation requis.");
            r.put("eventId",alert.f("eventId")).put("exerciseId",TichyPlan.scope(alert));
        }
    }

    static void apply(State state,Record r,Record old,long time) {
        if(tracked(r)&&r.status.equals(ACTIVE)&&(old==null||old.status.equals(DRAFT))) {
            r.put("sentAt",Instant.ofEpochMilli(time));
            r.put("dueAt",LocalDateTime.ofInstant(Instant.ofEpochMilli(time),ZoneId.systemDefault()).plusMinutes(r.intField("remindMinutes")));
            state.records.put(messageId(r),sent(r,time));
        }
    }

    static List<String> tracking(State s,Record alert) {
        Record m=s.get(messageId(alert));
        List<String> result=new ArrayList<>();
        if(m==null) return List.of(alert.title+" · Brouillon");
        for(String recipient:Communications.recipients(m)) {
            Role role=Role.valueOf(recipient);
            String status="ENVOYÉ / EN FILE";
            String ack="",arrival="";
            for(String stage:STAGES) {
                Record rec=s.get(Communications.receiptId(m.id,role,stage));
                if(rec==null) continue;
                status=stage+" à "+at(rec.updated);
                if(stage.equals("ACCUSÉ")) ack=duration(m.updated,rec.updated);
                if(stage.equals("ARRIVÉ")) arrival=duration(m.updated,rec.updated);
            }
            boolean due=System.currentTimeMillis()-m.updated>=alert.intField("remindMinutes")*60_000L;
            if(alert.status.equals(ACTIVE)&&due&&ack.isBlank()) status+=" · RELANCE DUE";
            String contact=s.byKind(CONTACT).stream().filter(c->c.f("alertId").equals(alert.id)&&c.f("recipient").equals(recipient))
                .reduce((a,b)->b).map(r->" · "+r.status+" : "+r.detail).orElse("");
            result.add(alert.title+" · "+recipient+" · "+status+(ack.isBlank()?"":" · accusé "+ack)
                +(arrival.isBlank()?"":" · arrivée "+arrival)+contact);
        }
        return result;
    }

    private static String at(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis),ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm:ss"));
    }

    private static String duration(long start,long finish) {
        long sec=Math.max(0,(finish-start)/1000);
        return sec/60+" min "+String.format("%02d",sec%60)+" s";
    }
}
