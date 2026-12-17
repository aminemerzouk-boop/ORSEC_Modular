package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** Shared multi-photo incident gallery backed by the per-account offline transfer queue. */
final class IncidentGalleryPane {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        .withZone(ZoneId.systemDefault());
    private static final ExecutorService MEDIA_WORKERS = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "orsec-gallery-media");
        thread.setDaemon(true);
        return thread;
    });
    private record UploadOutcome(int queued, String syncStatus) { }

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
        ProgressBar transferProgress = new ProgressBar(ProgressBar.INDETERMINATE_PROGRESS);
        transferProgress.setPrefWidth(210);
        Label transferMessage = new Label();
        transferMessage.setWrapText(true);
        Label transferElapsed = new Label();
        transferElapsed.getStyleClass().add("muted");
        HBox transferRow = new HBox(9, transferProgress, transferMessage, transferElapsed);
        HBox.setHgrow(transferMessage, Priority.ALWAYS);
        transferRow.setAlignment(Pos.CENTER_LEFT);
        transferRow.setVisible(false);
        transferRow.setManaged(false);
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
                    requestDialogPulse(dialog);
                    return;
                }
                photos.getItems().setAll(rows);
                int queued = client.mediaArchive().pending(incidentId).size();
                status.setText((client.connected() ? "PC07 en ligne" : "Mode hors ligne · cache local")
                    + " · " + rows.size() + " photo(s) visibles · " + queued + " transfert(s) en attente");
                if (!rows.isEmpty()) photos.getSelectionModel().select(rows.size() - 1);
                requestDialogPulse(dialog);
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
                if (error != null) {
                    status.setText("Aperçu indisponible · " + message(error));
                    requestDialogPulse(dialog);
                    return;
                }
                try {
                    Image image = new Image(file.toUri().toString(), 520, 390, true, true, true);
                    image.progressProperty().addListener((property, before, after) -> requestDialogPulse(dialog));
                    image.errorProperty().addListener((property, before, failed) -> requestDialogPulse(dialog));
                    preview.setImage(image);
                    status.setText("Aperçu demandé · empreinte vérifiée · " + (client.connected() ? "archive partagée" : "copie locale"));
                } catch (RuntimeException e) { status.setText("Image illisible · " + message(e)); }
                requestDialogPulse(dialog);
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
            setTransferBusy(upload, sync, client, incidentId, true);
            Task<UploadOutcome> task = new Task<>() {
                @Override protected UploadOutcome call() throws Exception {
                    int queued = 0;
                    for (File file : files) {
                        int photoNumber = queued + 1;
                        updateMessage("Photo " + photoNumber + "/" + files.size() + " · démarrage de la validation…");
                        try {
                            client.queueMedia(incidentId, file.toPath(), phase ->
                                updateMessage("Photo " + photoNumber + "/" + files.size() + " · " + phase));
                            queued++;
                        } catch (Exception error) {
                            throw new IOException(queued + " photo(s) enregistrée(s) localement · " + message(error), error);
                        }
                    }
                    updateMessage(queued + " photo(s) prête(s) · synchronisation et transfert sécurisé vers PC07…");
                    String syncStatus = client.sync(this::updateMessage);
                    return new UploadOutcome(queued, syncStatus);
                }
            };
            startProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed, task);
            task.setOnSucceeded(done -> {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                setTransferBusy(upload, sync, client, incidentId, false);
                status.setText(task.getValue().syncStatus());
                reload.run();
                if (changed != null) changed.run();
                requestDialogPulse(dialog);
            });
            task.setOnFailed(failed -> {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                setTransferBusy(upload, sync, client, incidentId, false);
                status.setText("Préparation interrompue · " + message(task.getException())
                    + " · les photos déjà mises en file sont conservées.");
                reload.run();
                requestDialogPulse(dialog);
            });
            try { MEDIA_WORKERS.execute(task); }
            catch (RuntimeException error) {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                setTransferBusy(upload, sync, client, incidentId, false);
                status.setText("Travailleur média indisponible · " + message(error));
            }
        });
        sync.setOnAction(event -> {
            setTransferBusy(upload, sync, client, incidentId, true);
            Task<String> task = new Task<>() {
                @Override protected String call() { return client.sync(this::updateMessage); }
            };
            startProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed, task);
            task.setOnSucceeded(done -> {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                setTransferBusy(upload, sync, client, incidentId, false);
                status.setText(task.getValue());
                reload.run();
                if (changed != null) changed.run();
                requestDialogPulse(dialog);
            });
            task.setOnFailed(failed -> {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                setTransferBusy(upload, sync, client, incidentId, false);
                status.setText("Synchronisation indisponible · " + message(task.getException()));
                requestDialogPulse(dialog);
            });
            try { MEDIA_WORKERS.execute(task); }
            catch (RuntimeException error) {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                setTransferBusy(upload, sync, client, incidentId, false);
                status.setText("Travailleur média indisponible · " + message(error));
            }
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
        VBox body = new VBox(10, status, transferRow, toolbar, content);
        body.setPadding(new Insets(12));
        VBox.setVgrow(content, Priority.ALWAYS);
        dialog.getDialogPane().setContent(body);
        dialog.getDialogPane().setPrefSize(1040, 690);
        dialog.setOnShown(event -> requestDialogPulse(dialog));
        dialog.setOnHidden(event -> {
            if (transferRow.getUserData() instanceof Timeline heartbeat) heartbeat.stop();
        });
        reload.run();
        dialog.showAndWait();
    }

    private static void setTransferBusy(Button upload, Button sync, ClientService client,
                                       String incidentId, boolean busy) {
        upload.setDisable(busy || !client.canQueueMedia(incidentId));
        sync.setDisable(busy);
    }

    private static void startProgress(Dialog<?> dialog, HBox row, ProgressBar progress,
                                      Label message, Label elapsed, Task<?> task) {
        progress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        row.setManaged(true);
        row.setVisible(true);
        message.textProperty().bind(task.messageProperty());
        task.messageProperty().addListener((observable, before, after) -> requestDialogPulse(dialog));
        long startNanos = System.nanoTime();
        Timeline heartbeat = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            long seconds = (System.nanoTime() - startNanos) / 1_000_000_000L;
            elapsed.setText(String.format(java.util.Locale.ROOT, "En cours · %d:%02d", seconds / 60, seconds % 60));
            requestDialogPulse(dialog);
        }));
        heartbeat.setCycleCount(Timeline.INDEFINITE);
        row.setUserData(heartbeat);
        heartbeat.play();
        requestDialogPulse(dialog);
    }

    private static void finishProgress(Dialog<?> dialog, HBox row, ProgressBar progress,
                                       Label message, Label elapsed) {
        if (message.textProperty().isBound()) message.textProperty().unbind();
        if (row.getUserData() instanceof Timeline heartbeat) heartbeat.stop();
        row.setUserData(null);
        elapsed.setText("");
        row.setVisible(false);
        row.setManaged(false);
        progress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        requestDialogPulse(dialog);
    }

    private static void requestDialogPulse(Dialog<?> dialog) {
        if (!Platform.isFxApplicationThread()) {
            try { Platform.runLater(() -> requestDialogPulse(dialog)); }
            catch (IllegalStateException ignored) { /* The toolkit may already be shutting down. */ }
            return;
        }
        if (!dialog.isShowing()) return;
        dialog.getDialogPane().requestLayout();
        if (dialog.getDialogPane().getContent() instanceof javafx.scene.Parent content) content.requestLayout();
        Platform.requestNextPulse();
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
