package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import javafx.collections.FXCollections;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;
import java.util.*;
import java.util.function.Function;
import static dz.orsec.core.TichyUi.*;

final class CaseAssignmentPane extends VBox {
    private final Window window;
    private final Role role;
    private final ClientService client;
    private final String missionId;
    private final Runnable changed;
    private final TableView<Record> cases=new TableView<>();
    private final ComboBox<Record> team=recordBox();
    private final Label status=text("","hint");
    CaseAssignmentPane(Window window,Role role,ClientService client,Record mission,Runnable changed){
        super(10);this.window=window;this.role=role;this.client=client;this.missionId=mission.id;this.changed=changed;
        setPadding(new javafx.geometry.Insets(12));
        cases.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        col("Cas",r->r.id,160);col("Besoin",r->r.f("needs"),130);
        col("Équipe chargée de ce circuit",r->{
            Record a=CaseAssignments.assignment(client.getState(),missionId,r.id);
            Record t=a==null?null:client.getState().get(a.f("teamId"));
            return a==null||!a.status.equals("AFFECTÉ")?"À affecter":t==null?a.f("teamId"):t.title;
        },250);
        col("Suivi",r->r.status,130);
        cases.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(cases,Priority.ALWAYS);
        getChildren().addAll(text("Répartir les victimes entre les équipes de la mission","section-title"),
            text("Sélectionnez les cas avec Ctrl ou Maj, puis choisissez une équipe déjà affectée à cette mission.","muted"),
            cases,status);
        if(role==Role.PC01||role.name().equals(mission.owner))
            getChildren().add(row(team,button("Affecter les cas sélectionnés",()->assign(false)),
                button("Libérer les cas sélectionnés",()->assign(true))));
        refresh();
    }
    private void col(String title,Function<Record,String> value,int width){
        TableColumn<Record,String> c=new TableColumn<>(title);c.setPrefWidth(width);
        c.setCellValueFactory(row->new SimpleStringProperty(value.apply(row.getValue())));cases.getColumns().add(c);
    }
    void refresh(){
        State s=client.getState();Record mission=s.get(missionId);
        if(mission==null)return;
        Set<String> scope=Catalog.ids(mission.f("patientIds"));
        List<String> selected=cases.getSelectionModel().getSelectedItems().stream().map(r->r.id).toList();
        List<Record> rows=s.byKind("PATIENT").stream().filter(r->r.f("eventId").equals(mission.f("eventId"))
            &&(scope.isEmpty()||scope.contains(r.id)))
            .filter(r->!mission.owner.equals("PC04")&&!mission.owner.equals("PC06")
                ||Catalog.inCircuit(r,mission.owner.equals("PC04")?"FACILITY":"SHELTER")).toList();
        cases.getItems().setAll(rows);
        for(int i=0;i<rows.size();i++)if(selected.contains(rows.get(i).id))cases.getSelectionModel().select(i);
        options(team,s.byKind("TEAM").stream().filter(r->Catalog.ids(mission.f("teams")).contains(r.id)).toList(),true);
        long assigned=rows.stream().filter(r->{
            Record a=CaseAssignments.assignment(s,missionId,r.id);return a!=null&&a.status.equals("AFFECTÉ");
        }).count();
        status.setText(assigned+" cas affectés / "+rows.size()+" cas du circuit · "+team.getItems().size()+" équipes affectées à la mission");
    }
    private void assign(boolean release){
        try{
            List<Record> selected=List.copyOf(cases.getSelectionModel().getSelectedItems());
            TichyPlan.check(!selected.isEmpty(),"Sélectionnez au moins un cas.");
            TichyPlan.check(release||team.getValue()!=null,"Affectez d’abord une équipe à la mission.");
            for(Record victim:selected){
                State s=client.getState();Record old=CaseAssignments.assignment(s,missionId,victim.id);
                Record link=Record.of(CaseAssignments.id(missionId,victim.id),CaseAssignments.KIND,"Affectation · "+victim.id,
                    role.name(),release?"LIBÉRÉ":"AFFECTÉ","","Tichy",0,0)
                    .put("missionId",missionId).put("patientId",victim.id).put("teamId",release?"":team.getValue().id);
                String error=ServerEngine.validateDraft(s,role,link,old==null);
                TichyPlan.check(error.isBlank(),error);
                client.perform(old==null?Operation.create(role,link):Operation.edit(role,link,old.version));
            }
            changed.run();refresh();
        }catch(RuntimeException e){message(window,"Répartition des cas",e.getMessage());}
    }
}
