package dz.orsec.core;

import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Operation;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;

import javax.imageio.ImageIO;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

public final class TichySprint6UiTest {
    private static int checks;

    public static void main(String[] args)throws Exception{
        System.setProperty("orsec.demo","false");
        System.setProperty("user.home",Files.createTempDirectory("orsec-tichy-ui-").toString());
        ClientService client=new ClientService(Role.PC01);
        AtomicReference<Stage> stage=new AtomicReference<>();
        AtomicReference<StackPane> root=new AtomicReference<>();
        Platform.startup(()->Platform.setImplicitExit(false));
        try{
            fx(()->{
                Stage window=new Stage();Stage within=window;
                StackPane shell=new StackPane();
                Scene scene=new Scene(shell,1120,820);
                scene.getStylesheets().add(TichySprint6UiTest.class.getResource("retro.css").toExternalForm());
                window.setScene(scene);window.show();stage.set(window);root.set(shell);
                TichyAssistantPane pane=new TichyAssistantPane(within,Role.PC01,client,()->{},x->{},r->{},(x,r)->{},()->{},true,"",id->{});
                shell.getChildren().setAll(pane);
                yes(find(pane,"Ouvrir les exercices historiques")!=null,"guided Tichy exercise has a route to historical simulations");
                Platform.runLater(()->find(pane,"Nouvel exercice").fire());
            });
            fx(()->{
                DialogPane dialog=dialog(stage.get());
                yes(dialog.getHeaderText().contains("scénario"),"scenario editor opens");
                find(dialog,"Démarrer").fire();
            });
            fx(()->{
                TichyAssistantPane pane=(TichyAssistantPane)root.get().getChildren().get(0);pane.refresh();
                yes(client.getState().byKind(TichyExercise.RUN).size()==1,"scenario form saves into the local client");
                yes(pane.lookupAll(".label").stream().anyMatch(n->n instanceof Label l&&l.getText().contains("40 places à couvrir")),"simulation shows the shortage");
                snapshot(stage.get(),"assistant");
                Platform.runLater(()->find(pane,"Appliquer le prochain incident").fire());
            });
            fx(()->{
                find(dialog(stage.get()),"Appliquer").fire();
                TichyAssistantPane pane=(TichyAssistantPane)root.get().getChildren().get(0);pane.refresh();
                yes(client.getState().byKind(TichyExercise.RUN).get(0).number==10,"timeline advances through actual button");
                TichyMapsPane map=new TichyMapsPane(stage.get(),Role.PC01,client,()->{},()->{});
                root.get().getChildren().setAll(map);root.get().applyCss();root.get().layout();
                yes(map.lookup("#tichy-map")!=null,"operational map mounts in JavaFX");
                snapshot(stage.get(),"map");
                map.focusSheet(24);root.get().applyCss();root.get().layout();
                ComboBox<?> sheet=(ComboBox<?>)map.lookup("#tichy-sheets");
                yes(sheet.getValue().toString().contains("Inondations"),"flood sheet opens by page");
                yes(map.lookupAll(".image-view").stream().anyMatch(n->n instanceof ImageView v&&v.getImage()!=null&&v.getImage().getWidth()>1000),"flood map renders original image");
                snapshot(stage.get(),"flood");
            });
            fx(()->{
                TichyPlanPane pane=new TichyPlanPane(stage.get(),Role.PC01,client,()->{},()->{},i->{});
                root.get().getChildren().setAll(pane);root.get().applyCss();root.get().layout();
                yes(pane.lookupAll(".table-view").stream().anyMatch(n->n instanceof TableView<?> t&&t.getItems().size()==13),
                    "plan workspace shows 13 measures");
                snapshot(stage.get(),"plan");
                TabPane planTabs=(TabPane)pane.lookup(".tab-pane");
                planTabs.getSelectionModel().select(1);
                root.get().applyCss();root.get().layout();
                yes(pane.lookupAll(".table-view").stream().anyMatch(n->n instanceof TableView<?> t&&t.getItems().size()==13
                    &&t.getColumns().stream().anyMatch(c->c.getText().equals("Suppléant"))),"assignment table shows all 13 responsibilities and deputies");
                snapshot(stage.get(),"assignments");
                planTabs.getSelectionModel().select(2);
                root.get().applyCss();root.get().layout();
                yes(find(pane,"Consigner le visa APC").isDisabled(),"reference version cannot receive a visa");
                yes(find(pane,"Exporter le dossier Word").isDisabled(),"reference version cannot export a dossier for validation");
                snapshot(stage.get(),"validation");
                TichyAlertPane alarms=new TichyAlertPane(stage.get(),Role.PC01,client,()->{},()->{});
                root.get().getChildren().setAll(alarms);root.get().applyCss();root.get().layout();
                yes(find(alarms,"Diffuser sur le réseau local").isDisabled(),"command cannot diffuse without a draft");
                TichyPopulationPane population=new TichyPopulationPane(stage.get(),Role.PC01,client,()->{},x->{},(x,y)->{},x->{});
                root.get().getChildren().setAll(population);root.get().applyCss();root.get().layout();
                yes(population.lookupAll(".tab-pane").stream().anyMatch(n->n instanceof TabPane t&&t.getTabs().size()==4),
                    "population workspace separates the two capacity circuits");
            });
            fx(()->{
                Record version=TichyPlan.reference();
                version.id="T6PLAN-UI";
                version.status=TichyPlan.DRAFT;
                version.put("edition","Essai local").put("base",TichyPlan.REFERENCE);
                client.perform(Operation.create(Role.PC01,version));
                TichyPlanPane pane=new TichyPlanPane(stage.get(),Role.PC01,client,()->{},()->{},i->{});
                root.get().getChildren().setAll(pane);root.get().applyCss();root.get().layout();
                TabPane tabs=(TabPane)pane.lookup(".tab-pane");
                tabs.getSelectionModel().select(1);
                pane.applyCss();pane.layout();
                TableView<?> assignments=(TableView<?>)pane.lookup(".table-view");
                assignments.getSelectionModel().select(0);
                Platform.runLater(()->find(pane,"Modifier les affectations").fire());
            });
            fx(()->{
                DialogPane modal=dialog(stage.get());
                TabPane tabs=(TabPane)modal.lookup(".tab-pane");
                yes(tabs.getSelectionModel().getSelectedItem().getText().equals("Responsables"),"editing an assignment opens the phase editor directly");
                ((TextField)modal.lookup("#plan-measure-lead-0")).setText("Responsable test");
                ((TextField)modal.lookup("#plan-measure-deputy-0")).setText("Relais test");
                ((TextField)modal.lookup("#plan-measure-contact-0")).setText("Canal test");
                find(modal,"Enregistrer la mesure").fire();
                Record saved=client.getState().get(TichyPlan.measureId("T6PLAN-UI",1));
                yes(saved!=null&&saved.f("deputy0").equals("Relais test")&&saved.f("deputy1").isBlank(),"popup saves assignments for the selected phase only");
            });
        }finally{
            fx(()->{if(stage.get()!=null)stage.get().close();});Platform.exit();
        }
        System.out.println("ALL "+checks+" SPRINT 6 UI CHECKS PASSED");
    }

    private static Button find(Node root,String text){
        root.applyCss();
        return root.lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals(text))
            .map(n->(Button)n).findFirst().orElseThrow(()->new AssertionError("Button unavailable "+text));
    }

    private static DialogPane dialog(Stage owner){
        return Window.getWindows().stream().filter(w->w!=owner&&w.isShowing())
            .map(w->w.getScene().getRoot()).filter(n->n instanceof DialogPane).map(n->(DialogPane)n).findFirst().orElseThrow();
    }

    private static void snapshot(Stage stage,String title){
        try{
            Path folder=Path.of("build","tichy-previews");Files.createDirectories(folder);
            var image=stage.getScene().getRoot().snapshot(new SnapshotParameters(),null);
            java.awt.image.BufferedImage rendered=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
            image.getPixelReader().getPixels(0,0,rendered.getWidth(),rendered.getHeight(),javafx.scene.image.PixelFormat.getIntArgbInstance(),
                ((java.awt.image.DataBufferInt)rendered.getRaster().getDataBuffer()).getData(),0,rendered.getWidth());
            ImageIO.write(rendered,"png",folder.resolve(title+".png").toFile());
        }catch(java.io.IOException e){throw new UncheckedIOException(e);}
    }

    private static void fx(Runnable action)throws Exception{
        FutureTask<Void> task=new FutureTask<>(action,null);Platform.runLater(task);task.get(20,TimeUnit.SECONDS);
    }

    private static void yes(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
        System.out.println("PASS "+(++checks)+": "+message);
    }
}
