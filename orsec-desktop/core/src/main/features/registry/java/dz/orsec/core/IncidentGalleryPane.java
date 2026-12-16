package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

/** Shared multi-photo incident gallery backed by the per-account offline transfer queue. */
final class IncidentGalleryPane {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        .withZone(ZoneId.systemDefault());

    private IncidentGalleryPane() { }

    static void show(Window owner, ClientService client, String incidentId, Runnable changed) {
        Record incident = client.getState().get(incidentId);
        if (incident == null || !List.of("REPORT", "EVENT").contains(incident.kind)) {
            throw new IllegalArgumentException("L’incident doit être enregistré et visible avant d’ajouter des photos.");
        }
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Galerie de l’incident · " + incidentId);
        dialog.setHeaderText(incident.title + " · " + incident.location);
        dialog.setResizable(true);
        dialog.getDialogPane().getStylesheets().add(IncidentGalleryPane.class.getResource("retro.css").toExternalForm());
        dialog.getDialogPane().getButtonTypes().add(new ButtonType("Fermer", ButtonBar.ButtonData.CANCEL_CLOSE));

        Label status = new Label("Photos partagées et locales · transfert protégé par TLS");
        status.setWrapText(true);
        status.getStyleClass().add("insight");
        ListView<MediaArchive.Metadata> photos = new ListView<>();
        photos.setPrefWidth(400);
        photos.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(MediaArchive.Metadata item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setGraphic(null); return; }
                boolean local = item.id().startsWith("LOCAL-");
                setText(item.filename() + "\n" + (local ? "EN ATTENTE · " : "Partagée · ")
                    + TIME.format(Instant.ofEpochMilli(item.uploadedAt())) + " · "
                    + humanSize(item.size()) + "\n" + Objects.toString(item.uploadedByUsername(), ""));
                setWrapText(true);
            }
        });
        ImageView preview = new ImageView();
        preview.setPreserveRatio(true);
        preview.setFitWidth(520);
        preview.setFitHeight(390);
        StackPane previewFrame = new StackPane(preview);
        previewFrame.setMinSize(280, 220);
        previewFrame.setPrefSize(540, 410);
        previewFrame.getStyleClass().add("map-frame");
        Label metadata = new Label("Sélectionnez une photo pour afficher son aperçu et ses métadonnées.");
        metadata.setWrapText(true);
        metadata.setMaxWidth(Double.MAX_VALUE);
        Button upload = new Button("Ajouter des photos…");
        Button refresh = new Button("Actualiser la galerie");
        Button view = new Button("Afficher la photo sélectionnée");
        Button sync = new Button("Transférer les photos en attente");
        upload.setDisable(!client.canQueueMedia(incidentId));
        AtomicLong generation = new AtomicLong();

        Runnable reload = () -> {
            long requestId = generation.incrementAndGet();
            status.setText("Chargement de l’archive PC07 et du cache hors ligne…");
            CompletableFuture.supplyAsync(() -> {
                try { return client.mediaArchive().list(incidentId); }
                catch (Exception e) { throw new RuntimeException(e); }
            }).whenComplete((rows, error) -> Platform.runLater(() -> {
                if (requestId != generation.get()) return;
                if (error != null) {
                    status.setText("Galerie indisponible · " + message(error));
                    return;
                }
                photos.getItems().setAll(rows);
                int queued = client.mediaArchive().pending(incidentId).size();
                status.setText((client.connected() ? "PC07 en ligne" : "Mode hors ligne · cache local")
                    + " · " + rows.size() + " photo(s) visibles · " + queued + " transfert(s) en attente");
                if (!rows.isEmpty()) photos.getSelectionModel().select(rows.size() - 1);
            }));
        };

        Runnable showSelected = () -> {
            MediaArchive.Metadata selected = photos.getSelectionModel().getSelectedItem();
            if (selected == null) { status.setText("Sélectionnez une photo."); return; }
            status.setText("Vérification SHA-256 et chargement de l’aperçu…");
            metadata.setText(selected.filename() + " · " + selected.mediaType() + " · " + humanSize(selected.size())
                + " · " + TIME.format(Instant.ofEpochMilli(selected.uploadedAt())) + "\nCompte : "
                + (selected.uploadedByUsername() == null || selected.uploadedByUsername().isBlank()
                    ? "Ce poste · transfert en attente" : selected.uploadedByUsername())
                + "\nSHA-256 : " + selected.sha256());
            CompletableFuture.supplyAsync(() -> {
                try { return client.mediaArchive().download(selected); }
                catch (Exception e) { throw new RuntimeException(e); }
            }).whenComplete((file, error) -> Platform.runLater(() -> {
                if (error != null) { status.setText("Aperçu indisponible · " + message(error)); return; }
                try {
                    preview.setImage(new Image(file.toUri().toString(), 520, 390, true, true, true));
                    status.setText("Aperçu chargé · empreinte vérifiée · " + (client.connected() ? "archive partagée" : "copie locale"));
                } catch (RuntimeException e) { status.setText("Image illisible · " + message(e)); }
            }));
        };

        photos.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> {
            if (selected != null) showSelected.run();
        });
        view.setOnAction(event -> showSelected.run());
        refresh.setOnAction(event -> reload.run());
        upload.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Ajouter des photos à l’incident");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images JPEG ou PNG", "*.jpg", "*.jpeg", "*.png"));
            List<File> files = chooser.showOpenMultipleDialog(owner);
            if (files == null || files.isEmpty()) return;
            upload.setDisable(true);
            status.setText("Préparation locale de " + files.size() + " photo(s)… l’interface reste disponible.");
            CompletableFuture.supplyAsync(() -> {
                int queued = 0;
                try {
                    for (File file : files) {
                        int photoNumber = queued + 1;
                        client.queueMedia(incidentId, file.toPath(), phase -> {
                            try {
                                Platform.runLater(() -> {
                                    if (dialog.isShowing()) status.setText("Photo " + photoNumber + "/" + files.size() + " · " + phase);
                                });
                            } catch (IllegalStateException ignored) { }
                        });
                        queued++;
                    }
                    return queued;
                } catch (Exception e) { throw new RuntimeException(queued + " photo(s) en attente · " + message(e), e); }
            }).whenComplete((queued, error) -> Platform.runLater(() -> {
                upload.setDisable(!client.canQueueMedia(incidentId));
                if (error != null) status.setText("File locale partiellement créée · " + message(error));
                else status.setText(queued + " photo(s) validée(s) dans la file locale. La synchronisation les transmettra quand l’incident sera disponible sur PC07.");
                reload.run();
                if (changed != null) changed.run();
            }));
        });
        sync.setOnAction(event -> {
            sync.setDisable(true);
            status.setText("Synchronisation sécurisée des dossiers et de la file média…");
            CompletableFuture.supplyAsync(client::sync).whenComplete((result, error) -> Platform.runLater(() -> {
                sync.setDisable(false);
                status.setText(error == null ? result : "Synchronisation indisponible · " + message(error));
                reload.run();
                if (changed != null) changed.run();
            }));
        });
        upload.setTooltip(new Tooltip("JPEG/PNG · compression locale · 5 Mo maximum par photo · fichiers séparés des dossiers"));
        sync.setTooltip(new Tooltip("Les photos sont transférées après la confirmation PC07 du dossier incident."));
        HBox toolbar = new HBox(8, upload, refresh, view, sync);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        VBox left = new VBox(10, new Label("PHOTOS DE L’INCIDENT"), photos);
        VBox.setVgrow(photos, Priority.ALWAYS);
        VBox right = new VBox(10, previewFrame, metadata);
        HBox content = new HBox(14, left, right);
        content.setPadding(new Insets(12));
        HBox.setHgrow(left, Priority.SOMETIMES);
        HBox.setHgrow(right, Priority.ALWAYS);
        left.setMinWidth(300);
        VBox body = new VBox(10, status, toolbar, content);
        body.setPadding(new Insets(12));
        VBox.setVgrow(content, Priority.ALWAYS);
        dialog.getDialogPane().setContent(body);
        dialog.getDialogPane().setPrefSize(1040, 690);
        reload.run();
        dialog.showAndWait();
    }

    private static String message(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) current = current.getCause();
        String value = Objects.toString(current.getMessage(), current.getClass().getSimpleName());
        return value.length() > 220 ? value.substring(0, 220) : value;
    }

    private static String humanSize(long bytes) {
        return bytes < 1024 * 1024 ? (bytes / 1024) + " Ko" : String.format(java.util.Locale.ROOT, "%.1f Mo", bytes / (1024d * 1024d));
    }
}
