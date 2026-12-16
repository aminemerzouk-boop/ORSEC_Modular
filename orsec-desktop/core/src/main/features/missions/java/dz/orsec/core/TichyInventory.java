package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;
import java.time.Instant;
import java.util.List;
import java.util.Set;

final class TichyInventory {
    static final List<String> SERVICES = List.of("water","food","sanitation","energy","security","medical");

    static int baseStock(Record r) {
        if(Set.of("EN MAINTENANCE","HORS SERVICE").contains(r.status)) return 0;
        return r.f("confirmedStock").isBlank() ? r.capacity : r.intField("confirmedStock");
    }

    static int free(State state, Record r, String except) {
        if(TichyExercise.fails(state,r,"POM","Pompe hors service")||TichyExercise.fails(state,r,"AMB","Ambulance indisponible")) return 0;
        return Math.max(0,baseStock(r)-Catalog.used(state,r.id,except));
    }

    static boolean verified(Record r) {
        return !r.f("verifiedAt").isBlank()&&!r.f("verifiedBy").isBlank();
    }

    static int usableCapacity(Record r) {
        return r.f("usableCapacity").isBlank()?r.capacity:r.intField("usableCapacity");
    }

    static boolean triage(Record r) {
        return r.kind.equals("FACILITY")&&r.f("specialty").equals("Triage");
    }

    static int admissionPlaces(State s,Record r) {
        return r.location.equals("Tichy")&&triage(r)?0:freePlaces(s,r);
    }

    static int freePlaces(State s,Record r) {
        return TichyExercise.centreFailure(s,r).isBlank()?freePlaces(r):0;
    }

    static int freePlaces(Record r) {
        if(Set.of("FERMÉ","SATURÉ").contains(r.status)) return 0;
        if(r.location.equals("Tichy")&&(!verified(r)||!r.f("authorized").equals("Oui")
            || r.kind.equals("SHELTER")&&SERVICES.stream().filter(k->!k.equals("medical")).anyMatch(k->!r.f(k).equals("Oui")))) return 0;
        return Math.max(0,usableCapacity(r)-r.number);
    }

    static String status(Record r) {
        if(Set.of("FERMÉ","SATURÉ").contains(r.status)) return r.status;
        if(!verified(r)||!r.f("authorized").equals("Oui")) return "À vérifier";
        if(r.kind.equals("SHELTER")&&SERVICES.stream().filter(k->!k.equals("medical")).anyMatch(k->!r.f(k).equals("Oui")))
            return "Services essentiels à vérifier";
        int free=freePlaces(r);
        if(free==0) return "Complet";
        return 5L*free<=usableCapacity(r)?"Proche du maximum":"Places disponibles";
    }

    static void validate(State s, Record r, Record old) {
        if(Set.of("RESOURCE","TEAM","SHELTER","FACILITY").contains(r.kind)) {
            if(!r.f("verifiedAt").isBlank()) {
                try { Instant.parse(r.f("verifiedAt")); }
                catch(RuntimeException e) { throw new IllegalArgumentException("Date de vérification invalide."); }
                TichyPlan.check(!r.f("verifiedBy").isBlank(),"Indiquez qui a vérifié la disponibilité.");
            }
            if(r.kind.equals("RESOURCE")&&!r.f("confirmedStock").isBlank()) {
                int declared=quantity(r,"confirmedStock");
                TichyPlan.check(declared<=r.capacity&&declared>=Catalog.used(s,r.id,""),"Quantité confirmée comprise entre le stock réservé et le stock déclaré.");
                TichyPlan.check(declared==r.capacity||!r.f("unavailableReason").isBlank(),"Précisez le motif d’indisponibilité.");
            }
            if(r.kind.equals("RESOURCE")&&!r.f("plannedStock").isBlank()) quantity(r,"plannedStock");
            if(Set.of("SHELTER","FACILITY").contains(r.kind)&&!r.f("usableCapacity").isBlank()) {
                int usable=quantity(r,"usableCapacity");
                TichyPlan.check(usable>=r.number&&usable<=r.capacity,"Capacité utilisable comprise entre l’occupation et la capacité déclarée.");
            }
            if(old!=null) TichyPlan.check(TichyPlan.sameScope(r,old)&&r.f("training").equals(old.f("training")),"Le périmètre d’exercice reste attaché au dossier.");
            if(!TichyPlan.scope(r).isBlank()) {
                TichyPlan.require(s,TichyPlan.scope(r),TichyExercise.RUN);
                TichyPlan.check(r.location.equals("Tichy")&&TichyPlan.exercise(r),"Périmètre d’exercice Tichy invalide.");
            }
        }
    }

    private static int quantity(Record r,String key) {
        try {
            int n=Integer.parseInt(r.f(key));
            if(n>=0&&n<=1_000_000) return n;
        } catch(NumberFormatException ignored) {}
        throw new IllegalArgumentException("Quantité invalide : "+key);
    }
}
