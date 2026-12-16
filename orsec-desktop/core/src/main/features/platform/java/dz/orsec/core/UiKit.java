package dz.orsec.core;

import javafx.collections.ListChangeListener;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import java.util.*;

/** Shared adaptive desktop components. No fixed desktop resolution is assumed. */
public final class UiKit {
 private UiKit() {}
 public static Rectangle2D screen(Window owner) {
  if(owner!=null) { var screens=Screen.getScreensForRectangle(owner.getX(),owner.getY(),Math.max(1,owner.getWidth()),Math.max(1,owner.getHeight()));if(!screens.isEmpty())return screens.get(0).getVisualBounds(); }
  return Screen.getPrimary().getVisualBounds();
 }
 public static void dialog(Dialog<?> dialog,Window owner,double width,double height) {
  Rectangle2D bounds=screen(owner);DialogPane pane=dialog.getDialogPane();
  pane.sceneProperty().addListener((o,a,b)->{if(b!=null&&owner!=null&&owner.getScene()!=null){Object role=owner.getScene().getRoot().getProperties().get("orsec.role");if(role!=null)Appearance.apply(b,Domain.Role.parse(role.toString()));}});
  Appearance.inherit(pane,owner);pane.setPrefSize(Math.min(width,bounds.getWidth()-24),Math.min(height,bounds.getHeight()-48));
  pane.setMinSize(580,360);pane.getStyleClass().add("adaptive-dialog");dialog.setResizable(true);
  dialog.setOnShowing(e->{pane.setMaxSize(bounds.getWidth()-16,bounds.getHeight()-40);});
 }
 public static Label text(String value,String style) {Label l=new Label(value);l.setWrapText(true);l.setMinWidth(0);if(style!=null)l.getStyleClass().add(style);return l;}
 public static Button button(String text,Runnable action){Button b=new Button(text);b.setOnAction(e->action.run());return b;}
 public static VBox block(String label,Node content){VBox box=new VBox(5,text(label,"field-label"),content);box.setMinWidth(0);if(content instanceof Region r)r.setMaxWidth(Double.MAX_VALUE);return box;}
 public static HBox dates(TextField field,String label,boolean editable){Button now=button("Maintenant",()->field.setText(java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))));now.setDisable(!editable);now.setTooltip(new Tooltip(label+" à l'heure actuelle"));field.setPromptText("aaaa-mm-jj hh:mm");field.setMinWidth(80);HBox row=new HBox(6,field,now);HBox.setHgrow(field,Priority.ALWAYS);return row;}
 /** A ComboBox is retained as the value model, but only radio buttons are displayed. */
 public static FlowPane states(ComboBox<String> model){return states(model,null);}
 public static FlowPane missionStates(ComboBox<String> model){return states(model,Catalog.states("MISSION"));}
 private static FlowPane states(ComboBox<String> model,List<String> fixed){FlowPane radios=new FlowPane(7,6);radios.getStyleClass().add("state-options");Runnable rebuild=()->{radios.getChildren().clear();ToggleGroup group=new ToggleGroup();for(String value:fixed==null?model.getItems():fixed){RadioButton b=new RadioButton(Catalog.pretty(value));b.setUserData(value);b.setToggleGroup(group);b.setSelected(value.equals(model.getValue()));b.setDisable(model.isDisabled()||!model.getItems().contains(value));b.setTooltip(new Tooltip(model.getItems().contains(value)?"Choisir puis enregistrer":value.equals("TERMINÉE")?"Démarrez l’intervention avant de la terminer":"Enregistrez l’étape précédente pour poursuivre"));b.setOnAction(e->model.setValue(value));radios.getChildren().add(b);}};model.valueProperty().addListener((o,a,b)->{for(Node n:radios.getChildren())if(n instanceof RadioButton radio)radio.setSelected(Objects.equals(radio.getUserData(),b));});model.disableProperty().addListener((o,a,b)->rebuild.run());model.getItems().addListener((ListChangeListener<String>)c->rebuild.run());model.itemsProperty().addListener((o,a,b)->{b.addListener((ListChangeListener<String>)c->rebuild.run());rebuild.run();});rebuild.run();return radios;}
 public static ScrollPane listScroll(Node node){ScrollPane sc=new ScrollPane(node);sc.setFitToWidth(true);sc.setMinHeight(90);sc.setPrefHeight(160);sc.setMaxHeight(Double.MAX_VALUE);return sc;}
}
