package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;

import java.util.*;

import static dz.orsec.core.TichyUi.*;

final class TichyAlertPane extends VBox {
    private final Window window;
    private final ClientService client;
    private final Role role;
    private final Runnable changed;
    private final ComboBox<Record> alerts=recordBox();
    private final Label tracking=text("","hint"),info=text("","muted");
    private final TextArea detail=output("",5);
    private final Button open,ack,depart,arrive,edit,send,lift,contact;

    TichyAlertPane(Window window,Role role,ClientService client,Runnable changed,Runnable legacy){
        this.window=window;this.role=role;this.client=client;this.changed=changed;
        alerts.setId("tichy-alerts");
        edit=button("Modifier le brouillon",()->edit(alerts.getValue()));
        send=button("Diffuser sur le réseau local",()->transition(TichyAlerts.ACTIVE));
        lift=button("Lever l’alerte",()->transition(TichyAlerts.CLOSED));
        contact=button("Relance, échec ou suppléant",this::contact);
        open=button("Ouvrir la consigne",()->receipt("LU"));
        ack=button("Accuser réception",()->receipt("ACCUSÉ"));
        depart=button("Confirmer le départ",()->receipt("PARTI"));
        arrive=button("Confirmer l’arrivée",()->receipt("ARRIVÉ"));
        FlowPane actions=isCommandModule()?row(button("Créer un brouillon",()->edit(null)),edit,send,contact,lift)
            :row(open,ack,depart,arrive);
        getChildren().add(page("Alertes et mobilisation · Tichy",
            "Suivre la réception applicative, la lecture, l’accusé de réception, le départ et l’arrivée.",
            panel("Suivi par destinataire",row(alerts),info,tracking,actions,detail),
            row(button("Ouvrir les alertes historiques",legacy))));
        alerts.valueProperty().addListener((o,a,b)->display());
        refresh();
    }

    void refresh(){
        State s=client.getState();
        options(alerts,s.byKind("ALERT").stream().filter(TichyAlerts::tracked).filter(r->
            isCommandModule()||(!r.status.equals(TichyAlerts.DRAFT)&&Communications.recipients(r).contains(role.name()))).toList(),true);
        display();
    }

    private void display(){
        Record a=alerts.getValue();State s=client.getState();
        boolean draft=a!=null&&a.status.equals(TichyAlerts.DRAFT),active=a!=null&&a.status.equals(TichyAlerts.ACTIVE);
        edit.setDisable(!draft);send.setDisable(!draft);lift.setDisable(!active);contact.setDisable(!active);
        Record m=a==null?null:s.get(TichyAlerts.messageId(a));
        boolean addressed=m!=null&&Communications.recipients(m).contains(role.name());
        open.setDisable(!addressed||!Communications.has(s,m,role,"REÇU")||Communications.has(s,m,role,"LU"));
        ack.setDisable(!addressed||!Communications.has(s,m,role,"LU")||Communications.has(s,m,role,"ACCUSÉ"));
        depart.setDisable(!active||!addressed||!Communications.has(s,m,role,"ACCUSÉ")||Communications.has(s,m,role,"PARTI"));
        arrive.setDisable(!active||!addressed||!Communications.has(s,m,role,"PARTI")||Communications.has(s,m,role,"ARRIVÉ"));
        if(a==null){
            info.setText("Aucune alerte Tichy disponible.");tracking.setText("");detail.clear();
            return;
        }
        info.setText(a.status+" · "+a.f("eventId")+" · "+a.f("priority")+" · Relance après "+a.f("remindMinutes")+" min"
            +(TichyPlan.scope(a).isBlank()?"":" · EXERCICE"));
        List<String> lines=TichyAlerts.tracking(s,a);
        if(!isCommandModule())lines=lines.stream().filter(line->line.contains(" · "+role.name()+" · ")).toList();
        tracking.setText(String.join("\n",lines));
        String content=isCommandModule()||addressed&&Communications.has(s,m,role,"LU")?a.detail:"Ouvrez la consigne pour commencer le suivi.";
        if(!content.equals(detail.getText()))detail.setText(content);
    }

    private void edit(Record old){
        State s=client.getState();
        Record r=old==null?TichyPlan.record(newId("T6AL"),"ALERT","",TichyAlerts.DRAFT,"")
            .put("tracking","Tichy").put("priority","Urgente").put("remindMinutes",5):old.copy();
        TextField title=field(r.title),delay=field(r.f("remindMinutes")),deputy=field(r.f("deputy"));
        TextArea order=area(r.detail,4);
        ComboBox<Record> events=recordBox();
        options(events,s.byKind("EVENT").stream().filter(e->e.location.equals("Tichy")&&!Catalog.closed(e)).toList(),true);
        if(old!=null)events.setValue(s.get(r.f("eventId")));
        ComboBox<String> priority=combo(Catalog.PRIORITIES,r.f("priority"));
        Set<String> sent=Communications.recipients(r);
        Set<String> targets=new LinkedHashSet<>(sent);
        FlowPane recipients=row();
        for(Role target:Role.values()){
            if(target==role)continue;
            CheckBox c=new CheckBox(target.name()+" · "+target.title);c.setSelected(sent.contains(target.name()));
            c.setOnAction(e->{if(c.isSelected())targets.add(target.name());else targets.remove(target.name());});
            recipients.getChildren().add(c);
        }
        new Form(window,"Alerte Tichy",group("Événement",events),group("Objet",title),group("Destinataires applicatifs",recipients),
            group("Consigne",order),group("Priorité",priority),group("Délai de relance (minutes)",delay),
            group("Suppléant ou canal de relève",deputy)).show("Enregistrer le brouillon",()->{
                r.title=title.getText().trim();r.detail=order.getText();
                r.put("eventId",id(events.getValue())).put("recipients",String.join(",",targets))
                    .put("priority",priority.getValue()).put("remindMinutes",Integer.parseInt(delay.getText().trim())).put("deputy",deputy.getText());
                commit(r,old);
                alerts.setValue(client.getState().get(r.id));
            });
    }

    private void transition(String status){
        Record old=alerts.getValue();
        if(old==null)return;
        new Form(window,status.equals(TichyAlerts.ACTIVE)?"Diffuser l’alerte":"Lever l’alerte",
            text(old.title+" · "+String.join(", ",Communications.recipients(old)),"hint"))
            .show(status.equals(TichyAlerts.ACTIVE)?"Diffuser":"Lever",()->{
                Record r=old.copy();r.status=status;commit(r,old);
            });
    }

    private void receipt(String stage){
        try {
            Record m=client.getState().get(TichyAlerts.messageId(alerts.getValue()));
            client.receipt(m,stage);changed.run();
        }catch(RuntimeException e){message(window,"Suivi d’alerte",e.getMessage());}
    }

    private void contact(){
        Record a=alerts.getValue();if(a==null)return;
        ComboBox<String> recipient=combo(new ArrayList<>(Communications.recipients(a)),null);
        if(!recipient.getItems().isEmpty())recipient.setValue(recipient.getItems().get(0));
        ComboBox<String> action=combo(TichyAlerts.CONTACTS,"RELANCE");
        ComboBox<String> relay=combo(List.of("Aucun","PC02","PC03","PC04","PC05","PC06","PC07"),"Aucun");
        TextArea note=area(a.f("deputy"),3);
        new Form(window,"Consigner un contact",group("Destinataire de l’alerte",recipient),group("Action",action),
            group("Observation, canal ou suppléant",note),group("Relais applicatif du suppléant, selon le cas",relay))
            .show("Consigner",()->{
                String target=recipient.getValue();String status=action.getValue();
                Record log=TichyPlan.record(newId("T6CONTACT"),TichyAlerts.CONTACT,a.title+" · "+target,status,note.getText())
                    .put("alertId",a.id).put("recipient",target);
                commit(log,null);
                String sendTo=status.equals("RELANCE")?target:status.equals("SUPPLÉANT CONTACTÉ")?relay.getValue():"Aucun";
                if(!sendTo.equals("Aucun")){
                    Record m=TichyPlan.record(newId("T6REL"),"MESSAGE","Relance · "+a.title,"ENVOYÉ",a.detail+"\n"+note.getText())
                        .put("recipients",sendTo).put("eventId",a.f("eventId")).put("category","Relance d’alerte")
                        .put("priority",a.f("priority")).put("reminderOf",TichyAlerts.messageId(a)).put("ackRequired","Oui");
                    commit(m,null);
                }
            });
    }

    private boolean isCommandModule(){return client.moduleCode().equals(ModuleCatalog.GENERAL_SECRETARIAT);}

    private void commit(Record r,Record old){
        TichyPlan.check(!r.title.isBlank(),"Indiquez un objet.");
        String error=ServerEngine.validateDraft(client.getState(),client,r,old==null);
        TichyPlan.check(error.isBlank(),error);
        save(client,role,r,old,changed);
    }
}
