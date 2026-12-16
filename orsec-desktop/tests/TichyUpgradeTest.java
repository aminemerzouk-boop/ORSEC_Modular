package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.nio.file.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;

public class TichyUpgradeTest {
 static int checks;
 static void yes(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS "+(++checks)+" "+label);}
 static void fx(Runnable r)throws Exception{FutureTask<Void> f=new FutureTask<>(r,null);Platform.runLater(f);f.get(35,TimeUnit.SECONDS);}
 static Stage stage;static StackPane root;
 static Button button(Node n,String text){n.applyCss();return n.lookupAll(".button").stream().filter(b->b instanceof Button x&&x.getText().equals(text)).map(b->(Button)b).findFirst().orElseThrow();}
 static void shot(String name){
  try{
   root.applyCss();root.layout();
   var image=root.snapshot(new SnapshotParameters(),null);
   var out=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
   image.getPixelReader().getPixels(0,0,out.getWidth(),out.getHeight(),javafx.scene.image.PixelFormat.getIntArgbInstance(),
    ((java.awt.image.DataBufferInt)out.getRaster().getDataBuffer()).getData(),0,out.getWidth());
   Files.createDirectories(Path.of("build/upgrade-previews"));ImageIO.write(out,"png",Path.of("build/upgrade-previews/"+name+".png").toFile());
  }catch(Exception e){throw new RuntimeException(e);}
 }
 public static void main(String[]args)throws Exception{
  System.setProperty("user.home",Files.createTempDirectory("orsec-upgrade-ui").toString());
  System.setProperty("orsec.dataset","true");System.setProperty("orsec.map.offline","true");
  ServerHost host=new ServerHost(AppPaths.data().resolve("server/state.bin"),"orsec-training-2026");host.start(4178);
  ClientService command=new ClientService(Role.PC01);command.sync();
  ClientService health=new ClientService(Role.PC04);health.sync();
  Platform.startup(()->{});Platform.setImplicitExit(false);
  try{
   fx(()->{
    stage=new Stage();root=new StackPane();Scene scene=new Scene(root,1280,900);
    scene.getStylesheets().add(TichyUpgradeTest.class.getResource("retro.css").toExternalForm());stage.setScene(scene);stage.show();
    TichyMap map=new TichyMap(Role.PC01);root.getChildren().setAll(map);map.selectExercise("DEMO-TICHY-2026");map.render(command.getState());
    yes(TichyData.ROADS.size()==646,"friend road data integrated");yes(map.lookup("#tichy-viewport")!=null,"friend map viewport mounted");
    map.setSatellite(true);yes(map.isSatellite(),"satellite toggle works offline");map.setSatellite(false);
   });
   fx(()->{});
   fx(()->{
    shot("map");
    yes(root.lookupAll(".label").stream().anyMatch(n->n instanceof Label l&&l.getText().contains("routes locales actives")),
        "offline map renders local roads on first layout");
    TichyAssistantPane assistant=new TichyAssistantPane(stage,Role.PC01,command,()->{},x->{},r->{},(x,r)->{},()->{},false,"",x->{});
    root.getChildren().setAll(assistant);root.applyCss();root.layout();
    button(assistant,"Pourquoi manque-t-il des places ?").fire();
    yes(assistant.lookupAll(".text-area").stream().anyMatch(n->n instanceof TextArea t&&t.getText().contains("40 places")),"question answers from current exercise");
    shot("assistant");
    Record mission=health.getState().get("DEMO-MIS-4-1");
    CaseAssignmentPane pane=new CaseAssignmentPane(stage,Role.PC04,health,mission,()->{});
    root.getChildren().setAll(pane);root.applyCss();root.layout();
    TableView<?> table=(TableView<?>)pane.lookup(".table-view");
    yes(table.getItems().size()==18,"medical mission has its own 18 cases");
    table.getSelectionModel().select(0);button(pane,"Affecter les cas sélectionnés").fire();
    yes(health.queue().stream().anyMatch(o->o.record.kind.equals(CaseAssignments.KIND)),"case assignment uses durable offline queue");
    shot("teams");
   });
   health.sync();
   yes(health.conflicts().isEmpty(),"team case assignment synchronizes");
   fx(()->stage.close());
  }finally{host.stop();Platform.exit();}
  System.out.println("ALL "+checks+" UPGRADE UI CHECKS PASSED");
 }
}
