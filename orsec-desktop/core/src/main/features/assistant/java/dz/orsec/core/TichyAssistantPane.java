package dz.orsec.core;

import dz.orsec.assistant.rag.ScenarioGenerator;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static dz.orsec.core.TichyUi.*;

final class TichyAssistantPane extends VBox {
    private final Window window;
    private final ClientService client;
    private final Role role;
    private final Runnable changed;
    private final ComboBox<Record> runs=recordBox(),plans=recordBox(),missions=recordBox(),measures=recordBox();
    private final ComboBox<String> phase=combo(TichyPlan.PHASES,TichyPlan.PHASES.get(0));
    private final Label runMetrics=text("","insight"),adviceMeta=text("","hint"),guide=text("","hint");
    private final TextArea runOutput=output("",12),adviceOutput=output("",12),knowledgeOutput=output("",10);
    private final Consumer<String> go;
    private final BiConsumer<String,Record> openContext;
    private final List<Label> metrics=List.of(text("—","metric-value"),text("—","metric-value"),text("—","metric-value"));
    private final Consumer<Record> openEvent;
    private final Button next,finish,createEvent,check,approve,openPlan;
    private final TextArea scenarioPrompt=area("",4),scenarioPreview=output("Le scénario validé apparaîtra ici.",9);
    private final Label scenarioGenerationStatus=text("Décrivez un exercice fictif pour générer un fichier JSON.","hint");
    private final Label scenarioExamplesStatus=text("Préparez les exemples JSON avant de générer un scénario.","hint");
    private final Button prepareExamples=button("Préparer l’IA avec des exemples",this::prepareScenarioExamples);
    private final Button generateScenario=button("Générer un scénario JSON",this::generateScenario);
    private final Button cancelScenario=button("Annuler",this::cancelScenarioGeneration);
    private final Button saveScenario=button("Enregistrer en JSON…",this::saveGeneratedScenario);
    private final TitledPane scenarioPreviewPane=new TitledPane("Aperçu du scénario",scenarioPreview);
    private final Supplier<ScenarioGenerator> scenarioGeneratorFactory;
    private ScenarioGenerator scenarioGenerator;
    private SimulationScenario generatedScenario;
    private List<String> preparedScenarioExamples=List.of();
    private boolean scenarioExamplesPrepared;
    private CompletableFuture<String> scenarioRequest;
    private long scenarioGenerationToken;
    private String lastAdvice="";
    private TabPane assistantTabs;
    private Tab documentaryTab;

    TichyAssistantPane(Window window,Role role,ClientService client,Runnable changed,Consumer<String> go,
                       Consumer<Record> openEvent,BiConsumer<String,Record> openContext,Runnable legacy,
                       boolean simulationOnly,String preferredExercise,Consumer<String> selectedExercise) {
        this(window,role,client,changed,go,openEvent,openContext,legacy,simulationOnly,preferredExercise,selectedExercise,
            AssistantPane::new,OrsecAiClient::new);
    }

    TichyAssistantPane(Window window,Role role,ClientService client,Runnable changed,Consumer<String> go,
                       Consumer<Record> openEvent,BiConsumer<String,Record> openContext,Runnable legacy,
                       boolean simulationOnly,String preferredExercise,Consumer<String> selectedExercise,
                       Supplier<AssistantPane> documentary) {
        this(window,role,client,changed,go,openEvent,openContext,legacy,simulationOnly,preferredExercise,selectedExercise,
            documentary,OrsecAiClient::new);
    }

    TichyAssistantPane(Window window,Role role,ClientService client,Runnable changed,Consumer<String> go,
                       Consumer<Record> openEvent,BiConsumer<String,Record> openContext,Runnable legacy,
                       boolean simulationOnly,String preferredExercise,Consumer<String> selectedExercise,
                       Supplier<AssistantPane> documentary,Supplier<ScenarioGenerator> scenarioGeneratorFactory) {
        this.window=window;this.role=role;this.client=client;this.changed=changed;this.go=go;this.openEvent=openEvent;this.openContext=openContext;
        this.scenarioGeneratorFactory=Objects.requireNonNull(scenarioGeneratorFactory);
        runs.setId("tichy-exercise");plans.setId("tichy-assistant-plan");
        next=button("Appliquer le prochain incident",this::advance);
        finish=button("Clôturer l’exercice",this::finish);
        createEvent=button("Préparer l’événement depuis le signalement",this::event);
        check=button("Contrôler le matériel arrivé",this::check);
        approve=button("Consigner une décision",()->review(lastAdvice,"Proposition de mission et de moyens"));
        openPlan=button("Ouvrir le plan de l’événement",()->openContext.accept("Plan d'urgence",runs.getValue()));
        scenarioPrompt.setId("assistant-scenario-prompt");
        scenarioPrompt.setPromptText("Exemple : Exercice fictif de 3 heures sur une inondation, avec coordination des secours, évacuation et information du public.");
        scenarioPreview.setId("assistant-scenario-preview");
        scenarioGenerationStatus.setId("assistant-scenario-status");
        scenarioExamplesStatus.setId("assistant-scenario-examples-status");
        prepareExamples.setId("assistant-scenario-prepare-examples");
        generateScenario.setId("assistant-scenario-generate");
        cancelScenario.setId("assistant-scenario-cancel");cancelScenario.setDisable(true);
        saveScenario.setId("assistant-scenario-save");saveScenario.setDisable(true);
        scenarioPreviewPane.setId("assistant-scenario-preview-pane");
        scenarioPreviewPane.setExpanded(false);
        scenarioPrompt.textProperty().addListener((observable,oldValue,newValue)->{
            if(generatedScenario!=null){
                generatedScenario=null;saveScenario.setDisable(true);scenarioPreview.clear();scenarioPreviewPane.setExpanded(false);
                scenarioStatus("La demande a changé. Relancez la génération pour enregistrer le nouveau scénario.",false);
            }
        });
        if(simulationOnly){
            getChildren().add(page("Exercice ORSEC Tichy","Démonstration guidée du plan communal · Données d’exercice",
                simulation(),row(button("Ouvrir les exercices historiques",legacy))));
        }else{
            documentaryTab=new Tab("RAG documentaire");documentaryTab.setClosable(false);
            documentaryTab.setOnSelectionChanged(e->{
                if(documentaryTab.isSelected()&&documentaryTab.getContent()==null)documentaryTab.setContent(documentary.get());
            });
            TabPane tabs=new TabPane(tab("Questions",questions()),tab("Simulation",simulation()),tab("Missions et moyens",recommendation()),
                tab("Rechercher dans le plan",knowledge()),documentaryTab);
            assistantTabs=tabs;tabs.setId("orsec-assistant-tabs");
            getChildren().add(page("Assistant IA ORSEC","Aide locale et documentaire, préparation d’exercices et consultation du plan pour le module actif.",
                tabs,row(button("Ouvrir le RAG documentaire",this::openDocumentary))));
        }
        runs.valueProperty().addListener((o,a,b)->{
            if(b!=null)selectedExercise.accept(b.id);
            renderRun();refreshMissions();
        });
        plans.valueProperty().addListener((o,a,b)->refreshMeasures());
        measures.valueProperty().addListener((o,a,b)->resetAdvice());
        phase.valueProperty().addListener((o,a,b)->resetAdvice());
        missions.valueProperty().addListener((o,a,b)->{
            if(b!=null){
                plans.getItems().stream().filter(p->p.id.equals(b.f("planId"))).findFirst().ifPresent(plans::setValue);
                Record decision=TichyPlan.latest(client.getState(),b.f("eventId"));
                if(decision!=null)phase.setValue(decision.f("phase"));
                measures.getItems().stream().filter(m->m.f("code").equals(b.f("measureCode"))).findFirst().ifPresent(measures::setValue);
            }resetAdvice();
        });
        refresh();
        runs.getItems().stream().filter(r->r.id.equals(preferredExercise)).findFirst().ifPresent(runs::setValue);
    }

    private Node simulation(){
        runs.setPromptText("Choisir un exercice Tichy");
        FlowPane setup=row(runs);
        if(role==Role.PC01)setup.getChildren().add(button("Nouvel exercice",this::create));
        FlowPane map=row(button("Planche de l’aléa",()->openContext.accept("Carte de l’aléa",runs.getValue())),
            button("Carte opérationnelle",()->openContext.accept("Atlas Tichy",runs.getValue())));
        if(role==Role.PC01)map.getChildren().addAll(createEvent,openPlan);
        FlowPane operations=row(button("Suivi des alertes",()->go.accept("Alertes")),
            button("Parcours population",()->go.accept("Parcours population")));
        if(role!=Role.PC07)operations.getChildren().add(check);
        if(role==Role.PC01)operations.getChildren().add(next);
        FlowPane review=row(button("Bilan et export",this::report));
        if(role==Role.PC01)review.getChildren().addAll(
            button("Consigner une décision sur le scénario",()->review(runOutput.getText(),"Piste de simulation")),finish);
        return new VBox(10, scenarioCreator(),
            panel("1 · Choisir un exercice",setup,runMetrics),
            panel("2 · Situer l’événement et ouvrir son plan",map,guide),
            panel("3 · Suivre la mobilisation et injecter des incidents",operations,
                row(metric(0,"Personnes à héberger"),metric(1,"Places vérifiées"),metric(2,"Places à trouver"))),
            panel("4 · Examiner le bilan",runOutput,review));
    }

    private Node scenarioCreator(){
        VBox content=new VBox(9,
            text("Décrivez un exercice fictif (1 à 2000 caractères). Le générateur reste indépendant de l’exercice guidé Tichy et des dossiers ORSEC. "
                + "Le bouton de préparation valide les fichiers JSON du dossier scenario-examples (et les fichiers JSON supplémentaires ajoutés dans ce dossier) avec SimulationScenario. "
                + "Après préparation, leurs exemples sont fournis comme contexte à l’API locale; ce n’est pas un fine-tuning et aucun poids du modèle ni index RAG n’est modifié. "
                + "Les fichiers invalides sont ignorés et signalés. Relisez le brouillon; il n’est enregistrable qu’après validation locale.","hint"),
            scenarioPrompt,
            row(prepareExamples,generateScenario,cancelScenario,saveScenario),
            scenarioExamplesStatus,
            scenarioGenerationStatus,
            scenarioPreviewPane,
            text("Après l’enregistrement, ouvrez Simulation → Importer un scénario JSON pour prévisualiser et charger le fichier dans la session DEMO.","hint"));
        TitledPane creator=new TitledPane("Créer un scénario JSON avec l’IA locale",content);
        creator.setId("assistant-scenario-generator");creator.setExpanded(true);
        return creator;
    }

    private void prepareScenarioExamples(){
        if(scenarioRequest!=null&&!scenarioRequest.isDone()){
            scenarioExamplesStatus("Attendez la fin de la génération avant de recharger la bibliothèque d’exemples.",true);
            return;
        }
        prepareExamples.setDisable(true);
        scenarioExamplesPrepared=false;preparedScenarioExamples=List.of();
        try{
            ScenarioExampleLibrary.Preparation prepared=ScenarioExampleLibrary.prepareDefault();
            preparedScenarioExamples=prepared.examples();
            scenarioExamplesPrepared=prepared.ready();
            String status=prepared.discoveredFiles()==0
                ?"Aucun fichier .json trouvé dans "+prepared.directory()+". Ajoutez des scénarios JSON valides puis réessayez."
                :prepared.statusMessage();
            scenarioExamplesStatus(status,!prepared.ready()||prepared.rejectedFiles()>0||prepared.omittedFiles()>0);
            if(prepared.ready())
                scenarioStatus("Exemples validés et prêts. La prochaine génération les utilisera comme contexte, sans modifier le modèle.",false);
        }catch(Exception error){
            scenarioExamplesPrepared=false;preparedScenarioExamples=List.of();
            scenarioExamplesStatus("Préparation impossible : "+scenarioError(error),true);
        }finally{prepareExamples.setDisable(false);}
    }

    private void generateScenario(){
        if(scenarioRequest!=null&&!scenarioRequest.isDone())return;
        if(!scenarioExamplesPrepared||preparedScenarioExamples.isEmpty()){
            scenarioStatus("Préparez d’abord les exemples JSON valides avec le bouton « Préparer l’IA avec des exemples ».",true);return;
        }
        generatedScenario=null;saveScenario.setDisable(true);scenarioPreview.clear();scenarioPreviewPane.setExpanded(false);
        String prompt=Objects.toString(scenarioPrompt.getText(),"").strip();
        if(prompt.isBlank()||prompt.codePointCount(0,prompt.length())>2000){
            scenarioStatus("Saisissez une description de scénario de 1 à 2000 caractères.",true);return;
        }
        long token=++scenarioGenerationToken;
        generateScenario.setDisable(true);prepareExamples.setDisable(true);cancelScenario.setDisable(false);scenarioPrompt.setDisable(true);
        scenarioStatus("Génération locale en cours avec "+preparedScenarioExamples.size()+" exemple(s) validé(s)… Le modèle peut prendre plusieurs minutes.",false);
        try{
            SimulationScenario template=SimulationScenario.authoringTemplate();
            template.source="Généré par l’assistant IA local · à vérifier";
            if(scenarioGenerator==null)scenarioGenerator=Objects.requireNonNull(scenarioGeneratorFactory.get(),"Générateur IA absent");
            CompletableFuture<String> request=Objects.requireNonNull(
                scenarioGenerator.generateScenario(prompt,template.toJson(),preparedScenarioExamples),"Requête de génération absente");
            scenarioRequest=request;
            request.whenComplete((json,error)->{
                Runnable completion=()->finishScenarioGeneration(token,json,error);
                try{Platform.runLater(completion);}catch(IllegalStateException ignored){/* Application is closing. */}
            });
        }catch(RuntimeException error){finishScenarioGeneration(token,null,error);}
    }

    private void finishScenarioGeneration(long token,String json,Throwable error){
        if(token!=scenarioGenerationToken)return;
        scenarioRequest=null;generateScenario.setDisable(false);prepareExamples.setDisable(false);cancelScenario.setDisable(true);scenarioPrompt.setDisable(false);
        if(error!=null){scenarioStatus("Génération impossible : "+scenarioError(error),true);return;}
        try{
            SimulationScenario parsed=SimulationScenario.parse(json);
            parsed.source="Généré par l’assistant IA local · à vérifier";
            generatedScenario=SimulationScenario.parse(parsed.toJson());
            scenarioPreview.setText(generatedScenario.summary());
            scenarioPreviewPane.setExpanded(true);
            saveScenario.setDisable(false);
            scenarioStatus("Scénario conforme à SimulationScenario. Relisez son contenu avant de l’importer dans une session DEMO.",false);
        }catch(RuntimeException invalid){
            generatedScenario=null;saveScenario.setDisable(true);scenarioPreview.clear();
            scenarioStatus("Scénario refusé par la validation locale : "+invalid.getMessage(),true);
        }
    }

    private void cancelScenarioGeneration(){
        if(scenarioRequest==null)return;
        scenarioGenerationToken++;
        scenarioRequest.cancel(true);scenarioRequest=null;generatedScenario=null;
        generateScenario.setDisable(false);prepareExamples.setDisable(false);cancelScenario.setDisable(true);scenarioPrompt.setDisable(false);
        saveScenario.setDisable(true);scenarioPreview.clear();
        scenarioStatus("Génération annulée. Le calcul du modèle peut encore se terminer côté service local.",false);
    }

    private void saveGeneratedScenario(){
        if(generatedScenario==null){scenarioStatus("Aucun scénario validé à enregistrer.",true);return;}
        FileChooser picker=new FileChooser();picker.setTitle("Enregistrer le scénario JSON validé");
        picker.setInitialFileName(generatedScenario.id+".json");
        picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Scénario JSON","*.json"));
        java.io.File file=picker.showSaveDialog(window);
        if(file==null)return;
        if(!file.getName().toLowerCase(Locale.ROOT).endsWith(".json"))
            file=new java.io.File(file.getParentFile(),file.getName()+".json");
        try{
            writeScenarioJson(file.toPath(),generatedScenario);
            scenarioStatus("Fichier validé enregistré : "+file.getAbsolutePath()+" · importez-le ensuite dans Simulation.",false);
        }catch(Exception error){scenarioStatus("Enregistrement refusé : "+scenarioError(error),true);}
    }

    static void writeScenarioJson(Path file,SimulationScenario scenario)throws java.io.IOException{
        Objects.requireNonNull(file,"file");Objects.requireNonNull(scenario,"scenario");
        String json=SimulationScenario.parse(scenario.toJson()).toJson();
        Files.writeString(file,json,StandardCharsets.UTF_8);
    }

    private static String scenarioError(Throwable error){
        while((error instanceof CompletionException||error instanceof ExecutionException)&&error.getCause()!=null)
            error=error.getCause();
        if(error instanceof CancellationException)return "requête annulée.";
        return error.getMessage()==null||error.getMessage().isBlank()?"vérifiez le service IA local puis réessayez.":error.getMessage();
    }

    private void scenarioStatus(String value,boolean error){
        scenarioGenerationStatus.setText(value);
        scenarioGenerationStatus.getStyleClass().removeAll("error","hint","warning");
        scenarioGenerationStatus.getStyleClass().add(error?"error":"hint");
    }

    private void scenarioExamplesStatus(String value,boolean warning){
        scenarioExamplesStatus.setText(value);
        scenarioExamplesStatus.getStyleClass().removeAll("error","hint","warning");
        scenarioExamplesStatus.getStyleClass().add(warning?"warning":"hint");
    }

    void openDocumentary(){

        if(assistantTabs!=null&&documentaryTab!=null)assistantTabs.getSelectionModel().select(documentaryTab);
    }

    private Node metric(int index,String caption){
        VBox card=new VBox(4,metrics.get(index),text(caption,"metric-title"));card.getStyleClass().add("metric");
        card.setPrefWidth(156);return card;
    }

    private Node recommendation(){
        missions.setPromptText("Analyse d’une mesure sans dossier mission");
        FlowPane actions=row(button("Comparer aux disponibilités",this::advise),button("Retirer la mission sélectionnée",()->missions.setValue(null)),
            button("Ouvrir les missions",()->go.accept("Missions")));
        if(role==Role.PC01)actions.getChildren().add(approve);
        return new VBox(10,row(group("Plan",plans),group("Phase",phase)),row(group("Mission",missions),group("Mesure",measures)),
            actions,adviceMeta,adviceOutput);
    }

    private Node questions(){
        TextArea conversation=output("Assistant local ORSEC. Choisissez le plan et l’exercice, puis posez votre question.",13);
        TextField question=field("");
        question.setPromptText("Qui dirige le PCO ? Pourquoi manque-t-il des places ?");
        question.setPrefColumnCount(40);
        ComboBox<Record> context=recordBox(),planContext=recordBox();
        options(context,client.getState().byKind(TichyExercise.RUN),true);
        options(planContext,TichyPlan.versions(client.getState()),true);
        Runnable ask=()->{
            if(question.getText().isBlank())return;
            State snapshot=client.getState();
            Record selected=context.getValue(),plan=planContext.getValue();
            Record fresh=selected==null?null:snapshot.get(selected.id);
            Record latestPlan=plan==null?TichyPlan.reference():TichyPlan.version(snapshot,plan.id);
            String answer=TichyAnswers.ask(snapshot,role,latestPlan,phase.getValue(),fresh,question.getText());
            conversation.appendText("\n\nVous · "+question.getText().trim()+"\n\nAssistant · "+answer);
            question.clear();
            options(context,snapshot.byKind(TichyExercise.RUN),false);
            options(planContext,TichyPlan.versions(snapshot),true);
        };
        question.setOnAction(e->ask.run());
        FlowPane suggestions=row();
        for(String sample:List.of("Qu’est-ce que le plan ORSEC ?","Qui dirige le PCO ?","Pourquoi manque-t-il des places ?",
            "Quelles équipes sont disponibles ?","Quels moyens pour les travaux publics ?"))
            suggestions.getChildren().add(button(sample,()->{question.setText(sample);ask.run();}));
        return new VBox(10,row(group("Plan consulté",planContext),group("Exercice",context),
            button("Opérations courantes",()->context.setValue(null))),conversation,
            row(question,button("Demander",ask)),suggestions,
            text("Réponses locales fondées sur les fiches et les dossiers reçus par ce poste.","hint"));
    }

    private Node knowledge(){
        ComboBox<Record> knowledgePlans=recordBox();
        options(knowledgePlans,TichyPlan.versions(client.getState()),true);
        ComboBox<String> knowledgePhase=combo(TichyPlan.PHASES,TichyPlan.PHASES.get(0));
        TextField q=field("");q.setPromptText("Qui est responsable de l’eau potable ?");
        q.setPrefColumnCount(40);
        Runnable ask=()->{
            options(knowledgePlans,TichyPlan.versions(client.getState()),true);
            if(knowledgePlans.getValue()!=null)knowledgeOutput.setText(TichyKnowledge.find(client.getState(),knowledgePlans.getValue(),
                role,knowledgePhase.getValue(),q.getText()));
        };
        q.setOnAction(e->ask.run());
        return new VBox(10,row(group("Version du plan",knowledgePlans),group("Phase",knowledgePhase)),row(q,button("Rechercher",ask)),
            knowledgeOutput,text("Index local d’extraits et de références. Le calcul des besoins est disponible dans Missions et moyens.","hint"));
    }

    void refresh(){
        State s=client.getState();
        options(runs,s.byKind(TichyExercise.RUN).stream().sorted(Comparator.comparingLong((Record r)->r.updated).reversed()).toList(),true);
        options(plans,TichyPlan.versions(s),true);
        refreshMeasures();refreshMissions();renderRun();
    }

    private void refreshMeasures(){
        Record p=plans.getValue();
        options(measures,p==null?List.of():TichyPlan.measures(client.getState(),p).stream().filter(r->r.status.equals("EN SERVICE")).toList(),true);
    }

    private void refreshMissions(){
        options(missions,client.getState().byKind("MISSION").stream().filter(r->r.location.equals("Tichy")&&!r.f("measureCode").isBlank()).toList(),false);
    }

    private void renderRun(){
        Record run=runs.getValue();State s=client.getState();boolean active=run!=null&&run.status.equals("EN COURS");
        boolean timeline=active&&TichyExercise.impacts(run.f("impacts")).stream().anyMatch(x->x.minute()>run.number);
        next.setDisable(!timeline);finish.setDisable(!active);check.setDisable(!active);
        Record event=run==null?null:s.get(TichyExercise.id(run,"EVT"));
        createEvent.setDisable(!active||event!=null);
        openPlan.setDisable(event==null);
        Record decision=event==null?null:TichyPlan.latest(s,event.id);
        guide.setText(run==null?"Ouvrez la planche d’inondation ou démarrez le scénario sur PC01."
            :event==null?"Consultez la carte puis préparez l’événement à partir du signalement."
            :decision==null?"Événement prêt. Ouvrez son plan et consignez la préalerte."
            :decision.status.equals(TichyPlan.PRE)?"Préalerte consignée. Ouvrez le plan pour décider du lancement."
            :decision.status.equals(TichyPlan.ACTIVE)?"Plan lancé. Préparez les missions et alertes, puis revenez dans cette simulation."
            :"Levée consignée. Examinez le bilan et clôturez l’exercice si nécessaire.");
        if(run==null){
            metrics.forEach(label->label.setText("—"));
            runMetrics.setText("Aucun exercice Tichy.");runOutput.setText("PC01 peut démarrer un scénario partagé. Les établissements et moyens créés pour l’exercice sont fictifs.");
            return;
        }
        TichyExercise.Summary summary=TichyExercise.simulate(s,run);
        runMetrics.setText(run.f("hazard")+" · T+"+run.number+" min · "+run.status+"  |  "+summary.gap()+" places à couvrir");
        metrics.get(0).setText(Integer.toString(summary.demand()));
        metrics.get(1).setText(Integer.toString(summary.capacity()));
        metrics.get(2).setText(Integer.toString(summary.gap()));
        String report=summary.report();
        if(!report.equals(runOutput.getText()))runOutput.setText(report);
    }

    private void create(){
        TextField title=field("Exercice · Inondation de Tichy"),population=field("120"),medical=field("12");
        ComboBox<String> hazard=combo(TichyPlan.HAZARDS,TichyPlan.HAZARDS.get(1));
        TextArea impacts=area(TichyExercise.defaultImpacts().stream().map(i->i.minute()+"="+i.name()).collect(Collectors.joining("\n")),5);
        new Form(window,"Créer un scénario Tichy",group("Intitulé",title),group("Aléa",hazard),group("Personnes à héberger",population),
            group("Personnes à orienter vers les soins",medical),group("Injections · minute=incident",impacts),
            text(String.join(" · ",TichyExercise.FAILURES),"hint")).show("Démarrer",()->{
                Record r=TichyPlan.record(newId("T6RUN"),TichyExercise.RUN,title.getText().trim(),"EN COURS","Exercice partagé et données fictives.");
                r.capacity=Integer.parseInt(population.getText().strip());
                r.put("medical",Integer.parseInt(medical.getText().strip())).put("hazard",hazard.getValue()).put("impacts",impacts.getText());
                commit(r,null);runs.setValue(client.getState().get(r.id));
            });
    }

    private void advance(){
        Record old=runs.getValue();
        if(old==null)return;
        TichyExercise.Impact impact=TichyExercise.impacts(old.f("impacts")).stream().filter(i->i.minute()>old.number).findFirst().orElse(null);
        if(impact==null)return;
        new Form(window,"Injection à T+"+impact.minute()+" min",text(impact.name(),"hint")).show("Appliquer",()->{
            Record r=old.copy();r.number=impact.minute();commit(r,old);
        });
    }

    private void finish(){
        Record old=runs.getValue();if(old==null)return;
        TextArea lessons=area("",4);
        new Form(window,"Clôturer et consigner le retour d’expérience",group("Bilan et corrections à apporter au plan",lessons))
            .show("Clôturer",()->{
                TichyPlan.check(!lessons.getText().isBlank(),"Indiquez les observations de l’exercice.");
                Record r=old.copy();r.status="TERMINÉ";r.put("lessons",lessons.getText());commit(r,old);
            });
    }

    private void report(){
        Record run=runs.getValue();if(run==null){message(window,"Bilan","Sélectionnez un exercice.");return;}
        String content=TichyExercise.exerciseReport(client.getState(),run)+"\n\nRETOUR D’EXPÉRIENCE\n"+run.f("lessons");
        new Form(window,"Bilan d’exercice Tichy",output(content,16)).show("Exporter le bilan",()->{
            FileChooser picker=new FileChooser();picker.setInitialFileName("ORSEC-Tichy-bilan.txt");
            picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Rapport texte UTF-8","*.txt"));
            java.io.File file=picker.showSaveDialog(window);
            if(file!=null)try{Files.writeString(file.toPath(),content);}catch(java.io.IOException e){throw new IllegalArgumentException("Échec de l’export.",e);}
        });
    }

    private void event(){
        Record run=runs.getValue(); if(run==null)return;
        Record report=client.getState().get(TichyExercise.id(run,"SIG"));
        if(report==null)return;
        Record event=TichyPlan.record(TichyExercise.id(run,"EVT"),"EVENT","Exercice · "+run.f("hazard")+" à Tichy","ACTIF",report.detail);
        event.number=3;
        event.put("type",report.f("type")).put("phase","Alerte").put("orsec","Non").put("reports",report.id)
            .put("training","Tichy").put("exerciseId",run.id).put("area",report.f("area"))
            .put("latitude",report.f("latitude")).put("longitude",report.f("longitude"));
        openEvent.accept(event);
    }

    private void check(){
        Record run=runs.getValue();if(run==null)return;
        ComboBox<Record> teams=recordBox();
        options(teams,client.getState().byKind("TEAM").stream().filter(r->TichyPlan.scope(r).equals(run.id)
            &&(role==Role.PC01||r.owner.equals(role.name()))).toList(),true);
        ComboBox<String> result=combo(List.of("COMPLET","MANQUANT"),"COMPLET");
        TextArea note=area("",4);
        new Form(window,"Contrôle du matériel à l’arrivée",group("Équipe",teams),group("État",result),
            group("Matériel attendu, présent ou manquant",note)).show("Enregistrer le contrôle",()->{
                Record team=teams.getValue();TichyPlan.check(team!=null,"Choisissez une équipe.");
                Record r=TichyPlan.record(newId("T6CHECK"),TichyExercise.CHECK,team.title,result.getValue(),note.getText())
                    .put("exerciseId",run.id).put("teamId",team.id);
                r.owner=role.name();commit(r,null);
            });
    }

    private void resetAdvice(){lastAdvice="";adviceOutput.clear();approve.setDisable(true);}

    private void advise(){
        Record measure=measures.getValue(),mission=missions.getValue(),plan=plans.getValue();
        if(measure==null||plan==null)return;
        State s=client.getState();
        if(mission!=null&&(!mission.f("measureCode").equals(measure.f("code"))||!mission.f("planId").equals(plan.id))){
            adviceMeta.setText("Sélectionnez la version et la mesure de la mission, ou retirez le dossier mission.");return;
        }
        Record run=mission!=null?s.get(TichyPlan.scope(mission)):runs.getValue();
        if(run==null&&!plan.status.equals(TichyPlan.APPROVED)){
            adviceMeta.setText("Sélectionnez un plan visé ou un exercice pour comparer les quantités.");
            return;
        }
        TichyExercise.Advice advice=TichyExercise.recommend(s,measure,phase.getValue(),mission,run);
        lastAdvice=advice.report();
        adviceOutput.setText(lastAdvice);
        adviceMeta.setText((run==null?"Inventaire vérifié":"EXERCICE · "+run.title)+" · révision "+s.revision
            +(mission==null?"":" · zone "+mission.f("area")));
        approve.setDisable(false);
    }

    private void review(String proposal,String title){
        Record mission=missions.getValue(),run=runs.getValue();
        if(proposal.isBlank())return;
        boolean scenario=title.startsWith("Piste");
        if(scenario&&run==null){message(window,"Décision","Sélectionnez un exercice.");return;}
        ComboBox<String> status=combo(TichyExercise.REVIEW_STATES,"RETENU");
        TextArea note=area("",4);
        new Form(window,"Décision du commandement",group("Décision",status),group("Action retenue ou raison",note),output(proposal,6))
            .show("Inscrire au journal",()->{
                String scope=scenario?id(run):mission!=null?TichyPlan.scope(mission):id(run);
                Record r=TichyPlan.record(newId("T6REV"),TichyExercise.REVIEW,title,status.getValue(),note.getText())
                    .put("exerciseId",scope).put("missionId",scenario?"":id(mission)).put("basis",proposal.substring(0,Math.min(15500,proposal.length())));
                commit(r,null);
            });
    }

    private void commit(Record r,Record old){
        TichyPlan.check(!r.title.isBlank(),"Indiquez un intitulé.");
        String error=ServerEngine.validateDraft(client.getState(),client,r,old==null);
        TichyPlan.check(error.isBlank(),error);
        save(client,role,r,old,changed);
    }
}
