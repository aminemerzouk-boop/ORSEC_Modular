package dz.orsec.core;

import dz.orsec.core.Domain.Role;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** PC07 administrator account provisioning; profile, post and module assignment stay independent. */
final class AccountAdminPane extends BorderPane {
    private final Window owner;
    private final ClientService client;
    private final TableView<AccountService.AccountSummary> table = new TableView<>();
    private final TextField username = new TextField();
    private final TextField displayName = new TextField();
    private final PasswordField password = new PasswordField();
    private final PasswordField passwordConfirm = new PasswordField();
    private final ComboBox<SecurityProfile> profile = new ComboBox<>(FXCollections.observableArrayList(SecurityProfile.values()));
    private final ComboBox<Role> post = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
    private final TextField organization = new TextField();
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

    AccountAdminPane(Window owner, ClientService client) {
        this.owner = owner;
        this.client = client;
        setPadding(new Insets(14));
        Label title = new Label("Comptes individuels · PC07");
        title.getStyleClass().add("page-title");
        Label explanation = new Label("Le profil Cahier détermine les capacités, le poste PC01–PC07 identifie l’organisme opérationnel, et les modules sont affectés séparément selon le catalogue des postes.");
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
        post.valueProperty().addListener((obs, before, value) -> postChanged(value));
        loadAccounts();
        clearForm();
    }

    private void configureTable() {
        table.setPlaceholder(new Label("Aucun compte provisionné."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        TableColumn<AccountService.AccountSummary, String> user = new TableColumn<>("Utilisateur");
        user.setCellValueFactory(row -> new javafx.beans.property.SimpleStringProperty(row.getValue().username()));
        TableColumn<AccountService.AccountSummary, String> identity = new TableColumn<>("Identité / poste");
        identity.setCellValueFactory(row -> new javafx.beans.property.SimpleStringProperty(
            row.getValue().displayName() + " · " + row.getValue().post().name()));
        TableColumn<AccountService.AccountSummary, String> security = new TableColumn<>("Profil / état");
        security.setCellValueFactory(row -> new javafx.beans.property.SimpleStringProperty(
            row.getValue().profile().label() + " · " + (row.getValue().active() ? "Actif" : "Désactivé")));
        table.getColumns().setAll(user, identity, security);
        table.setPrefHeight(420);
    }

    private void configureForm() {
        username.setPromptText("ex. prenom.nom");
        displayName.setPromptText("Nom affiché");
        password.setPromptText("Au moins 12 caractères");
        passwordConfirm.setPromptText("Confirmer le mot de passe");
        profile.setMaxWidth(Double.MAX_VALUE);
        post.setMaxWidth(Double.MAX_VALUE);
        organization.setText(AccountService.PARTNER_ORGANIZATION);
        organization.setEditable(false);
        organization.setDisable(true);
        personnel.setPromptText("Sélectionnez une fiche du PC02 ou PC04");
        personnel.setMaxWidth(Double.MAX_VALUE);
        personnel.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(AccountService.PersonnelChoice choice) {
                return choice == null ? "" : choice.name() + " · " + choice.id() + " · " + choice.post().name();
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
            heading("ATTRIBUTS DISTINCTS"), labeled("Profil de sécurité du Cahier *", profile),
            labeled("Poste opérationnel PC01–PC07 *", post), labeled("Modules affectés *", moduleOptions),
            labeled("Fiche personnel vérifiée (Opérateur PC02/PC04)", personnel),
            labeled("Organisme partenaire", organization),
            active, save,
            new Label("Les mots de passe sont hachés côté PC07; un mot de passe vide en modification conserve l’existant. Une modification de compte révoque ses sessions actives."));
        return box;
    }

    private Label heading(String value) {
        Label label = new Label(value);
        label.getStyleClass().add("eyebrow");
        return label;
    }

    private VBox labeled(String text, javafx.scene.Node field) {
        VBox wrapper = new VBox(4, new Label(text), field);
        return wrapper;
    }

    private void profileChanged(SecurityProfile value) {
        if (loadingForm || value == null) return;
        if (value == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
            post.setValue(Role.PC06);
            post.setDisable(true);
            organization.setDisable(false);
            organization.setText(AccountService.PARTNER_ORGANIZATION);
        } else {
            post.setDisable(false);
            organization.setText("");
            organization.setDisable(true);
        }
        boolean personnelAllowed = value == SecurityProfile.OPERATEUR && post.getValue() != null
            && Set.of(Role.PC02, Role.PC04).contains(post.getValue());
        personnel.setDisable(!personnelAllowed);
        rebuildModules(ModuleCatalog.defaultFor(value, post.getValue()));
        if (personnelAllowed) loadPersonnelOptions(pendingPersonnelId);
        else clearPersonnelOptions();
    }

    private void postChanged(Role value) {
        if (loadingForm || value == null || profile.getValue() == null) return;
        rebuildModules(ModuleCatalog.defaultFor(profile.getValue(), value));
        if (profile.getValue() == SecurityProfile.OPERATEUR && Set.of(Role.PC02, Role.PC04).contains(value)) {
            personnel.setDisable(false);
            loadPersonnelOptions(pendingPersonnelId);
        } else {
            personnel.setDisable(true);
            clearPersonnelOptions();
        }
    }

    private void clearPersonnelOptions() {
        personnelLoadGeneration++;
        pendingPersonnelId = "";
        personnel.getItems().clear();
        personnel.setValue(null);
    }

    private void loadPersonnelOptions(String selectedId) {
        Role requestedPost = post.getValue();
        if (profile.getValue() != SecurityProfile.OPERATEUR || requestedPost == null
            || !Set.of(Role.PC02, Role.PC04).contains(requestedPost)) {
            clearPersonnelOptions();
            return;
        }
        pendingPersonnelId = Objects.toString(selectedId, "");
        long requestId = ++personnelLoadGeneration;
        CompletableFuture.supplyAsync(() -> {
            try { return client.personnelChoices(requestedPost); }
            catch (IOException error) { throw new RuntimeException(error); }
        }).whenComplete((rows, error) -> Platform.runLater(() -> {
            if (requestId != personnelLoadGeneration || profile.getValue() != SecurityProfile.OPERATEUR
                || post.getValue() != requestedPost) return;
            if (error != null) {
                personnel.getItems().clear();
                personnel.setValue(null);
                status.setText("Fiches personnel indisponibles · " + message(error));
                return;
            }
            personnel.getItems().setAll(rows);
            AccountService.PersonnelChoice selected = rows.stream()
                .filter(choice -> choice.id().equals(pendingPersonnelId)).findFirst().orElse(null);
            personnel.setValue(selected);
            if (!pendingPersonnelId.isBlank() && selected == null) {
                status.setText("La fiche personnel précédemment liée n’est plus disponible; choisissez une fiche valide ou retirez le lien.");
            }
        }));
    }

    private void rebuildModules(Collection<String> selectedCodes) {
        moduleOptions.getChildren().clear();
        moduleChecks.clear();
        SecurityProfile chosenProfile = profile.getValue();
        Role chosenPost = post.getValue();
        if (chosenProfile == null || chosenPost == null) return;
        Set<String> selected = new HashSet<>(selectedCodes == null ? List.of() : selectedCodes);
        List<String> codes = ModuleCatalog.allowedFor(chosenPost).stream().sorted().toList();
        for (String code : codes) {
            String label = moduleLabel(code);
            CheckBox check = new CheckBox(code + " · " + label);
            check.setSelected(selected.contains(code));
            moduleChecks.add(check);
            moduleOptions.getChildren().add(check);
        }
        moduleOptions.setPadding(new Insets(5));
        moduleOptions.setMaxHeight(240);
    }

    private String moduleLabel(String code) {
        if (code.startsWith("TICHY_MEASURE_")) {
            try {
                int measure = Integer.parseInt(code.substring(code.length() - 2));
                return "Mesure Tichy · " + TichyPlan.baseMeasure(TichyPlan.REFERENCE, measure).title;
            } catch (RuntimeException ignored) { return "Mesure territoriale"; }
        }
        return ModuleCatalog.modules().stream().filter(module -> module.code().equals(code))
            .map(ModuleCatalog.Module::label).findFirst().orElse("Module ORSEC");
    }

    private void loadAccounts() {
        status.setText("Chargement des comptes PC07…");
        CompletableFuture.supplyAsync(() -> {
            try { return client.accounts(); }
            catch (IOException error) { throw new RuntimeException(error); }
        }).whenComplete((rows, error) -> Platform.runLater(() -> {
            if (error != null) { status.setText("Impossible de charger les comptes · " + message(error)); return; }
            table.getItems().setAll(rows);
            status.setText(rows.size() + " compte(s) individuel(s) · aucun mot de passe n’est renvoyé au client.");
        }));
    }

    private void select(AccountService.AccountSummary row) {
        if (row == null) return;
        selected = row;
        loadingForm = true;
        username.setText(row.username());
        displayName.setText(row.displayName());
        profile.setValue(row.profile());
        post.setValue(row.post());
        organization.setText(row.organization());
        pendingPersonnelId = row.personnelId();
        active.setSelected(row.active());
        password.clear();
        passwordConfirm.clear();
        post.setDisable(row.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE);
        organization.setDisable(row.profile() != SecurityProfile.PARTENAIRE_HUMANITAIRE);
        personnel.setDisable(row.profile() != SecurityProfile.OPERATEUR
            || !Set.of(Role.PC02, Role.PC04).contains(row.post()));
        rebuildModules(row.modules());
        loadingForm = false;
        if (row.profile() == SecurityProfile.OPERATEUR && Set.of(Role.PC02, Role.PC04).contains(row.post())) {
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
        post.setValue(client.role());
        organization.clear(); pendingPersonnelId = ""; personnel.getItems().clear(); personnel.setValue(null); active.setSelected(true);
        loadingForm = false;
        profileChanged(profile.getValue());
        save.setText("Créer le compte");
        save.setDisable(false);
    }

    private void persist() {
        String secret = password.getText();
        if (!secret.equals(passwordConfirm.getText())) { status.setText("La confirmation du mot de passe ne correspond pas."); return; }
        if (selected == null && secret.isBlank()) { status.setText("Un mot de passe initial est requis pour créer le compte."); return; }
        List<String> modules = moduleChecks.stream().filter(CheckBox::isSelected)
            .map(check -> check.getText().substring(0, check.getText().indexOf(" · "))).toList();
        AccountService.ProvisionRequest request = new AccountService.ProvisionRequest(
            username.getText(), displayName.getText(), secret, profile.getValue(), post.getValue(), modules,
            profile.getValue() == SecurityProfile.PARTENAIRE_HUMANITAIRE ? AccountService.PARTNER_ORGANIZATION : "",
            personnel.getValue() == null ? "" : personnel.getValue().id(), active.isSelected());
        AccountService.AccountSummary target = selected;
        password.clear(); passwordConfirm.clear();
        save.setDisable(true);
        status.setText(target == null ? "Création sécurisée du compte…" : "Mise à jour du compte et révocation des sessions…");
        CompletableFuture.supplyAsync(() -> {
            try { return target == null ? client.createAccount(request) : client.updateAccount(target.id(), request); }
            catch (IOException error) { throw new RuntimeException(error); }
        }).whenComplete((row, error) -> Platform.runLater(() -> {
            save.setDisable(false);
            if (error != null) { status.setText("Enregistrement refusé · " + message(error)); return; }
            status.setText("Compte enregistré · " + row.username() + " · " + row.profile().label() + " · " + row.post().name()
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
