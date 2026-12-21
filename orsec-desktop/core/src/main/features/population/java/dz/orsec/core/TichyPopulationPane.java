package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static dz.orsec.core.TichyUi.*;

final class TichyPopulationPane extends VBox {
    private final ClientService client;
    private final ComboBox<Record> events=recordBox(), sites=recordBox();
    private final Label situation=text("","insight");
    private final TextArea victims=output("",8),medical=output("",6),shelters=output("",6),evacuations=output("",7);

    TichyPopulationPane(Window window,Role role,ClientService client,Runnable changed,
                        Consumer<String> go, BiConsumer<String,Record> create,Consumer<Record> open){
        this.client=client;
        events.setPromptText("Choisir un événement Tichy");sites.setPromptText("Choisir un établissement ou un centre");
        var actions=row(button("Dossiers victimes",()->go.accept("Victimes")),button("Missions d’accueil / admission",()->go.accept("Missions")));
        if(canCreate("PATIENT"))actions.getChildren().add(button("Inscrire une victime",()->{
            if(events.getValue()==null) message(window,"Victimes","Sélectionnez un événement.");
            else create.accept("PATIENT",events.getValue());
        }));
        if(canCreate("EVACUATION"))actions.getChildren().add(button("Préparer une évacuation",()->{
            if(events.getValue()==null) message(window,"Évacuation","Sélectionnez un événement.");
            else create.accept("EVACUATION",events.getValue());
        }));
        var locations=row(sites,button("Ouvrir la fiche",()->{if(sites.getValue()!=null)open.accept(sites.getValue());}));
        if(canCreate("SHELTER"))locations.getChildren().add(button("Nouveau centre d’accueil",()->create.accept("SHELTER",events.getValue())));
        if(canCreate("FACILITY"))locations.getChildren().add(button("Nouvel établissement de santé",()->create.accept("FACILITY",events.getValue())));
        if(client.getState().records.values().stream().filter(r->Set.of("FACILITY","SHELTER").contains(r.kind)).anyMatch(this::canEdit))
            locations.getChildren().add(button("Vérifier la capacité",()->{
                Record site=sites.getValue();
                if(site!=null&&canEdit(site))verify(window,client,role,site,changed);
                else message(window,"Vérification","Choisissez une fiche relevant de votre module.");
            }));
        TabPane tabs=new TabPane(tab("Victimes et orientation",victims),tab("Soins et triage",medical),
            tab("Hébergement",shelters),tab("Évacuations",evacuations));
        getChildren().add(page("Parcours population · Tichy","Suivre les dossiers anonymisés, les admissions, les ordres d’évacuation et les places utilisables.",
            panel("Suivi par événement",row(events),situation,actions),tabs,panel("Établissements et centres",locations)));
        events.valueProperty().addListener((o,a,b)->display());refresh();
    }

    void refresh(){
        options(events,client.getState().byKind("EVENT").stream().filter(r->r.location.equals("Tichy")).toList(),true);
        display();
    }

    private void display(){
        State s=client.getState();Record e=events.getValue();
        String event=id(e),scope=TichyPlan.scope(e);
        List<Record> health=centres(s,"FACILITY",scope), beds=centres(s,"SHELTER",scope);
        List<Record> all=new ArrayList<>(health);all.addAll(beds);options(sites,all,false);
        List<Record> cases=s.byKind("PATIENT").stream().filter(p->!event.isBlank()&&p.f("eventId").equals(event)).toList();
        long waiting=cases.stream().filter(p->Catalog.needsDestination(s,p,"FACILITY")||Catalog.needsDestination(s,p,"SHELTER")).count();
        situation.setText(cases.size()+" dossier(s) victime · "+waiting+" à orienter · "
            +health.stream().mapToLong(r->TichyInventory.admissionPlaces(s,r)).sum()+" places d’admission · "
            +health.stream().filter(TichyInventory::triage).mapToLong(r->TichyInventory.freePlaces(s,r)).sum()+" places de triage · "
            +beds.stream().mapToLong(r->TichyInventory.freePlaces(s,r)).sum()+" places d’accueil");
        set(victims,records(cases,p->p.id+" · "+p.status+" · "+p.f("needs")
            +(p.f("triage").isBlank()?"":" · triage "+p.f("triage"))+"\n  "
            +destinations(s,p)));
        set(medical,records(health,r->site(s,r)+(r.f("specialty").isBlank()?"":" · "+r.f("specialty"))));
        set(shelters,records(beds,r->site(s,r)+"\n  Eau "+r.f("water")+" · Alimentation "+r.f("food")+" · Sanitaires "+r.f("sanitation")
            +" · Énergie "+r.f("energy")+" · Sécurité "+r.f("security")+" · Médical "+r.f("medical")+" · Lits "+r.f("beds")));
        set(evacuations,records(s.byKind("EVACUATION").stream().filter(r->r.f("eventId").equals(event)).toList(),r->{
            Record site=s.get(r.f("shelterId"));
            return r.title+" · "+r.status+" · "+r.number+"/"+r.capacity+" arrivées · "+(site==null?r.f("shelterId"):site.title)
                +"\n  Ordre "+r.f("orderRef")+" · Rassemblement "+r.f("gathering")+" · Itinéraire "+r.f("route")+" · Transport "+r.f("transport");
        }));
    }


    private boolean canCreate(String kind){
        if(client.localOnly())return ServerEngine.allowed(client.role(),kind);
        if(!Domain.KINDS.contains(kind))return false;
        Record draft=Record.of("POLICY-CHECK",kind,"Autorisation",client.role().name(),Catalog.states(kind).get(0),"","Tichy",0,0);
        return PermissionPolicy.canWrite(client.session(),client.createOperation(draft),client.getState());
    }

    private boolean canEdit(Record record){
        if(record==null)return false;
        Record existing=client.getState().get(record.id);
        if(existing==null)return canCreate(record.kind);
        return PermissionPolicy.canWrite(client.session(),client.editOperation(existing,existing.version),client.getState());
    }

    private static List<Record> centres(State state,String kind,String scope){
        return state.byKind(kind).stream().filter(r->r.location.equals("Tichy")&&TichyPlan.scope(r).equals(scope)).toList();
    }

    private static void set(TextArea a,String text){if(!text.equals(a.getText()))a.setText(text);}

    private static String site(State s,Record r){
        return r.title+" · "+(TichyExercise.centreFailure(s,r).isBlank()?TichyInventory.status(r):TichyExercise.centreFailure(s,r))+" · "+TichyInventory.freePlaces(s,r)+" libre(s)"
            +" · "+r.number+" occupée(s) / "+TichyInventory.usableCapacity(r)+" utilisable(s) / "+r.capacity+" déclarée(s)"
            +"\n  Vérification "+TichyExercise.verifiedAt(r);
    }

    private static String destinations(State state,Record victim){
        List<Record> admissions=state.byKind("ADMISSION").stream().filter(r->Catalog.ids(r.f("patientIds")).contains(victim.id)).toList();
        return admissions.isEmpty()?"Aucune admission confirmée":String.join(" · ",admissions.stream().map(a->{
            Record destination=state.get(a.f("destinationId"));
            return a.f("destinationKind")+" : "+(destination==null?a.f("destinationId"):destination.title);
        }).toList());
    }
}
