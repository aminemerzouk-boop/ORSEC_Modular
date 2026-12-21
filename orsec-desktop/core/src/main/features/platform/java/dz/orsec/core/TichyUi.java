package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;

import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;

final class TichyUi {
    private TichyUi() {}
    static VBox page(String title,String subtitle,Node... children) {
        VBox page=new VBox(14,text(title,"page-title"),text(subtitle,"muted"));
        page.getStyleClass().addAll("page","tichy-page");
        page.getChildren().addAll(children);
        return page;
    }
    static VBox panel(String title,Node... nodes) {
        VBox panel=new VBox(9,text(title,"section-title"));
        panel.getStyleClass().add("tichy-panel");
        panel.getChildren().addAll(nodes);
        return panel;
    }
    static Label text(String value,String style) {
        Label label=new Label(value);
        label.setWrapText(true);
        if(style!=null)label.getStyleClass().add(style);
        return label;
    }
    static FlowPane row(Node... children) {return new FlowPane(8,7,children);}
    static Button button(String value,Runnable work) {Button b=new Button(value); b.setOnAction(e->work.run()); return b;}
    static TextField field(String initial) {return new TextField(initial);}
    static TextArea area(String initial,int rows) {TextArea a=new TextArea(initial);a.setPrefRowCount(rows);a.setWrapText(true);return a;}
    static TextArea output(String initial,int rows) {TextArea area=area(initial,rows);area.setEditable(false);return area;}
    static <T> ComboBox<T> combo(List<T> items,T selected) {
        ComboBox<T> box=new ComboBox<>(FXCollections.observableArrayList(items));
        box.setMaxWidth(Double.MAX_VALUE);box.setValue(selected);return box;
    }
    static ComboBox<Record> recordBox() {return combo(List.of(),null);}
    static void options(ComboBox<Record> box,List<Record> records,boolean pickFirst) {
        Record old=box.getValue();
        if(box.getItems().size()==records.size()&&java.util.stream.IntStream.range(0,records.size())
            .allMatch(i->box.getItems().get(i).id.equals(records.get(i).id)
                &&box.getItems().get(i).version==records.get(i).version))return;
        box.getItems().setAll(records);
        Record selected=old==null?null:records.stream().filter(x->x.id.equals(old.id)).findFirst().orElse(null);
        box.setValue(selected==null&&pickFirst&&!records.isEmpty()?records.get(0):selected);
    }
    static String id(Record value) {return value==null?"":value.id;}
    static String newId(String prefix) {return prefix+"-"+UUID.randomUUID().toString().substring(0,12);}
    static VBox group(String name,Node field) {return new VBox(4,text(name,"muted"),field);}
    static Tab tab(String title,Node view) {Tab tab=new Tab(title,view);tab.setClosable(false);return tab;}

    static void save(ClientService client,Role role,Record r,Record old,Runnable refresh) {
        client.perform(old==null?client.createOperation(r):client.editOperation(r,old.version));
        refresh.run();
    }

    static void message(Window owner,String title,String body) {
        Alert d=new Alert(Alert.AlertType.INFORMATION,body,ButtonType.OK);
        d.initOwner(owner);d.setHeaderText(title);
        d.getDialogPane().getStylesheets().add(TichyUi.class.getResource("retro.css").toExternalForm());
        d.getDialogPane().setPrefWidth(500);d.showAndWait();
    }

    static final class Form {
        private final Dialog<ButtonType> dialog=new Dialog<>();
        private final VBox body=new VBox(10);
        private final Label error=text("","error");
        Form(Window window,String title,Node... nodes) {
            dialog.initOwner(window);
            dialog.setTitle(title);
            dialog.setHeaderText(title);
            dialog.setResizable(true);
            VBox content=new VBox(8);
            body.getChildren().addAll(nodes);body.setPadding(new Insets(8,12,8,5));
            ScrollPane scroll=new ScrollPane(body);scroll.setFitToWidth(true);
            double maxHeight=window==null?550:Math.max(280,Math.min(550,window.getHeight()-170));
            boolean tabbed=Arrays.stream(nodes).anyMatch(TabPane.class::isInstance);
            scroll.setPrefViewportHeight(Math.min(maxHeight,tabbed?490:Math.max(165,nodes.length*65+20)));
            VBox.setVgrow(scroll,Priority.ALWAYS);
            content.getChildren().addAll(scroll,error);
            error.managedProperty().bind(error.textProperty().isNotEmpty());
            dialog.getDialogPane().setContent(content);
            double formWidth=tabbed?780:650;
            dialog.getDialogPane().setPrefWidth(window==null?formWidth:Math.min(formWidth,window.getWidth()-55));
            dialog.getDialogPane().getStyleClass().add("tichy-dialog");
            dialog.getDialogPane().getStylesheets().add(TichyUi.class.getResource("retro.css").toExternalForm());
            dialog.setOnShowing(e->Appearance.inherit(dialog.getDialogPane(),window));
        }
        void secondary(String label,Runnable action){
            ButtonType type=new ButtonType(label,ButtonBar.ButtonData.OTHER);
            dialog.getDialogPane().getButtonTypes().add(type);
            dialog.getDialogPane().lookupButton(type).addEventFilter(javafx.event.ActionEvent.ACTION,e->{
                try{action.run();}catch(RuntimeException ex){error.setText(ex.getMessage());e.consume();}
            });
        }
        void show(String action,Runnable save) {
            ButtonType submit=new ButtonType(action,ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(submit,ButtonType.CANCEL);
            dialog.getDialogPane().lookupButton(submit).addEventFilter(javafx.event.ActionEvent.ACTION,e->{
                try{save.run();}
                catch(RuntimeException ex){error.setText(Objects.toString(ex.getMessage(),"Vérifiez les champs."));e.consume();}
            });
            dialog.showAndWait();
        }
    }

    static void verify(Window owner,ClientService client,Role role,Record old,Runnable refresh) {
        Record r=old.copy();
        boolean resource=r.kind.equals("RESOURCE"),team=r.kind.equals("TEAM");
        TextField by=field(r.f("verifiedBy")), actual=field(resource?
            (r.f("confirmedStock").isBlank()?Integer.toString(r.capacity):r.f("confirmedStock")):Integer.toString(TichyInventory.usableCapacity(r)));
        TextField planned=field(r.f("plannedStock")),supplier=field(r.f("supplier")),reason=field(r.f("unavailableReason"));
        ComboBox<String> authorized=combo(List.of("Oui","Non"),r.f("authorized").equals("Oui")?"Oui":"Non");
        List<Node> nodes=new ArrayList<>(List.of(group("Vérifié par · nom ou indicatif",by)));
        if(resource)nodes.addAll(List.of(group("Quantité prévue par le plan · facultative",planned),
            group("Quantité actuellement utilisable (réservations comprises)",actual),group("Organisme fournisseur",supplier),
            group("Motif d’indisponibilité",reason)));
        else if(!team)nodes.addAll(List.of(group("Capacité utilisable, occupants compris",actual),group("Ouverture autorisée",authorized)));
        new Form(owner,"Vérifier · "+r.title,nodes.toArray(Node[]::new)).show("Enregistrer",()->{
            TichyPlan.check(!by.getText().isBlank(),"Indiquez le vérificateur.");
            r.put("verifiedBy",by.getText().trim()).put("verifiedAt",Instant.now());
            if(resource)r.put("confirmedStock",actual.getText().trim()).put("plannedStock",planned.getText().trim())
                .put("supplier",supplier.getText().trim()).put("unavailableReason",reason.getText().trim());
            else if(!team)r.put("usableCapacity",actual.getText().trim()).put("authorized",authorized.getValue());
            String error=ServerEngine.validateDraft(client.getState(),client,r,false);
            TichyPlan.check(error.isBlank(),error);
            save(client,role,r,old,refresh);
        });
    }

    static String records(List<Record> list,Function<Record,String> formatter) {
        return TichyExercise.join(list.stream().map(formatter).toList());
    }
}
