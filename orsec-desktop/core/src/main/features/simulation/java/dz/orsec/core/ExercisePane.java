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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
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
    private final ComboBox<String> scenarios = new ComboBox<>(), jumpStep = new ComboBox<>();
    private final FlowPane actors = new FlowPane(6, 4);
    private final Button next, pause, resume, stop, ready, start, sample, importJson, jump, details;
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
        scenarios.getItems().setAll(Exercise.SCENARIOS);
        scenarios.setValue("Incendie");

        start = UiKit.button("Démarrer / recommencer le scénario classique", this::startLegacy);
        sample = UiKit.button("Charger le scénario Protection civile", () -> openScenario(SimulationScenario.protectionCivil()));
        importJson = UiKit.button("Importer un scénario JSON…", this::chooseScenario);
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

        getChildren().addAll(title, progress, actors, task, ready, conditions, details);
        if (instructor) {
            HBox legacy = new HBox(8, scenarios, start);
            FlowPane importControls = new FlowPane(8, 6, sample, importJson);
            FlowPane controls = new FlowPane(8, 6, next, pause, resume, stop);
            getChildren().addAll(legacy, importControls, controls);
            getChildren().add(new FlowPane(8, 6, jumpStep, jump));
        }
        getChildren().addAll(steps, status, UiKit.text(
            "Session DEMO isolée · le module Expertise et bilan pilote l'exercice partagé. Les scénarios JSON sont des données uniquement : aucun script n'est exécuté. Le service valide aussi le contenu avant d'archiver et de publier la session.",
            "hint"));
        refresh();
    }

    private void startLegacy() {
        State s = client.getState();
        Record current = Exercise.current(s);
        if (current != null) {
            Alert alert = confirm("Recommencer la session ?",
                "Une nouvelle session DEMO sera créée. La session précédente sera archivée et les caches locaux resteront séparés.");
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
            : scenarios.getValue();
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
        if (current == null) return;
        if (Exercise.custom(current)) {
            String module = client.moduleCode();
            if (!Exercise.isRequiredModule(current, module)) {
                status.setText("Ce module est indiqué comme appui facultatif dans le scénario.");
                return;
            }
            String id = Exercise.readyId(state, module);
            if (state.get(id) == null) {
                Record acknowledgement = Record.of(id, "EXERCISE_ACK",
                    "Présence confirmée · " + ModuleCatalog.label(module), role.name(), "PRÊT",
                    "Présence déclarée pour une session DEMO uniquement.", current.location, 0, 0)
                    .put("module", module).put("run", Exercise.run(state)).put("scenarioId", current.f("scenarioId"));
                client.perform(client.createOperation(acknowledgement));
                sync.run();
                refresh();
            }
            return;
        }
        String id = Exercise.readyId(state, role);
        if (state.get(id) == null) {
            Record acknowledgement = Record.of(id, "EXERCISE_ACK", "Prêt · " + role,
                role.name(), "PRÊT", "", current.location, 0, 0);
            client.perform(client.createOperation(acknowledgement));
            sync.run();
            refresh();
        }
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
                ? "Choisissez le scénario classique, chargez le scénario Protection civile fourni ou importez un fichier JSON validé. Le service DEMO conserve une archive isolée par session."
                : "Le module Expertise et bilan démarre l'exercice DEMO partagé. Connectez le module assigné pour rejoindre la session.");
            progress.setProgress(0);
            ready.setDisable(true);
            next.setDisable(true);
            pause.setDisable(true);
            resume.setDisable(true);
            stop.setDisable(true);
            details.setDisable(true);
            if (start != null) start.setDisable(busy);
            if (sample != null) sample.setDisable(busy);
            if (importJson != null) importJson.setDisable(busy);
            conditions.setText(client.connected() ? "Aucune session DEMO active." : "Service indisponible · cache du module conservé.");
            steps.getItems().clear();
            return;
        }

        int count = Exercise.stepCount(current);
        title.setText(current.title + " · " + current.status + " · étape " + (current.number + 1) + "/" + count);
        if (!displayedRun.equals(Exercise.run(state))) {
            displayedRun = Exercise.run(state);
            if (Exercise.scenario(current) == null) scenarios.setValue(current.f("scenario"));
        }
        Exercise.actorBadges(actors, state);
        boolean custom = Exercise.custom(current);
        List<String> participants = custom
            ? Exercise.participantModules(current).stream().map(ModuleCatalog::label).toList()
            : Exercise.step(current).actors().stream().sorted().toList();
        task.setText((participants.contains(custom ? ModuleCatalog.label(client.moduleCode()) : role.name())
                ? "À VOUS · " : "Coordination · ")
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
            conditions.setText("Prêts : " + String.join(", ", Arrays.stream(Role.values())
                .filter(r -> state.get(Exercise.readyId(state, r)) != null).map(Enum::name).toList())
                + " · attendus : " + String.join(", ", Arrays.stream(Role.values())
                .filter(r -> state.get(Exercise.readyId(state, r)) == null).map(Enum::name).toList())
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
                    + " · " + String.join(", ", new TreeSet<>(Exercise.STEPS.get(i).actors())));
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
        ready.setText(custom ? "Je confirme la présence de mon module · " + ModuleCatalog.label(client.moduleCode())
            : "Je suis prêt sur ce poste · " + role.name());
        ready.setDisable(busy || !current.status.equals("ACTIVE") || (custom
            ? !Exercise.isRequiredModule(current, client.moduleCode())
                || state.get(Exercise.readyId(state, client.moduleCode())) != null
            : state.get(Exercise.readyId(state, role)) != null));
        next.setDisable(busy || !client.connected() || !current.status.equals("ACTIVE") || !Exercise.confirmed(state));
        pause.setDisable(busy || !current.status.equals("ACTIVE"));
        resume.setDisable(busy || !current.status.equals("PAUSE"));
        stop.setDisable(busy || Set.of("ARRÊTÉ", "TERMINÉ").contains(current.status));
        details.setDisable(!custom);
        if (start != null) start.setDisable(busy);
        if (sample != null) sample.setDisable(busy);
        if (importJson != null) importJson.setDisable(busy);
    }
}
