package dz.orsec.core;
import dz.orsec.core.Domain.*;import dz.orsec.core.Domain.Record;
import javafx.scene.Node;import javafx.collections.*;import javafx.geometry.*;import javafx.scene.control.*;import javafx.scene.layout.*;
import java.util.*;import java.util.function.*;

/** Assignments stay inside the mission; lists virtualize large inventories. */
final class AssignmentPane extends VBox {
 private final Role role;private final Supplier<State> current;private final String missionId;private final Runnable changed;
 private final Set<String> selected=new LinkedHashSet<>();private final Map<String,Integer> quantities=new LinkedHashMap<>();
 final ListView<Record> teams=new ListView<>(),resources=new ListView<>();private final Label total=new Label();private boolean loading;
 AssignmentPane(Role role,Supplier<State> state,Record mission,Runnable changed){super(10);this.role=role;current=state;missionId=mission.id;this.changed=changed;setPadding(new Insets(14));
  teams.setMinHeight(50);resources.setMinHeight(50);getChildren().addAll(UiKit.text("Affectez vos équipes et réservez les quantités nécessaires. Les disponibilités sont vérifiées lors de l'enregistrement.","hint"),total);
  teams.setCellFactory(v->new ListCell<>(){protected void updateItem(Record t,boolean empty){super.updateItem(t,empty);setText(null);setGraphic(null);if(empty||t==null)return;CheckBox c=new CheckBox(t.title+"\n"+t.number+" personnes · "+t.f("specialty")+" · "+t.status);c.setWrapText(true);c.setSelected(selected.contains(t.id));c.setDisable(!c.isSelected()&&(Catalog.teamBusy(current.get(),t.id,missionId)||t.status.equals("INDISPONIBLE")));c.setOnAction(e->{if(c.isSelected())selected.add(t.id);else selected.remove(t.id);touch();});setGraphic(c);}});
  resources.setCellFactory(v->new ListCell<>(){protected void updateItem(Record r,boolean empty){super.updateItem(r,empty);setText(null);setGraphic(null);if(empty||r==null)return;int free=TichyInventory.free(current.get(),r,missionId);if(Set.of("EN MAINTENANCE","HORS SERVICE").contains(r.status))free=0;Spinner<Integer> q=new Spinner<>(0,Math.max(free,quantities.getOrDefault(r.id,0)),quantities.getOrDefault(r.id,0));q.setEditable(false);q.setPrefWidth(88);q.setMinWidth(80);Label label=UiKit.text(r.title+"\n"+free+" / "+r.capacity+" disponibles",null);HBox row=new HBox(10,q,label);row.setAlignment(Pos.CENTER_LEFT);q.valueProperty().addListener((o,a,b)->{quantities.put(r.id,b);touch();});setGraphic(row);}});
  VBox left=new VBox(8,UiKit.text("ÉQUIPES","eyebrow"),teams),right=new VBox(8,UiKit.text("MOYENS · QUANTITÉS","eyebrow"),resources);VBox.setVgrow(teams,Priority.ALWAYS);VBox.setVgrow(resources,Priority.ALWAYS);left.setMinSize(0,0);right.setMinSize(0,0);SplitPane split=new SplitPane(left,right);split.setDividerPositions(.5);VBox.setVgrow(split,Priority.ALWAYS);getChildren().add(split);Button demo=UiKit.button("Préremplir équipes et moyens du scénario",()->{Record m=current.get().get(missionId);if(m!=null){load(FireDemo.presetAssignments(m,current.get()));touch();}});demo.setId("demo-assignments");DemoMode.bind(demo);getChildren().add(demo);widthProperty().addListener((o,a,b)->split.setOrientation(b.doubleValue()<720?Orientation.VERTICAL:Orientation.HORIZONTAL));load(mission);
 }
 void load(Record mission){loading=true;selected.clear();selected.addAll(Catalog.ids(mission.f("teams")));quantities.clear();quantities.putAll(Catalog.allocations(mission));refresh();loading=false;updateTotal();}
 void refresh(){State s=current.get();Node n=lookup("#demo-assignments");Record saved=s.get(missionId);if(n instanceof Button b){boolean done=saved!=null&&!saved.f("teams").isBlank();b.setDisable(done);b.setText(done?"✓ Affectation enregistrée":"Préremplir équipes et moyens du scénario");}teams.setItems(FXCollections.observableArrayList(s.byKind("TEAM").stream().filter(r->r.owner.equals(role.name())&&TichyPlan.sameScope(r,saved)).toList()));resources.setItems(FXCollections.observableArrayList(s.byKind("RESOURCE").stream().filter(r->r.owner.equals(role.name())&&TichyPlan.sameScope(r,saved)).toList()));}
 private void updateTotal(){total.setText(selected.size()+" équipe(s) · "+quantities.values().stream().mapToInt(Integer::intValue).sum()+" unité(s) réservées");}
 private void touch(){updateTotal();if(!loading)changed.run();}
 boolean hasTeams(){return !selected.isEmpty();}
 void apply(Record record){record.put("teams",String.join(",",selected));record.put("resources",String.join(",",quantities.entrySet().stream().filter(e->e.getValue()>0).map(e->e.getKey()+":"+e.getValue()).toList()));}
}
