package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;

import java.time.LocalDate;
import java.util.*;

/** Dedicated Croissant-Rouge workspace for Tichy ORSEC measure 05. */
final class HumanitarianWorkspace extends VBox {
    static final String TASK_KIND = "HUMANITARIAN_TASK";
    static final String UPDATE_KIND = "HUMANITARIAN_UPDATE";
    static final List<String> TASK_STATES = List.of("AFFECTÉE", "ACCEPTÉE", "REFUSÉE", "EN COURS", "TERMINÉE", "ANNULÉE");
    static final List<String> UPDATE_TYPES = List.of("DISPONIBILITÉ", "STOCK", "DISTRIBUTION");

    private final Window owner;
    private final ClientService client;
    private final Role post;
    private final AccountSession account;
    private final Runnable changed;
    private final ListView<Record> tasks = new ListView<>();
    private final ListView<Record> reports = new ListView<>();
    private final Label status = new Label();
    private String signature = "";

    HumanitarianWorkspace(Window owner, ClientService client, Role post, AccountSession account, Runnable changed) {
        super(10);
        this.owner = owner;
        this.client = client;
        this.post = post;
        this.account = account;
        this.changed = changed;
        setPadding(new Insets(12));
        boolean partner = account.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE;
        Label heading = new Label(partner ? "Croissant-Rouge algérien · espace partenaire"
            : "ORSEC Tichy · Mesure 05 · coordination humanitaire");
        heading.getStyleClass().add("page-title");
        Label note = new Label(partner
            ? "Acceptez les tâches qui vous sont attribuées et transmettez vos disponibilités, stocks et distributions. Le PC01/PC06 conserve la coordination."
            : "PC01/PC06 publient et attribuent les tâches; le partenaire répond et renseigne les moyens et distributions. Les actions partenaires restent attribuées au compte authentifié.");
        note.setWrapText(true);
        status.getStyleClass().add("insight");
        tasks.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(Record task, boolean empty) {
                super.updateItem(task, empty);
                setText(empty || task == null ? null : task.title + " · " + task.status + " · " + task.location
                    + (task.f("dueAt").isBlank() ? "" : " · échéance " + task.f("dueAt")));
            }
        });
        tasks.setPrefHeight(180);
        reports.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(Record row, boolean empty) {
                super.updateItem(row, empty);
                setText(empty || row == null ? null : row.title + " · " + row.f("reportType") + " · " + row.updated);
            }
        });
        reports.setPrefHeight(180);
        FlowPane actions = new FlowPane(8, 8);
        if (partner) {
            actions.getChildren().addAll(
                button("Accepter la tâche", () -> transition("ACCEPTÉE")),
                button("Refuser la tâche", () -> transition("REFUSÉE")),
                button("Démarrer la tâche", () -> transition("EN COURS")),
                button("Terminer la tâche", () -> transition("TERMINÉE")),
                button("Rapporter disponibilité / équipes", () -> report("DISPONIBILITÉ")),
                button("Rapporter stock", () -> report("STOCK")),
                button("Rapporter distribution", () -> report("DISTRIBUTION"))
            );
        } else if (isCommandPost()) {
            actions.getChildren().add(button("Attribuer une tâche au Croissant-Rouge", this::createTask));
        }
        getChildren().addAll(heading, note, status, TichyUi.text("TÂCHES PARTENAIRES · MESURE ORSEC 05", "eyebrow"), tasks,
            actions, TichyUi.text("COMPTES RENDUS PARTENAIRES · DISPONIBILITÉ · STOCK · DISTRIBUTION", "eyebrow"), reports);
        tasks.getSelectionModel().selectedItemProperty().addListener((obs, before, selected) -> updateActions(actions, partner));
        refresh();
    }

    private Button button(String text, Runnable action) {
        Button button = new Button(text);
        button.setOnAction(event -> action.run());
        return button;
    }

    private boolean isCommandPost() {
        return (post == Role.PC01 || post == Role.PC06)
            && account.profile() == SecurityProfile.RESPONSABLE_CRISE;
    }

    private void updateActions(FlowPane actions, boolean partner) {
        if (!partner) return;
        Record task = tasks.getSelectionModel().getSelectedItem();
        boolean assigned = task != null && task.f("partnerOrg").equals(account.organization());
        for (javafx.scene.Node node : actions.getChildren()) {
            if (node instanceof Button button) {
                String text = button.getText();
                boolean valid = assigned && switch (text) {
                    case "Accepter la tâche", "Refuser la tâche" -> task.status.equals("AFFECTÉE");
                    case "Démarrer la tâche" -> task.status.equals("ACCEPTÉE");
                    case "Terminer la tâche" -> Set.of("ACCEPTÉE", "EN COURS").contains(task.status);
                    case "Rapporter disponibilité / équipes", "Rapporter stock" -> !Set.of("REFUSÉE", "ANNULÉE", "TERMINÉE").contains(task.status);
                    case "Rapporter distribution" -> Set.of("ACCEPTÉE", "EN COURS", "TERMINÉE").contains(task.status);
                    default -> false;
                };
                button.setDisable(!valid);
            }
        }
    }

    void refresh() {
        State state = client.getState();
        String org = account.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE
            ? account.organization() : AccountService.PARTNER_ORGANIZATION;
        List<Record> taskRows = state.byKind(TASK_KIND).stream().filter(row -> row.f("partnerOrg").equals(org))
            .sorted(Comparator.comparingLong((Record row) -> row.updated).reversed()).toList();
        List<Record> reportRows = state.byKind(UPDATE_KIND).stream().filter(row -> row.f("partnerOrg").equals(org))
            .sorted(Comparator.comparingLong((Record row) -> row.updated).reversed()).toList();
        String next = taskRows.stream().map(row -> row.id + row.version + row.status).toList()
            + reportRows.stream().map(row -> row.id + row.version + row.status).toList().toString();
        if (!next.equals(signature)) {
            signature = next;
            String selectedId = Optional.ofNullable(tasks.getSelectionModel().getSelectedItem()).map(row -> row.id).orElse("");
            tasks.setItems(FXCollections.observableArrayList(taskRows));
            taskRows.stream().filter(row -> row.id.equals(selectedId)).findFirst().ifPresent(tasks.getSelectionModel()::select);
            reports.setItems(FXCollections.observableArrayList(reportRows));
        }
        long open = taskRows.stream().filter(row -> !Set.of("TERMINÉE", "ANNULÉE", "REFUSÉE").contains(row.status)).count();
        status.setText((client.connected() ? "PC07 en ligne" : "Travail local · transfert en attente si hors ligne")
            + " · " + taskRows.size() + " tâche(s) · " + open + " ouverte(s) · " + reportRows.size() + " rapport(s)");
    }

    private void createTask() {
        if (!isCommandPost()) return;
        Dialog<ButtonType> dialog = dialog("Attribuer une tâche humanitaire · Mesure 05");
        TextField title = new TextField();
        TextField category = new TextField("Ravitaillement / distribution");
        TextField location = new TextField("Tichy");
        TextField area = new TextField();
        TextField due = new TextField(LocalDate.now().plusDays(1).toString());
        TextArea instructions = new TextArea(); instructions.setWrapText(true); instructions.setPrefRowCount(4);
        VBox form = new VBox(8, labeled("Intitulé de la tâche *", title), labeled("Type", category),
            labeled("Commune / site", location), labeled("Secteur", area), labeled("Échéance (AAAA-MM-JJ)", due),
            labeled("Consigne validée par le commandement", instructions));
        form.setPadding(new Insets(10));
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(ButtonType.OK).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            if (title.getText().isBlank() || location.getText().isBlank()) {
                status.setText("Indiquez un intitulé et un site."); event.consume();
            }
        });
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        Record task = Record.of("HUM-TASK-" + UUID.randomUUID().toString().substring(0, 12), TASK_KIND,
            title.getText().trim(), Role.PC06.name(), "AFFECTÉE", instructions.getText().trim(), location.getText().trim(), 0, 0)
            .put("measureCode", "05").put("partnerOrg", AccountService.PARTNER_ORGANIZATION)
            .put("taskCategory", category.getText().trim()).put("area", area.getText().trim())
            .put("dueAt", due.getText().trim()).put("assignedBy", account.accountId());
        try {
            client.perform(Operation.create(post, task));
            changed.run();
            status.setText("Tâche attribuée localement; la transmission attend la connexion PC07 si nécessaire.");
        } catch (RuntimeException e) { status.setText(e.getMessage()); }
    }

    private void transition(String state) {
        Record current = tasks.getSelectionModel().getSelectedItem();
        if (current == null) return;
        Record updated = current.copy();
        updated.status = state;
        try {
            client.perform(Operation.edit(post, updated, current.version));
            changed.run();
        } catch (RuntimeException e) { status.setText(e.getMessage()); }
    }

    private void report(String type) {
        Record task = tasks.getSelectionModel().getSelectedItem();
        if (task == null) return;
        Dialog<ButtonType> dialog = dialog("Rapport partenaire · " + type.toLowerCase(Locale.ROOT));
        TextField title = new TextField();
        TextField volunteers = new TextField("0");
        TextField teams = new TextField("0");
        TextField stockName = new TextField();
        TextField stockQuantity = new TextField("0");
        TextField stockUnit = new TextField("unité");
        TextField distributed = new TextField("0");
        TextArea note = new TextArea(); note.setWrapText(true); note.setPrefRowCount(3);
        VBox form = new VBox(8, labeled("Intitulé / période", title), labeled("Équipes disponibles", teams),
            labeled("Bénévoles disponibles", volunteers), labeled("Article / stock", stockName),
            labeled("Quantité en stock", stockQuantity), labeled("Unité", stockUnit),
            labeled("Quantité distribuée", distributed), labeled("Observation", note));
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        try {
            int teamCount = count(teams.getText()), volunteerCount = count(volunteers.getText());
            int stockCount = count(stockQuantity.getText()), distributionCount = count(distributed.getText());
            if (type.equals("STOCK") && stockName.getText().isBlank()) throw new IllegalArgumentException("Précisez l’article concerné.");
            if (type.equals("DISTRIBUTION") && distributionCount <= 0) throw new IllegalArgumentException("La quantité distribuée doit être positive.");
            String label = title.getText().isBlank() ? type + " · " + task.title : title.getText().trim();
            Record update = Record.of("HUM-UPD-" + UUID.randomUUID().toString().substring(0, 12), UPDATE_KIND,
                label, Role.PC06.name(), "ENREGISTRÉ", note.getText().trim(), task.location, 0, 0)
                .put("taskId", task.id).put("measureCode", "05").put("partnerOrg", account.organization())
                .put("reportType", type).put("teamsAvailable", teamCount).put("volunteersAvailable", volunteerCount)
                .put("stockName", stockName.getText().trim()).put("stockQuantity", stockCount)
                .put("stockUnit", stockUnit.getText().trim()).put("distributedQuantity", distributionCount)
                .put("reportedByAccount", account.accountId()).put("reportingPeriod", title.getText().trim());
            client.perform(Operation.create(post, update));
            changed.run();
        } catch (RuntimeException e) { status.setText(e.getMessage()); }
    }

    private Dialog<ButtonType> dialog(String title) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setResizable(true);
        if (owner != null && owner.getScene() != null) dialog.getDialogPane().getStylesheets().add(getClass().getResource("retro.css").toExternalForm());
        return dialog;
    }

    private VBox labeled(String label, javafx.scene.Node field) {
        VBox box = new VBox(4, new Label(label), field);
        return box;
    }

    private static int count(String value) {
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < 0 || parsed > 1_000_000) throw new NumberFormatException();
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Les quantités doivent être des nombres entiers entre 0 et 1 000 000.");
        }
    }

    static boolean validPartnerUpdate(Record update, State state, String organization, String accountId) {
        if (update == null || !UPDATE_KIND.equals(update.kind) || !"ENREGISTRÉ".equals(update.status)
            || !AccountService.PARTNER_ORGANIZATION.equals(organization)
            || !AccountService.PARTNER_ORGANIZATION.equals(update.f("partnerOrg"))
            || !update.f("measureCode").equals("05") || update.f("taskId").isBlank()) return false;
        Record task = state.get(update.f("taskId"));
        if (task == null || !TASK_KIND.equals(task.kind) || !task.f("partnerOrg").equals(organization)
            || Set.of("REFUSÉE", "ANNULÉE").contains(task.status)) return false;
        if (!update.f("reportedByAccount").isBlank() && !update.f("reportedByAccount").equals(accountId)) return false;
        if (!UPDATE_TYPES.contains(update.f("reportType"))) return false;
        int teams = update.intField("teamsAvailable"), volunteers = update.intField("volunteersAvailable");
        int stock = update.intField("stockQuantity"), distributed = update.intField("distributedQuantity");
        if (teams < 0 || volunteers < 0 || stock < 0 || distributed < 0) return false;
        if (update.f("reportType").equals("STOCK") && update.f("stockName").isBlank()) return false;
        if (update.f("reportType").equals("DISTRIBUTION")
            && !Set.of("ACCEPTÉE", "EN COURS", "TERMINÉE").contains(task.status)) return false;
        return true;
    }

    static boolean validPartnerTransition(Record old, Record next, String organization) {
        if (old == null || next == null || !TASK_KIND.equals(old.kind) || !TASK_KIND.equals(next.kind)
            || !AccountService.PARTNER_ORGANIZATION.equals(organization)
            || !old.f("partnerOrg").equals(organization) || !sameTaskExceptState(old, next)) return false;
        return switch (old.status) {
            case "AFFECTÉE" -> Set.of("ACCEPTÉE", "REFUSÉE").contains(next.status);
            case "ACCEPTÉE" -> Set.of("EN COURS", "TERMINÉE").contains(next.status);
            case "EN COURS" -> next.status.equals("TERMINÉE");
            default -> false;
        };
    }

    private static boolean sameTaskExceptState(Record old, Record next) {
        return old.id.equals(next.id) && old.kind.equals(next.kind) && old.title.equals(next.title)
            && old.owner.equals(next.owner) && old.detail.equals(next.detail) && old.location.equals(next.location)
            && old.number == next.number && old.capacity == next.capacity && old.fields.equals(next.fields);
    }

    static void validate(State state, Role actorPost, Record proposed, Record old, AccountSession actor) {
        if (TASK_KIND.equals(proposed.kind)) {
            if (actor == null) throw new IllegalArgumentException("Session de compte requise pour la mesure humanitaire.");
            if (actor.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
                if (old == null || !validPartnerTransition(old, proposed, actor.organization())) {
                    throw new IllegalArgumentException("Le partenaire ne peut modifier que l’état d’une tâche qui lui est attribuée.");
                }
            } else {
                if (actor.profile() != SecurityProfile.RESPONSABLE_CRISE
                    || !Set.of(Role.PC01, Role.PC06).contains(actorPost)) {
                    throw new IllegalArgumentException("La création et la coordination des tâches relèvent de PC01/PC06.");
                }
                if (!proposed.f("measureCode").equals("05")
                    || !proposed.f("partnerOrg").equals(AccountService.PARTNER_ORGANIZATION)
                    || !Set.of("AFFECTÉE", "ACCEPTÉE", "REFUSÉE", "EN COURS", "TERMINÉE", "ANNULÉE").contains(proposed.status)) {
                    throw new IllegalArgumentException("Tâche de la mesure ORSEC 05 invalide.");
                }
                if (old == null) {
                    if (!proposed.status.equals("AFFECTÉE") || !proposed.owner.equals(Role.PC06.name())) {
                        throw new IllegalArgumentException("Une tâche partenaire commence affectée au PC06.");
                    }
                } else if (!old.f("partnerOrg").equals(proposed.f("partnerOrg"))
                    || !old.f("measureCode").equals(proposed.f("measureCode"))) {
                    throw new IllegalArgumentException("Le périmètre du partenaire et la mesure sont immuables.");
                }
            }
        } else if (UPDATE_KIND.equals(proposed.kind)) {
            if (actor == null || actor.profile() != SecurityProfile.PARTENAIRE_HUMANITAIRE || old != null
                || !validPartnerUpdate(proposed, state, actor.organization(), actor.accountId())) {
                throw new IllegalArgumentException("Rapport partenaire ou tâche associée invalide.");
            }
        }
    }

    private void onRefresh(Runnable action) { action.run(); }
}
