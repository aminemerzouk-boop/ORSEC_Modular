package dz.orsec.core;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/** Read-only view of security-account events and the chained media archive audit. */
final class SecurityAuditPane extends BorderPane {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
        .withZone(ZoneId.systemDefault());
    private final ClientService client;
    private final Label status = new Label("Chargement de l’audit…");
    private final ListView<AccountService.AuditEvent> security = new ListView<>();
    private final ListView<MediaArchive.AuditEvent> media = new ListView<>();

    SecurityAuditPane(ClientService client) {
        this.client = client;
        setPadding(new Insets(14));
        Label title = new Label("Audit de sécurité et archive média");
        title.getStyleClass().add("page-title");
        Label note = new Label("Consultation réservée aux profils Administrateur, Directeur ou Auditeur affectés au module M13. Les chaînes sont conservées côté PC07.");
        note.setWrapText(true);
        status.getStyleClass().add("insight");
        security.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(AccountService.AuditEvent row, boolean empty) {
                super.updateItem(row, empty);
                setText(empty || row == null ? null : "#" + row.sequence() + " · " + TIME.format(Instant.ofEpochMilli(row.time()))
                    + " · " + row.actor() + " · " + row.action() + " · " + row.targetId()
                    + " · " + row.outcome() + "\nIP " + row.remoteAddress() + " · SHA-256 " + row.hash());
                setWrapText(true);
            }
        });
        media.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(MediaArchive.AuditEvent row, boolean empty) {
                super.updateItem(row, empty);
                setText(empty || row == null ? null : "#" + row.sequence() + " · " + TIME.format(Instant.ofEpochMilli(row.time()))
                    + " · " + row.actor() + " · " + row.action() + " · incident " + row.incidentId()
                    + (row.mediaId().isBlank() ? "" : " · média " + row.mediaId()) + "\nSHA-256 " + row.hash());
                setWrapText(true);
            }
        });
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox accountTab = new VBox(8, new Label("CONNEXIONS · COMPTES · RÉVOCATIONS · ACCÈS REFUSÉS"), security);
        VBox mediaTab = new VBox(8, new Label("CONSULTATIONS · TÉLÉVERSEMENTS · EMPREINTES"), media);
        VBox.setVgrow(security, Priority.ALWAYS);
        VBox.setVgrow(media, Priority.ALWAYS);
        tabs.getTabs().addAll(new Tab("Audit des comptes", accountTab), new Tab("Audit média", mediaTab));
        Button reload = new Button("Actualiser l’audit");
        reload.setOnAction(event -> refresh());
        VBox body = new VBox(10, title, note, status, reload, tabs);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        setCenter(body);
        refresh();
    }

    private void refresh() {
        status.setText("Lecture et vérification des journaux PC07…");
        CompletableFuture.supplyAsync(() -> {
            try { return new AuditRows(client.securityAudit(), client.mediaAudit()); }
            catch (Exception error) { throw new RuntimeException(error); }
        }).whenComplete((rows, error) -> Platform.runLater(() -> {
            if (error != null) { status.setText("Audit indisponible · " + message(error)); return; }
            security.setItems(FXCollections.observableArrayList(rows.security()));
            media.setItems(FXCollections.observableArrayList(rows.media()));
            status.setText(rows.security().size() + " événement(s) compte/sécurité · "
                + rows.media().size() + " événement(s) archive média · chargés depuis PC07.");
        }));
    }

    private record AuditRows(java.util.List<AccountService.AuditEvent> security,
                             java.util.List<MediaArchive.AuditEvent> media) { }

    private static String message(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) current = current.getCause();
        String value = Objects.toString(current.getMessage(), current.getClass().getSimpleName());
        return value.length() > 240 ? value.substring(0, 240) : value;
    }
}
