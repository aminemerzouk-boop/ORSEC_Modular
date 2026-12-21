package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Guided, shared DEMO exercise. JSON scripts are validated locally and again by the service. */
public final class ExercisePane extends VBox {
    private final ClientService client;
    private final Role role;
    private final Runnable sync;
    private final boolean instructor;
    private final Label title = new Label(), task = new Label(), status = new Label(), conditions = new Label();
    private final ProgressBar progress = new ProgressBar();
    private final ListView<String> steps = new ListView<>();
    private final ComboBox<String> classicScenario = new ComboBox<>(), jumpStep = new ComboBox<>();
    private final FlowPane actors = new FlowPane(6, 4);
    private final Button next, pause, resume, stop, ready, startClassic, sample, createScenario, importJson, jump, details;
    private boolean busy;
    private String displayedRun = "";

    public ExercisePane(Role role, ClientService client, Runnable sync) {
        super(12);
        this.role = role;
        this.client = client;
        this.sync = sync;
        instructor = client.moduleCode().equals(ModuleCatalog.EXPERTISE)
            && client.session() != null
            && client.session().profile() == SecurityProfile.ADMINISTRATEUR
            && AppPaths.fire();
        setPadding(new Insets(18));
        classicScenario.getItems().setAll(Exercise.SCENARIOS);
        classicScenario.setValue("Incendie");

        startClassic = UiKit.button("Démarrer / recommencer l'exercice classique", this::startLegacy);
        sample = UiKit.button("Charger l'exemple Protection civile · 14 modules",
            () -> openScenario(SimulationScenario.protectionCivil()));
        createScenario = UiKit.button("Créer un scénario…", this::createScenario);
        importJson = UiKit.button("Importer un scénario JSON (IA ou fichier)…", this::chooseScenario);
        next = UiKit.button("Valider l'étape et continuer", () -> command("next"));
        pause = UiKit.button("Mettre en pause", () -> command("pause"));
        resume = UiKit.button("Reprendre", () -> command("resume"));
        stop = UiKit.button("Arrêter les aides", () -> command("stop"));
        ready = UiKit.button("Je confirme la présence de mon module", this::acknowledge);
        details = UiKit.button("Fiche du scénario", this::showCurrentScenario);
        jump = UiKit.button("Aller à cette étape", this::jumpToSelected);
        jump.setId("exercise-jump");

        title.getStyleClass().add("page-title");
        task.setWrapText(true);
        conditions.setWrapText(true);
        status.setWrapText(true);
        progress.setMaxWidth(Double.MAX_VALUE);
        steps.setPrefHeight(340);
        steps.setCellFactory(list -> {
            ListCell<String> cell = new ListCell<>() {
                { setWrapText(true); }
                @Override protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty ? null : item);
                }
            };
            cell.prefWidthProperty().bind(list.widthProperty().subtract(24));
            return cell;
        });

        getChildren().addAll(title, progress, actors, task, ready, conditions, details);
        if (instructor) {
            FlowPane legacyControls = new FlowPane(8, 6, new Label("Exercice classique"), classicScenario, startClassic);
            FlowPane scenarioControls = new FlowPane(8, 6, new Label("Scénarios JSON"), sample, createScenario, importJson);
            FlowPane controls = new FlowPane(8, 6, next, pause, resume, stop);
            getChildren().addAll(legacyControls, scenarioControls, controls);
            getChildren().add(new FlowPane(8, 6, jumpStep, jump));
        }
        getChildren().addAll(steps, status, UiKit.text(
            "Session DEMO isolée · le module Expertise et bilan pilote l'exercice partagé. Les scénarios JSON sont des données uniquement : aucun script n'est exécuté. Le service valide aussi le contenu avant d'archiver et de publier la session.",
            "hint"));
        refresh();
    }

    private void startLegacy() {
        if (busy) return;
        if (classicScenario.getValue() == null) {
            showError("Scénario classique requis", "Choisissez Incendie, Inondation ou Séisme.");
            return;
        }
        if (Exercise.current(client.getState()) != null) {
            Alert alert = confirm("Recommencer la session ?",
                "Une nouvelle session classique DEMO sera créée. La session précédente sera archivée et les caches locaux resteront séparés.");
            if (alert.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        }
        command("start");
    }

    private void chooseScenario() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Importer un scénario d'exercice JSON");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Scénario JSON", "*.json"));
        Window owner = getScene() == null ? null : getScene().getWindow();
        java.io.File file = chooser.showOpenDialog(owner);
        if (file == null) return;
        try {
            openScenario(SimulationScenario.read(file.toPath()));
        } catch (Exception error) {
            showError("Scénario refusé", error.getMessage());
        }
    }

    private void createScenario() {
        try {
            SimulationScenario draft = SimulationScenario.authoringTemplate();
            TextField titleField = new TextField(draft.title);
            TextField hazardField = new TextField(draft.hazardType);
            TextField areaField = new TextField(draft.area);
            Spinner<Integer> durationField = new Spinner<>(60, 10080, draft.durationMinutes, 30);
            durationField.setEditable(true);
            TextArea descriptionField = new TextArea(draft.description);
            descriptionField.setPrefRowCount(3);
            TextArea objectiveField = new TextArea(draft.objectives.get(0));
            objectiveField.setPrefRowCount(2);
            TextField briefingTitle = new TextField(draft.timeline.get(0).title);
            TextArea briefingInstruction = new TextArea(draft.timeline.get(0).instruction);
            briefingInstruction.setPrefRowCount(3);
            TextField responseTitle = new TextField(draft.timeline.get(1).title);
            TextArea responseInstruction = new TextArea(draft.timeline.get(1).instruction);
            responseInstruction.setPrefRowCount(3);

            List<CheckBox> requiredChecks = new ArrayList<>();
            VBox moduleChoices = new VBox(4);
            for (SimulationScenario.ModuleParticipation module : draft.modules) {
                CheckBox check = new CheckBox("Présence requise · " + ModuleCatalog.label(module.code));
                check.setSelected(module.required);
                check.setUserData(module.code);
                requiredChecks.add(check);
                moduleChoices.getChildren().add(check);
            }
            ScrollPane moduleScroll = new ScrollPane(moduleChoices);
            moduleScroll.setFitToWidth(true);
            moduleScroll.setPrefViewportHeight(170);
            TitledPane modulePane = new TitledPane("Modules · 14 disponibles (13 requis par défaut)", moduleScroll);

            VBox fields = new VBox(6,
                UiKit.text("Complétez les informations, choisissez les modules requis et lancez l'aperçu. "
                    + "Pour une génération IA locale, ouvrez Assistant IA → Simulation, décrivez l'exercice puis enregistrez le JSON validé; revenez ici pour l'importer. "
                    + "Le RAG documentaire reste dédié aux questions sur les documents. Les scénarios externes peuvent aussi être importés ici.", "hint"),
                new Label("Titre du scénario"), titleField,
                new Label("Aléa / type de situation"), hazardField,
                new Label("Zone d'exercice"), areaField,
                new Label("Durée totale · minutes"), durationField,
                new Label("Description fictive"), descriptionField,
                new Label("Objectif principal"), objectiveField,
                modulePane,
                UiKit.text("Étape 1 · briefing", "section-title"), briefingTitle, briefingInstruction,
                UiKit.text("Étape 2 · action et bilan", "section-title"), responseTitle, responseInstruction);
            fields.setPadding(new Insets(12));
            ScrollPane form = new ScrollPane(fields);
            form.setFitToWidth(true);

            Dialog<ButtonType> dialog = new Dialog<>();
            if (getScene() != null) dialog.initOwner(getScene().getWindow());
            dialog.setTitle("Créer un scénario d'exercice");
            dialog.setResizable(true);
            dialog.getDialogPane().setContent(form);
            dialog.getDialogPane().setPrefSize(900, 760);
            var stylesheet = getClass().getResource("retro.css");
            if (stylesheet != null) dialog.getDialogPane().getStylesheets().add(stylesheet.toExternalForm());
            ButtonType validate = new ButtonType("Valider et prévisualiser", ButtonBar.ButtonData.OK_DONE);
            ButtonType save = new ButtonType("Enregistrer en JSON…", ButtonBar.ButtonData.OTHER);
            ButtonType cancel = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
            dialog.getDialogPane().getButtonTypes().setAll(validate, save, cancel);
            dialog.setResultConverter(button -> button);

            java.util.function.Supplier<SimulationScenario> buildScenario = () -> {
                draft.title = titleField.getText().trim();
                draft.hazardType = hazardField.getText().trim();
                draft.area = areaField.getText().trim();
                int duration;
                try { duration = Integer.parseInt(durationField.getEditor().getText().trim()); }
                catch (NumberFormatException error) {
                    throw new IllegalArgumentException("La durée doit être un nombre entier de minutes.", error);
                }
                if (duration < 60 || duration > 10080) {
                    throw new IllegalArgumentException("La durée doit être comprise entre 60 et 10 080 minutes.");
                }
                durationField.getValueFactory().setValue(duration);
                draft.durationMinutes = duration;
                draft.description = descriptionField.getText().trim();
                draft.objectives.clear();
                draft.objectives.add(objectiveField.getText().trim());
                Set<String> required = new java.util.LinkedHashSet<>();
                for (CheckBox check : requiredChecks) if (check.isSelected()) required.add((String) check.getUserData());
                if (required.isEmpty()) throw new IllegalArgumentException("Sélectionnez au moins un module requis.");
                for (SimulationScenario.ModuleParticipation module : draft.modules) module.required = required.contains(module.code);
                int firstDuration = Math.max(1, draft.durationMinutes / 3);
                List<String> allModules = draft.modules.stream().map(module -> module.code).toList();
                SimulationScenario.TimelineStep first = draft.timeline.get(0);
                first.title = briefingTitle.getText().trim();
                first.minutesFromStart = 0;
                first.durationMinutes = firstDuration;
                first.briefing = draft.description.substring(0, Math.min(1500, draft.description.length()));
                first.instruction = briefingInstruction.getText().trim();
                first.participantModules.clear(); first.participantModules.addAll(allModules);
                first.expectedActions.clear(); first.expectedActions.add("Les modules requis confirment leur présence et prennent connaissance du briefing.");
                first.completion.type = "participants-ready";
                SimulationScenario.TimelineStep second = draft.timeline.get(1);
                second.title = responseTitle.getText().trim();
                second.minutesFromStart = firstDuration;
                second.durationMinutes = draft.durationMinutes - firstDuration;
                second.briefing = "Situation fictive : " + draft.title;
                second.instruction = responseInstruction.getText().trim();
                second.participantModules.clear(); second.participantModules.addAll(allModules);
                second.expectedActions.clear(); second.expectedActions.add("Les modules rendent compte de leurs actions et des enseignements.");
                second.completion.type = "manual";
                draft.successCriteria.clear();
                draft.successCriteria.add("L'objectif est évalué et les enseignements sont consignés.");
                draft.validate();
                return draft;
            };

            SimulationScenario[] validated = new SimulationScenario[1];
            Button validateButton = (Button) dialog.getDialogPane().lookupButton(validate);
            validateButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
                try { validated[0] = buildScenario.get(); }
                catch (Exception error) { event.consume(); showError("Scénario invalide", error.getMessage()); }
            });
            Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
            saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
                try {
                    SimulationScenario scenario = buildScenario.get();
                    FileChooser chooser = new FileChooser();
                    chooser.setTitle("Enregistrer le scénario JSON");
                    chooser.setInitialFileName(scenario.id + ".json");
                    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Scénario JSON", "*.json"));
                    Window owner = dialog.getDialogPane().getScene().getWindow();
                    java.io.File file = chooser.showSaveDialog(owner);
                    if (file != null) {
                        if (!file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".json")) {
                            file = new java.io.File(file.getParentFile(), file.getName() + ".json");
                        }
                        java.nio.file.Files.writeString(file.toPath(), scenario.toJson(), java.nio.charset.StandardCharsets.UTF_8);
                        status.setText("Scénario enregistré : " + file.getAbsolutePath());
                    }
                } catch (Exception error) { showError("Enregistrement impossible", error.getMessage()); }
                event.consume();
            });

            ButtonType result = dialog.showAndWait().orElse(cancel);
            if (result == validate && validated[0] != null) openScenario(validated[0]);
        } catch (Exception error) {
            showError("Création impossible", error.getMessage());
        }
    }

    private void openScenario(SimulationScenario scenario) {
        try {
            scenario.validate();
            String warning = "Ce contenu sera chargé dans une nouvelle session DEMO isolée. Il ne crée aucune alerte réelle et n'exécute aucun code. Le service revalide le fichier avant de partager l'exercice.";
            Alert alert = confirm("Confirmer le scénario · " + scenario.title, warning);
            TextArea preview = new TextArea(scenario.summary());
            preview.setEditable(false);
            preview.setWrapText(true);
            preview.setPrefColumnCount(72);
            preview.setPrefRowCount(23);
            VBox content = new VBox(8, UiKit.text(warning, "hint"), preview);
            content.setPadding(new Insets(12));
            alert.getDialogPane().setContent(content);
            alert.setResizable(true);
            alert.getDialogPane().setPrefWidth(850);
            alert.getDialogPane().setPrefHeight(700);
            if (alert.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
            startImported(scenario);
        } catch (Exception error) {
            showError("Scénario refusé", error.getMessage());
        }
    }

    private Alert confirm(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.YES, ButtonType.NO);
        if (getScene() != null) alert.initOwner(getScene().getWindow());
        alert.setTitle(title);
        alert.setHeaderText(title);
        var stylesheet = getClass().getResource("retro.css");
        if (stylesheet != null) alert.getDialogPane().getStylesheets().add(stylesheet.toExternalForm());
        return alert;
    }

    private void showError(String heading, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message == null ? "Erreur inconnue." : message, ButtonType.OK);
        if (getScene() != null) alert.initOwner(getScene().getWindow());
        alert.setTitle(heading);
        alert.setHeaderText(heading);
        var stylesheet = getClass().getResource("retro.css");
        if (stylesheet != null) alert.getDialogPane().getStylesheets().add(stylesheet.toExternalForm());
        alert.showAndWait();
    }

    private void showCurrentScenario() {
        Record current = Exercise.current(client.getState());
        SimulationScenario scenario = Exercise.scenario(current);
        if (scenario == null) {
            status.setText("La session classique ne contient pas de fichier JSON associé.");
            return;
        }
        TextArea content = new TextArea(scenario.summary());
        content.setEditable(false);
        content.setWrapText(true);
        content.setPrefColumnCount(72);
        content.setPrefRowCount(24);
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        if (getScene() != null) alert.initOwner(getScene().getWindow());
        alert.setTitle("Fiche de scénario · " + scenario.title);
        alert.setHeaderText(scenario.title + " · EXERCICE UNIQUEMENT");
        alert.getDialogPane().setContent(content);
        alert.getDialogPane().setPrefWidth(850);
        alert.getDialogPane().setPrefHeight(700);
        alert.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);
        alert.showAndWait();
    }

    private void startImported(SimulationScenario scenario) {
        if (busy) return;
        busy = true;
        refresh();
        CompletableFuture.supplyAsync(() -> client.startExercise(scenario))
            .thenApply(result -> { client.sync(); return result; })
            .whenComplete((result, error) -> Platform.runLater(() -> {
                busy = false;
                status.setText(error == null ? result : rootMessage(error));
                sync.run();
                refresh();
            }));
    }

    private void command(String action) {
        if (busy) return;
        busy = true;
        refresh();
        String argument = action.equals("jump")
            ? Integer.toString(jumpStep.getSelectionModel().getSelectedIndex() + 1)
            : action.equals("start") ? classicScenario.getValue() : "";
        CompletableFuture.supplyAsync(() -> client.exercise(action, argument))
            .thenApply(result -> { client.sync(); return result; })
            .whenComplete((result, error) -> Platform.runLater(() -> {
                busy = false;
                status.setText(error == null ? result : rootMessage(error));
                sync.run();
                refresh();
            }));
    }

    private void jumpToSelected() {
        Alert alert = confirm("Saut de progression",
            "Les étapes précédentes seront considérées parcourues. Les données restent inchangées : le saut ne crée ni missions ni victimes et ne prend aucune décision ORSEC.");
        if (alert.showAndWait().orElse(ButtonType.NO) == ButtonType.YES) command("jump");
    }

    private void acknowledge() {
        State state = client.getState();
        Record current = Exercise.current(state);
        if (current == null || !current.status.equals("ACTIVE")) return;
        String module = client.moduleCode();
        boolean allowed = Exercise.custom(current)
            ? Exercise.isRequiredModule(current, module)
            : Exercise.participantModules(current).contains(module);
        if (!allowed) {
            status.setText(Exercise.custom(current)
                ? "Ce module est indiqué comme appui facultatif dans le scénario."
                : "Ce module n'est pas attendu à l'étape en cours.");
            return;
        }
        boolean alreadyReady = Exercise.custom(current)
            ? state.get(Exercise.readyId(state, module)) != null
            : Exercise.moduleReady(state, module);
        if (alreadyReady) return;
        String id = Exercise.readyId(state, module);
        Record acknowledgement = Record.of(id, "EXERCISE_ACK",
            "Présence confirmée · " + ModuleCatalog.label(module), role.name(), "PRÊT",
            "Présence déclarée pour une session DEMO uniquement.", current.location, 0, 0)
            .put("module", module).put("run", Exercise.run(state)).put("scenarioId", current.f("scenarioId"));
        client.perform(client.createOperation(acknowledgement));
        sync.run();
        refresh();
    }

    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }

    public void refresh() {
        State state = client.getState();
        Record current = Exercise.current(state);
        if (jump != null) jump.setDisable(busy || !client.connected() || current == null);
        if (current == null) {
            title.setText("Simulation partagée · aucun exercice lancé");
            task.setText(instructor
                ? "Choisissez un exercice classique, chargez l'exemple Protection civile, créez un scénario ou importez un fichier JSON validé. La session est partagée par les modules et isolée en mode DEMO."
                : "Le module Expertise et bilan démarre l'exercice DEMO partagé. Connectez-vous à un module assigné pour rejoindre la session.");
            progress.setProgress(0);
            ready.setDisable(true);
            next.setDisable(true);
            pause.setDisable(true);
            resume.setDisable(true);
            stop.setDisable(true);
            details.setDisable(true);
            classicScenario.setDisable(busy);
            startClassic.setDisable(busy);
            if (sample != null) sample.setDisable(busy);
            if (createScenario != null) createScenario.setDisable(busy);
            if (importJson != null) importJson.setDisable(busy);
            conditions.setText(client.connected() ? "Aucune session DEMO active." : "Service indisponible · cache du module conservé.");
            steps.getItems().clear();
            return;
        }

        int count = Exercise.stepCount(current);
        title.setText(current.title + " · " + current.status + " · étape " + (current.number + 1) + "/" + count);
        boolean custom = Exercise.custom(current);
        String currentRun = Exercise.run(state);
        if (!displayedRun.equals(currentRun)) {
            displayedRun = currentRun;
            if (!custom) classicScenario.setValue(current.f("scenario"));
        }
        Exercise.actorBadges(actors, state);
        List<String> participantCodes = Exercise.participantModules(current);
        List<String> participants = participantCodes.stream().map(ModuleCatalog::label).toList();
        boolean thisModuleActs = participantCodes.contains(client.moduleCode());
        task.setText((thisModuleActs ? "À VOUS · " : instructor ? "Facilitation · " : "Coordination · ")
            + Exercise.stepTitle(current) + "\n" + Exercise.instruction(current)
            + "\nModules attendus : " + String.join(", ", participants));
        progress.setProgress(current.status.equals("TERMINÉ") ? 1 : (double) current.number / count);

        if (custom) {
            List<String> ready = Exercise.requiredModules(current).stream()
                .filter(module -> state.get(Exercise.readyId(state, module)) != null)
                .map(ModuleCatalog::label).sorted().toList();
            List<String> waiting = Exercise.requiredModules(current).stream()
                .filter(module -> state.get(Exercise.readyId(state, module)) == null)
                .map(ModuleCatalog::label).sorted().toList();
            conditions.setText("Présence confirmée : " + (ready.isEmpty() ? "—" : String.join(", ", ready))
                + "\nEn attente : " + (waiting.isEmpty() ? "—" : String.join(", ", waiting))
                + "\n" + (client.connected() ? "Situation confirmée au dernier échange serveur" : "HORS LIGNE · dernière étape reçue")
                + " · " + client.status() + "\n"
                + (Exercise.confirmed(state) ? "Critère de l'étape confirmé par le service." : "Critère de l'étape encore attendu."));
        } else {
            List<String> ready = participantCodes.stream()
                .filter(module -> Exercise.moduleReady(state, module))
                .map(ModuleCatalog::label).sorted().toList();
            List<String> waiting = participantCodes.stream()
                .filter(module -> !Exercise.moduleReady(state, module))
                .map(ModuleCatalog::label).sorted().toList();
            String readiness = current.number == 0
                ? (Exercise.moduleReady(state, ModuleCatalog.PUBLIC_INFORMATION)
                    ? "Démarrage confirmé par Information du public; les autres modules peuvent rejoindre ensuite."
                    : "Démarrage en attente d'Information du public; les autres modules peuvent rejoindre ensuite.")
                : "Les présences sont indicatives; la progression dépend des actions de l'étape.";
            conditions.setText("Présences confirmées : " + (ready.isEmpty() ? "—" : String.join(", ", ready))
                + "\nÀ rejoindre : " + (waiting.isEmpty() ? "—" : String.join(", ", waiting))
                + "\n" + readiness
                + "\n" + (client.connected() ? "Situation confirmée au dernier échange serveur" : "HORS LIGNE · dernière étape connue")
                + " · " + client.status() + "\n"
                + (Exercise.confirmed(state) ? "Conditions confirmées par le service." : "Actions de cette étape encore attendues."));
        }

        List<String> rows = new ArrayList<>();
        SimulationScenario scenario = Exercise.scenario(current);
        for (int i = 0; i < count; i++) {
            String marker = i < current.number ? "✓ " : i == current.number ? "▶ " : "○ ";
            if (scenario == null) {
                rows.add(marker + (i + 1) + " · " + Exercise.STEPS.get(i).title()
                    + " · " + String.join(", ", Exercise.participantModules(Exercise.STEPS.get(i)).stream()
                        .map(ModuleCatalog::label).toList()));
            } else {
                SimulationScenario.TimelineStep step = scenario.timeline.get(i);
                rows.add(marker + (i + 1) + " · T+" + SimulationScenario.durationLabel(step.minutesFromStart)
                    + " · " + step.title + " · " + String.join(", ", step.participantModules.stream().map(ModuleCatalog::label).toList()));
            }
        }
        if (!steps.getItems().equals(rows)) steps.getItems().setAll(rows);
        if (jumpStep != null) {
            List<String> targets = new ArrayList<>();
            for (int i = 0; i < count; i++) targets.add((i + 1) + " · " + (scenario == null
                ? Exercise.STEPS.get(i).title() : scenario.timeline.get(i).title));
            if (!jumpStep.getItems().equals(targets)) {
                jumpStep.getItems().setAll(targets);
                jumpStep.getSelectionModel().select(Math.min(current.number, targets.size() - 1));
            }
        }
        ready.setText("Je confirme la présence · " + ModuleCatalog.label(client.moduleCode()));
        boolean canAcknowledge = custom
            ? Exercise.isRequiredModule(current, client.moduleCode())
            : participantCodes.contains(client.moduleCode());
        boolean alreadyReady = custom
            ? state.get(Exercise.readyId(state, client.moduleCode())) != null
            : Exercise.moduleReady(state, client.moduleCode());
        ready.setDisable(busy || !current.status.equals("ACTIVE") || !canAcknowledge || alreadyReady);
        next.setDisable(busy || !client.connected() || !current.status.equals("ACTIVE") || !Exercise.confirmed(state));
        pause.setDisable(busy || !current.status.equals("ACTIVE"));
        resume.setDisable(busy || !current.status.equals("PAUSE"));
        stop.setDisable(busy || Set.of("ARRÊTÉ", "TERMINÉ").contains(current.status));
        details.setDisable(!custom);
        classicScenario.setDisable(busy);
        startClassic.setDisable(busy);
        if (sample != null) sample.setDisable(busy);
        if (createScenario != null) createScenario.setDisable(busy);
        if (importJson != null) importJson.setDisable(busy);
    }
}
