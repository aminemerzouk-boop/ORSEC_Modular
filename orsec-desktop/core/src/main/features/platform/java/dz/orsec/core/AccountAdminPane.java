package dz.orsec.core;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Account provisioning by security profile and module assignment, with no PC post selector. */
final class AccountAdminPane extends BorderPane {
    private final ClientService client;
    private final TableView<AccountService.AccountSummary> table = new TableView<>();
    private final TextField username = new TextField();
    private final TextField displayName = new TextField();
    private final PasswordField password = new PasswordField();
    private final PasswordField passwordConfirm = new PasswordField();
    private final ComboBox<SecurityProfile> profile = new ComboBox<>(FXCollections.observableArrayList(SecurityProfile.values()));
    private final TextField organization = new TextField();
    private final ComboBox<String> personnelModule = new ComboBox<>();
    private final ComboBox<AccountService.PersonnelChoice> personnel = new ComboBox<>();
    private final CheckBox active = new CheckBox("Compte actif");
    private final VBox moduleOptions = new VBox(5);
    private final Label status = new Label();
    private final Button save = new Button();
    private final List<CheckBox> moduleChecks = new ArrayList<>();
    private AccountService.AccountSummary selected;
    private boolean loadingForm;
    private String pendingPersonnelId = "";
    private long personnelLoadGeneration;

    AccountAdminPane(ClientService client) {
        this.client = Objects.requireNonNull(client);
        setPadding(new Insets(14));
        Label title = new Label("Comptes individuels · affectations par module");
        title.getStyleClass().add("page-title");
        Label explanation = new Label("Le profil de sécurité définit les capacités du compte. Les accès opérationnels se gèrent par affectation aux modules ORSEC; aucun rôle de poste n’est stocké.");
        explanation.setWrapText(true);
        status.getStyleClass().add("insight");
        configureTable();
        configureForm();
        Button fresh = new Button("Nouveau compte");
        fresh.setOnAction(event -> clearForm());
        Button reload = new Button("Actualiser les comptes");
        reload.setOnAction(event -> loadAccounts());
        HBox heading = new HBox(10, title, new Region(), reload);
        HBox.setHgrow(heading.getChildren().get(1), Priority.ALWAYS);
        VBox left = new VBox(10, new HBox(8, fresh), table);
        VBox.setVgrow(table, Priority.ALWAYS);
        ScrollPane formScroll = new ScrollPane(form());
        formScroll.setFitToWidth(true);
        formScroll.setPrefWidth(470);
        formScroll.setMinWidth(360);
        HBox content = new HBox(14, left, formScroll);
        HBox.setHgrow(left, Priority.ALWAYS);
        VBox root = new VBox(12, heading, explanation, status, content);
        VBox.setVgrow(content, Priority.ALWAYS);
        setCenter(root);
        table.getSelectionModel().selectedItemProperty().addListener((obs, before, row) -> select(row));
        profile.valueProperty().addListener((obs, before, value) -> profileChanged(value));
        personnelModule.valueProperty().addListener((obs, before, value) -> loadPersonnelOptions(pendingPersonnelId));
        loadAccounts();
        clearForm();
    }

    private void configureTable() {
        table.setPlaceholder(new Label("Aucun compte provisionné."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        TableColumn<AccountService.AccountSummary, String> user = new TableColumn<>("Utilisateur");
        user.setCellValueFactory(row -> new javafx.beans.property.SimpleStringProperty(row.getValue().username()));
        TableColumn<AccountService.AccountSummary, String> identity = new TableColumn<>("Identité / modules");
        identity.setCellValueFactory(row -> new javafx.beans.property.SimpleStringProperty(
            row.getValue().displayName() + " · " + row.getValue().modules().size() + " module(s)"));
        TableColumn<AccountService.AccountSummary, String> security = new TableColumn<>("Profil / état");
        security.setCellValueFactory(row -> new javafx.beans.property.SimpleStringProperty(
            row.getValue().profile().label() + " · " + (row.getValue().active() ? "Actif" : "Désactivé")));
        table.getColumns().setAll(List.of(user, identity, security));
        table.setPrefHeight(420);
    }

    private void configureForm() {
        username.setPromptText("ex. prenom.nom");
        displayName.setPromptText("Nom affiché");
        password.setPromptText("Au moins 12 caractères");
        passwordConfirm.setPromptText("Confirmer le mot de passe");
        profile.setMaxWidth(Double.MAX_VALUE);
        organization.setText(AccountService.PARTNER_ORGANIZATION);
        organization.setEditable(false);
        organization.setDisable(true);
        personnelModule.getItems().setAll(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH);
        personnelModule.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(String code) { return code == null ? "" : ModuleCatalog.label(code); }
            @Override public String fromString(String value) { return null; }
        });
        personnelModule.setMaxWidth(Double.MAX_VALUE);
        personnel.setPromptText("Sélectionnez une fiche du module choisi");
        personnel.setMaxWidth(Double.MAX_VALUE);
        personnel.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(AccountService.PersonnelChoice choice) {
                return choice == null ? "" : choice.name() + " · " + choice.id() + " · " + ModuleCatalog.label(choice.module());
            }
            @Override public AccountService.PersonnelChoice fromString(String value) { return null; }
        });
        active.setSelected(true);
        save.setText("Créer le compte");
        save.getStyleClass().add("primary");
        save.setOnAction(event -> persist());
    }

    private VBox form() {
        VBox box = new VBox(9);
        box.getStyleClass().add("form-section");
        box.getChildren().addAll(
            heading("IDENTITÉ INDIVIDUELLE"), labeled("Nom d’utilisateur *", username),
            labeled("Nom affiché *", displayName), labeled("Mot de passe *", password),
            labeled("Confirmation du mot de passe *", passwordConfirm),
            heading("PROFIL ET MODULES"), labeled("Profil de sécurité *", profile),
            labeled("Modules affectés *", moduleOptions),
            labeled("Module de rattachement de la fiche personnel", personnelModule),
            labeled("Fiche personnel vérifiée (Opérateur)", personnel),
            labeled("Organisme partenaire", organization), active, save,
            new Label("Les mots de passe sont hachés côté service. Un mot de passe vide en modification conserve l’existant; toute modification révoque les sessions actives."));
        return box;
    }

    private Label heading(String value) {
        Label label = new Label(value);
        label.getStyleClass().add("eyebrow");
        return label;
    }

    private VBox labeled(String text, javafx.scene.Node field) {
        return new VBox(4, new Label(text), field);
    }

    private void profileChanged(SecurityProfile value) {
        if (loadingForm || value == null) return;
        boolean partner = value == SecurityProfile.PARTENAIRE_HUMANITAIRE;
        organization.setDisable(!partner);
        organization.setText(partner ? AccountService.PARTNER_ORGANIZATION : "");
        boolean personnelAllowed = value == SecurityProfile.OPERATEUR;
        personnel.setDisable(!personnelAllowed);
        personnelModule.setDisable(!personnelAllowed);
        rebuildModules(ModuleCatalog.defaultFor(value));
        if (personnelAllowed) loadPersonnelOptions(pendingPersonnelId);
        else clearPersonnelOptions();
    }

    private void clearPersonnelOptions() {
        personnelLoadGeneration++;
        pendingPersonnelId = "";
        personnel.getItems().clear();
        personnel.setValue(null);
    }

    private void loadPersonnelOptions(String selectedId) {
        SecurityProfile chosenProfile = profile.getValue();
        String requestedModule = personnelModule.getValue();
        if (loadingForm || chosenProfile != SecurityProfile.OPERATEUR || requestedModule == null
            || !selectedModules().contains(requestedModule)) {
            if (chosenProfile != SecurityProfile.OPERATEUR) clearPersonnelOptions();
            else { personnel.getItems().clear(); personnel.setValue(null); }
            return;
        }
        pendingPersonnelId = Objects.toString(selectedId, "");
        long requestId = ++personnelLoadGeneration;
        CompletableFuture.supplyAsync(() -> {
            try { return client.personnelChoices(requestedModule); }
            catch (IOException error) { throw new RuntimeException(error); }
        }).whenComplete((rows, error) -> Platform.runLater(() -> {
            if (requestId != personnelLoadGeneration || profile.getValue() != SecurityProfile.OPERATEUR
                || !Objects.equals(personnelModule.getValue(), requestedModule)) return;
            if (error != null) {
                personnel.getItems().clear(); personnel.setValue(null);
                status.setText("Fiches personnel indisponibles · " + message(error));
                return;
            }
            personnel.getItems().setAll(rows);
            AccountService.PersonnelChoice selectedChoice = rows.stream()
                .filter(choice -> choice.id().equals(pendingPersonnelId)).findFirst().orElse(null);
            personnel.setValue(selectedChoice);
            if (!pendingPersonnelId.isBlank() && selectedChoice == null) {
                status.setText("La fiche personnel précédente n’est plus disponible dans ce module; choisissez une fiche valide ou retirez le lien.");
            }
        }));
    }

    private void rebuildModules(Collection<String> selectedCodes) {
        moduleOptions.getChildren().clear();
        moduleChecks.clear();
        SecurityProfile chosenProfile = profile.getValue();
        if (chosenProfile == null) return;
        Set<String> selected = new HashSet<>(selectedCodes == null ? List.of() : selectedCodes);
        for (ModuleCatalog.Module module : ModuleCatalog.modules()) {
            String code = module.code();
            if (!ModuleCatalog.allowedFor(chosenProfile).contains(code)) continue;
            CheckBox check = new CheckBox(module.label());
            check.setUserData(code);
            check.setSelected(selected.contains(code));
            check.selectedProperty().addListener((obs, before, value) -> {
                if (value && moduleOptions.getChildren().size() > 0 &&
                    (ModuleCatalog.RESCUE.equals(personnelModule.getValue()) || ModuleCatalog.HEALTH.equals(personnelModule.getValue()))) {
                    loadPersonnelOptions(pendingPersonnelId);
                }
            });
            moduleChecks.add(check);
            moduleOptions.getChildren().add(check);
        }
        moduleOptions.setPadding(new Insets(5));
        moduleOptions.setMaxHeight(270);
    }

    private List<String> selectedModules() {
        return moduleChecks.stream().filter(CheckBox::isSelected)
            .map(check -> Objects.toString(check.getUserData(), "")).filter(value -> !value.isBlank()).toList();
    }

    private void loadAccounts() {
        status.setText("Chargement des comptes…");
        CompletableFuture.supplyAsync(() -> {
            try { return client.accounts(); }
            catch (IOException error) { throw new RuntimeException(error); }
        }).whenComplete((rows, error) -> Platform.runLater(() -> {
            if (error != null) { status.setText("Impossible de charger les comptes · " + message(error)); return; }
            table.getItems().setAll(rows);
            status.setText(rows.size() + " compte(s) individuel(s) · les modules affectés sont conservés sans rôle de poste.");
        }));
    }

    private void select(AccountService.AccountSummary row) {
        if (row == null) return;
        selected = row;
        loadingForm = true;
        username.setText(row.username());
        displayName.setText(row.displayName());
        profile.setValue(row.profile());
        organization.setText(row.organization());
        pendingPersonnelId = row.personnelId();
        active.setSelected(row.active());
        password.clear(); passwordConfirm.clear();
        organization.setDisable(row.profile() != SecurityProfile.PARTENAIRE_HUMANITAIRE);
        personnel.setDisable(row.profile() != SecurityProfile.OPERATEUR);
        personnelModule.setDisable(row.profile() != SecurityProfile.OPERATEUR);
        rebuildModules(row.modules());
        String personModule = row.modules().stream()
            .filter(code -> Set.of(ModuleCatalog.RESCUE, ModuleCatalog.HEALTH).contains(code)).findFirst().orElse(null);
        personnelModule.setValue(personModule);
        loadingForm = false;
        if (row.profile() == SecurityProfile.OPERATEUR && personModule != null && !row.personnelId().isBlank()) {
            loadPersonnelOptions(row.personnelId());
        } else clearPersonnelOptions();
        save.setText(row.id().equals(client.session().accountId())
            ? "Impossible de modifier son propre compte" : "Enregistrer les modifications");
        save.setDisable(row.id().equals(client.session().accountId()));
    }

    private void clearForm() {
        selected = null;
        loadingForm = true;
        table.getSelectionModel().clearSelection();
        username.clear(); displayName.clear(); password.clear(); passwordConfirm.clear();
        profile.setValue(SecurityProfile.RESPONSABLE_CRISE);
        organization.clear(); pendingPersonnelId = ""; personnelModule.setValue(null);
        personnel.getItems().clear(); personnel.setValue(null); active.setSelected(true);
        loadingForm = false;
        profileChanged(profile.getValue());
        save.setText("Créer le compte"); save.setDisable(false);
    }

    private void persist() {
        String secret = password.getText();
        if (!secret.equals(passwordConfirm.getText())) { status.setText("La confirmation du mot de passe ne correspond pas."); return; }
        if (selected == null && secret.isBlank()) { status.setText("Un mot de passe initial est requis pour créer le compte."); return; }
        AccountService.ProvisionRequest request = new AccountService.ProvisionRequest(
            username.getText(), displayName.getText(), secret, profile.getValue(), selectedModules(),
            profile.getValue() == SecurityProfile.PARTENAIRE_HUMANITAIRE ? AccountService.PARTNER_ORGANIZATION : "",
            personnel.getValue() == null ? "" : personnel.getValue().id(), active.isSelected());
        AccountService.AccountSummary target = selected;
        password.clear(); passwordConfirm.clear(); save.setDisable(true);
        status.setText(target == null ? "Création sécurisée du compte…" : "Mise à jour du compte et révocation des sessions…");
        CompletableFuture.supplyAsync(() -> {
            try { return target == null ? client.createAccount(request) : client.updateAccount(target.id(), request); }
            catch (IOException error) { throw new RuntimeException(error); }
        }).whenComplete((row, error) -> Platform.runLater(() -> {
            save.setDisable(false);
            if (error != null) { status.setText("Enregistrement refusé · " + message(error)); return; }
            status.setText("Compte enregistré · " + row.username() + " · " + row.profile().label()
                + " · " + row.modules().size() + " module(s)");
            loadAccounts();
            if (selected == target) { table.getSelectionModel().clearSelection(); selected = null; save.setText("Créer le compte"); }
        }));
    }

    private static String message(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) current = current.getCause();
        String text = Objects.toString(current.getMessage(), current.getClass().getSimpleName());
        return text.length() > 240 ? text.substring(0, 240) : text;
    }
}
