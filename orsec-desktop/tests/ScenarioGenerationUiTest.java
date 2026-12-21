package dz.orsec.core;

import dz.orsec.assistant.rag.ScenarioGenerator;
import dz.orsec.core.Domain.Role;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.*;

/** JavaFX flow for the local scenario generator; uses a loopback HTTP fixture, never a model. */
public final class ScenarioGenerationUiTest {
    private static int checks;
    private static Stage stage;
    private static TichyAssistantPane pane;

    private static void yes(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
        System.out.println("SCENARIO UI "+(++checks)+": "+message);
    }
    private static <T> T fx(Callable<T> action)throws Exception{
        CompletableFuture<T> result=new CompletableFuture<>();
        Platform.runLater(()->{try{result.complete(action.call());}catch(Throwable error){result.completeExceptionally(error);}});
        return result.get(10,TimeUnit.SECONDS);
    }
    private static void run(Runnable action)throws Exception{fx(()->{action.run();return null;});}
    private static Node node(String id){return pane.lookup("#"+id);}
    private static void until(Callable<Boolean> condition)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<deadline){if(fx(condition))return;Thread.sleep(25);}
        throw new AssertionError("timed out waiting for scenario generation");
    }

    public static void main(String[] args)throws Exception{
        System.setProperty("orsec.demo","false");
        System.setProperty("user.home",Files.createTempDirectory("orsec-scenario-ui-").toString());
        Platform.startup(()->Platform.setImplicitExit(false));
        ClientService client=new ClientService(Role.PC01);
        byte[] before=Codec.state(client.getState());
        try(RagClientIntegrationTest.Fixture fixture=new RagClientIntegrationTest.Fixture()){
            SimulationScenario generated=SimulationScenario.authoringTemplate();
            generated.title="Exercice IA · crue fictive";
            generated.description="Une crue simulée mobilise plusieurs modules, sans donnée opérationnelle.";
            fixture.scenarioResponse="{\"scenario\":"+generated.toJson()+"}";
            ScenarioGenerator generator=fixture.client(Duration.ofSeconds(5));
            run(()->{
                stage=new Stage();
                pane=new TichyAssistantPane(stage,Role.PC01,client,()->{},section->{},record->{},(section,record)->{},()->{},
                    false,"",id->{},AssistantPane::new,()->generator);
                StackPane shell=new StackPane(pane);
                stage.setScene(new Scene(shell,1200,900));
                stage.getScene().getStylesheets().add(ScenarioGenerationUiTest.class.getResource("retro.css").toExternalForm());
                stage.show();shell.applyCss();shell.layout();
                TabPane tabs=(TabPane)pane.lookup("#orsec-assistant-tabs");
                tabs.getSelectionModel().select(tabs.getTabs().stream().filter(tab->tab.getText().equals("Simulation")).findFirst().orElseThrow());
                TitledPane creator=(TitledPane)pane.lookup("#assistant-scenario-generator");
                yes(creator.isExpanded(),"scenario prompt and actions are visible by default in Assistant IA → Simulation");
            });
            run(()->{
                ((TextArea)node("assistant-scenario-prompt")).setText("Créer un exercice fictif de crue à Constantine, en français.");
                ((Button)node("assistant-scenario-generate")).fire();
                yes(((Button)node("assistant-scenario-generate")).isDisabled(),"generation starts asynchronously and prevents duplicate requests");
            });
            until(()->((Button)node("assistant-scenario-save")).isDisabled()==false);
            yes(fx(()->((Label)node("assistant-scenario-status")).getText().contains("conforme à SimulationScenario")),
                "the generated JSON passes strict local schema validation before Save is enabled");
            yes(fx(()->((TextArea)node("assistant-scenario-preview")).getText().contains(generated.title)),
                "validated scenario summary is previewed in Assistant IA → Simulation");
            yes(fixture.scenarios.get()==1&&fixture.lastScenario.get().get("template").isJsonObject(),
                "only the prompt and starter template reach the local generation endpoint");
            yes(java.util.Arrays.equals(before,Codec.state(client.getState())),
                "scenario generation does not mutate operational ORSEC state");

            Path saved=Files.createTempFile("orsec-generated-scenario-", ".json");
            try{
                TichyAssistantPane.writeScenarioJson(saved,generated);
                yes(SimulationScenario.read(saved).title.equals(generated.title),"saved JSON reloads through the dedicated scenario parser");
            }finally{Files.deleteIfExists(saved);}
            Path rejected=saved.resolveSibling(saved.getFileName()+"-invalid.json");
            SimulationScenario invalid=SimulationScenario.authoringTemplate();invalid.title="";
            try{
                try{TichyAssistantPane.writeScenarioJson(rejected,invalid);throw new AssertionError("invalid scenario was saved");}
                catch(IllegalArgumentException expected){yes(!Files.exists(rejected),"invalid scenario is rejected before any JSON file is written");}
            }finally{Files.deleteIfExists(rejected);}

            String invalidJson=generated.toJson().replace(generated.title," ".repeat(170));
            fixture.scenarioResponse="{\"scenario\":"+invalidJson+"}";
            run(()->((Button)node("assistant-scenario-generate")).fire());
            until(()->((Button)node("assistant-scenario-generate")).isDisabled()==false
                &&((Label)node("assistant-scenario-status")).getText().contains("Scénario refusé"));
            yes(fx(()->((Button)node("assistant-scenario-save")).isDisabled()),
                "schema-invalid model output remains unsavable and is reported to the user");
        }finally{
            run(()->{if(stage!=null)stage.close();});
            Platform.exit();
        }
        System.out.println("ALL "+checks+" SCENARIO GENERATION UI CHECKS PASSED");
    }
}
