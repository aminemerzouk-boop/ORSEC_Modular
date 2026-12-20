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
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** Shared multi-photo incident gallery backed by the per-account offline transfer queue. */
final class IncidentGalleryPane {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        .withZone(ZoneId.systemDefault());
    private static final ExecutorService MEDIA_WORKERS = Executors.newFixedThreadPool(3, task -> {
        Thread thread = new Thread(task, "orsec-gallery-media");
        thread.setDaemon(true);
        return thread;
    });
    private record QueueOutcome(List<MediaArchive.Metadata> queued, List<String> failures) { }

    private IncidentGalleryPane() { }

    static void show(Window owner, ClientService client, String incidentId, Runnable changed) {
        Record incident = client.getState().get(incidentId);
        if (incident == null || !List.of("REPORT", "EVENT").contains(incident.kind)) {
            throw new IllegalArgumentException("L’incident doit être enregistré et visible avant d’ajouter des photos.");
        }
        boolean simulatedUpload = AppPaths.presentation();
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Galerie de l’incident · " + incidentId);
        dialog.setHeaderText(incident.title + " · " + incident.location);
        dialog.setResizable(true);
        dialog.getDialogPane().getStylesheets().add(IncidentGalleryPane.class.getResource("retro.css").toExternalForm());
        dialog.getDialogPane().getButtonTypes().add(new ButtonType("Fermer", ButtonBar.ButtonData.CANCEL_CLOSE));

        Label simulationNotice = new Label("MODE PRÉSENTATION — animation fictive uniquement; aucune photo n’est envoyée à PC07.");
        simulationNotice.setWrapText(true);
        simulationNotice.getStyleClass().add("insight");
        simulationNotice.setVisible(simulatedUpload);
        simulationNotice.setManaged(simulatedUpload);
        Label galleryStatus = new Label(simulatedUpload
            ? "Mode présentation · lecture des photos locales uniquement…"
            : "Chargement des photos locales et de l’archive PC07…");
        galleryStatus.setWrapText(true);
        galleryStatus.getStyleClass().add("insight");
        Label localStatus = new Label("Enregistrement local : ajoutez une photo pour la conserver sur cet appareil.");
        localStatus.setWrapText(true);
        localStatus.getStyleClass().add("insight");
        Label remoteStatus = new Label(simulatedUpload
            ? "DÉMO : aucune photo n’est partagée; le transfert sera simulé à l’écran."
            : "PC07 : aucun nouveau transfert lancé.");
        remoteStatus.setWrapText(true);
        remoteStatus.getStyleClass().add("muted");

        ProgressBar queueProgress = new ProgressBar(ProgressBar.INDETERMINATE_PROGRESS);
        queueProgress.setPrefWidth(150);
        Label queueMessage = new Label();
        queueMessage.setWrapText(true);
        HBox queueRow = new HBox(9, queueProgress, queueMessage);
        HBox.setHgrow(queueMessage, Priority.ALWAYS);
        queueRow.setAlignment(Pos.CENTER_LEFT);
        queueRow.setVisible(false);
        queueRow.setManaged(false);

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
                boolean local = isLocal(item);
                String transferState = local
                    ? (simulatedUpload ? "DÉMO · COPIE LOCALE · NON ENVOYÉE À PC07 · " : "ENREGISTRÉE LOCALEMENT · PC07 en attente · ")
                    : "Partagée · PC07 confirmé · ";
                setText(item.filename() + "\n" + transferState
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
        Button refresh = new Button(simulatedUpload ? "Actualiser les photos locales" : "Actualiser la galerie");
        Button view = new Button("Afficher la photo sélectionnée");
        Button sync = new Button(simulatedUpload ? "Simuler l’envoi (démo)" : "Transférer les photos en attente");
        upload.setDisable(!client.canQueueMedia(incidentId));

        List<MediaArchive.Metadata> localRows = new ArrayList<>();
        List<MediaArchive.Metadata> archiveRows = new ArrayList<>();
        AtomicLong localGeneration = new AtomicLong();
        AtomicLong archiveGeneration = new AtomicLong();
        AtomicLong previewGeneration = new AtomicLong();
        boolean[] queueBusy = {false};
        boolean[] transferBusy = {false};
        boolean[] transferRequestedAgain = {false};

        Runnable updateButtons = () -> {
            upload.setDisable(queueBusy[0] || !client.canQueueMedia(incidentId));
            sync.setDisable(queueBusy[0] || transferBusy[0]);
        };
        Runnable renderRows = () -> {
            MediaArchive.Metadata previouslySelected = photos.getSelectionModel().getSelectedItem();
            String selectedKey = previouslySelected == null ? "" : mediaKey(previouslySelected);
            List<MediaArchive.Metadata> rows = mergeRows(localRows, archiveRows);
            photos.getItems().setAll(rows);
            MediaArchive.Metadata restore = rows.stream().filter(item -> mediaKey(item).equals(selectedKey)).findFirst()
                .orElse(rows.isEmpty() ? null : rows.get(rows.size() - 1));
            if (restore != null) photos.getSelectionModel().select(restore);
            requestDialogPulse(dialog);
        };

        Runnable reloadLocal = () -> {
            long requestId = localGeneration.incrementAndGet();
            CompletableFuture.supplyAsync(() -> {
                try { return client.mediaArchive().listLocal(incidentId); }
                catch (Exception e) { throw new RuntimeException(e); }
            }, MEDIA_WORKERS).whenComplete((rows, error) -> Platform.runLater(() -> {
                if (requestId != localGeneration.get()) return;
                if (error != null) {
                    galleryStatus.setText("Cache local indisponible · " + message(error));
                    requestDialogPulse(dialog);
                    return;
                }
                localRows.clear();
                localRows.addAll(rows);
                renderRows.run();
                long queued = rows.stream().filter(IncidentGalleryPane::isLocal).count();
                galleryStatus.setText(simulatedUpload
                    ? "Mode présentation · " + rows.size() + " photo(s) locales/cache visibles; aucune archive distante consultée."
                    : rows.size() + " photo(s) visibles · copies locales et archive en cache séparées.");
                if (!simulatedUpload && queued > 0 && remoteStatus.getText().startsWith("PC07 : aucun nouveau transfert")) {
                    remoteStatus.setText("PC07 : aucune confirmation pour " + queued + " photo(s) locale(s) en attente.");
                }
            }));
        };

        Runnable refreshArchive = () -> {
            long requestId = archiveGeneration.incrementAndGet();
            if (simulatedUpload) {
                archiveRows.clear();
                galleryStatus.setText("Mode présentation · actualisation du cache local; aucun appel à PC07.");
                reloadLocal.run();
                return;
            }
            galleryStatus.setText("Actualisation de l’archive et du cache local en arrière-plan…");
            CompletableFuture.supplyAsync(() -> {
                try { return client.mediaArchive().list(incidentId); }
                catch (Exception e) { throw new RuntimeException(e); }
            }, MEDIA_WORKERS).whenComplete((rows, error) -> Platform.runLater(() -> {
                if (requestId != archiveGeneration.get()) return;
                if (error != null) {
                    galleryStatus.setText("Archive distante indisponible · les photos locales restent affichées · " + message(error));
                    requestDialogPulse(dialog);
                    return;
                }
                archiveRows.clear();
                archiveRows.addAll(rows);
                renderRows.run();
                galleryStatus.setText("Galerie affichée · " + mergeRows(localRows, archiveRows).size()
                    + " photo(s) visibles depuis l’archive/cache. La confirmation d’envoi PC07 est indiquée séparément.");
            }));
        };

        Runnable showSelected = () -> {
            MediaArchive.Metadata selected = photos.getSelectionModel().getSelectedItem();
            if (selected == null) { galleryStatus.setText("Sélectionnez une photo."); return; }
            long requestId = previewGeneration.incrementAndGet();
            boolean local = isLocal(selected);
            galleryStatus.setText(local
                ? (simulatedUpload ? "Ouverture de la copie locale · le transfert affiché est fictif."
                    : "Ouverture de la copie locale · l’état de transfert PC07 est affiché séparément.")
                : "Vérification de l’empreinte et chargement de la photo partagée…");
            metadata.setText(selected.filename() + " · " + selected.mediaType() + " · " + humanSize(selected.size())
                + " · " + TIME.format(Instant.ofEpochMilli(selected.uploadedAt())) + "\nCompte : "
                + (selected.uploadedByUsername() == null || selected.uploadedByUsername().isBlank()
                    ? "Ce poste · copie locale" : selected.uploadedByUsername())
                + "\nSHA-256 : " + selected.sha256());
            CompletableFuture.supplyAsync(() -> {
                try { return client.mediaArchive().download(selected); }
                catch (Exception e) { throw new RuntimeException(e); }
            }, MEDIA_WORKERS).whenComplete((file, error) -> Platform.runLater(() -> {
                if (requestId != previewGeneration.get()) return;
                if (error != null) {
                    galleryStatus.setText("Aperçu indisponible · " + message(error));
                    requestDialogPulse(dialog);
                    return;
                }
                try {
                    Image image = new Image(file.toUri().toString(), 520, 390, true, true, true);
                    image.progressProperty().addListener((property, before, after) -> {
                        if (requestId == previewGeneration.get() && after.doubleValue() >= 1 && !image.isError()) {
                            galleryStatus.setText(local
                                ? (simulatedUpload ? "Aperçu local affiché · la simulation ne transmet pas la photo à PC07."
                                    : "Aperçu affiché depuis la copie locale · l’état PC07 est indiqué séparément.")
                                : "Aperçu affiché · empreinte vérifiée · photo déjà partagée par PC07.");
                        }
                        requestDialogPulse(dialog);
                    });
                    image.errorProperty().addListener((property, before, failed) -> {
                        if (requestId == previewGeneration.get() && failed) {
                            galleryStatus.setText("Image illisible · " + Objects.toString(image.getException(), "erreur de décodage"));
                        }
                        requestDialogPulse(dialog);
                    });
                    preview.setImage(image);
                    if (image.getProgress() >= 1 && !image.isError()) {
                        galleryStatus.setText(local
                            ? (simulatedUpload ? "Aperçu local affiché · la simulation ne transmet pas la photo à PC07."
                                : "Aperçu affiché depuis la copie locale · l’état PC07 est indiqué séparément.")
                            : "Aperçu affiché · empreinte vérifiée · photo déjà partagée par PC07.");
                    }
                } catch (RuntimeException e) { galleryStatus.setText("Image illisible · " + message(e)); }
                requestDialogPulse(dialog);
            }));
        };

        Runnable[] startBackgroundTransfer = new Runnable[1];
        Runnable[] startSimulatedTransfer = new Runnable[1];
        startSimulatedTransfer[0] = () -> {
            if (transferBusy[0]) {
                transferRequestedAgain[0] = true;
                return;
            }
            int queuedCount = (int) localRows.stream().filter(IncidentGalleryPane::isLocal).count();
            if (queuedCount == 0) {
                remoteStatus.setText("DÉMO : aucune copie locale à simuler; aucun transfert réel n’a été effectué.");
                return;
            }
            transferBusy[0] = true;
            updateButtons.run();
            transferRow.setManaged(dialog.isShowing());
            transferRow.setVisible(dialog.isShowing());
            transferProgress.setProgress(0.0);
            transferElapsed.setText("DÉMO");
            transferMessage.setText("Simulation d’envoi · aucune donnée ne quitte cet appareil.");
            remoteStatus.setText("DÉMO : animation d’envoi en cours · aucune photo n’est envoyée à PC07.");
            Timeline simulation = new Timeline(
                new KeyFrame(Duration.millis(300), event -> {
                    transferProgress.setProgress(0.2);
                    transferMessage.setText("Simulation · préparation fictive du transfert…");
                    requestDialogPulse(dialog);
                }),
                new KeyFrame(Duration.millis(700), event -> {
                    transferProgress.setProgress(0.48);
                    transferMessage.setText("Simulation · envoi fictif des données…");
                    requestDialogPulse(dialog);
                }),
                new KeyFrame(Duration.millis(1150), event -> {
                    transferProgress.setProgress(0.78);
                    transferMessage.setText("Simulation · vérification fictive…");
                    requestDialogPulse(dialog);
                }),
                new KeyFrame(Duration.millis(1600), event -> {
                    transferProgress.setProgress(1.0);
                    transferMessage.setText("Simulation terminée · aucune photo envoyée à PC07.");
                    remoteStatus.setText("DÉMO — transfert simulé uniquement · " + queuedCount
                        + " photo(s) restent locales; PC07 n’a rien reçu.");
                    requestDialogPulse(dialog);
                }),
                new KeyFrame(Duration.millis(2400), event -> {
                    transferBusy[0] = false;
                    transferRow.setVisible(false);
                    transferRow.setManaged(false);
                    transferRow.setUserData(null);
                    transferElapsed.setText("");
                    updateButtons.run();
                    requestDialogPulse(dialog);
                    if (transferRequestedAgain[0]) {
                        transferRequestedAgain[0] = false;
                        startBackgroundTransfer[0].run();
                    }
                })
            );
            transferRow.setUserData(simulation);
            simulation.playFromStart();
        };
        startBackgroundTransfer[0] = () -> {
            if (simulatedUpload) {
                startSimulatedTransfer[0].run();
                return;
            }
            if (transferBusy[0]) {
                transferRequestedAgain[0] = true;
                return;
            }
            transferBusy[0] = true;
            updateButtons.run();
            remoteStatus.setText("Transfert PC07 lancé en arrière-plan · les copies locales restent disponibles.");
            Task<String> task = new Task<>() {
                @Override protected String call() { return client.sync(this::updateMessage); }
            };
            startProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed, task);
            task.setOnSucceeded(done -> {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                transferBusy[0] = false;
                updateButtons.run();
                remoteStatus.setText(task.getValue());
                reloadLocal.run();
                if (changed != null) changed.run();
                requestDialogPulse(dialog);
                if (transferRequestedAgain[0]) {
                    transferRequestedAgain[0] = false;
                    startBackgroundTransfer[0].run();
                }
            });
            task.setOnFailed(failed -> {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                transferBusy[0] = false;
                updateButtons.run();
                remoteStatus.setText("État du transfert PC07 indisponible · " + message(task.getException())
                    + " · la copie locale est conservée.");
                if (transferRequestedAgain[0]) {
                    transferRequestedAgain[0] = false;
                    startBackgroundTransfer[0].run();
                }
            });
            try { MEDIA_WORKERS.execute(task); }
            catch (RuntimeException error) {
                finishProgress(dialog, transferRow, transferProgress, transferMessage, transferElapsed);
                transferBusy[0] = false;
                updateButtons.run();
                remoteStatus.setText("Travailleur de transfert indisponible · la copie locale est conservée · " + message(error));
            }
        };

        photos.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> {
            if (selected != null) showSelected.run();
        });
        view.setOnAction(event -> showSelected.run());
        refresh.setOnAction(event -> refreshArchive.run());
        upload.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Ajouter des photos à l’incident");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images JPEG ou PNG", "*.jpg", "*.jpeg", "*.png"));
            List<File> files = chooser.showOpenMultipleDialog(owner);
            if (files == null || files.isEmpty()) return;
            queueBusy[0] = true;
            updateButtons.run();
            Task<QueueOutcome> task = new Task<>() {
                @Override protected QueueOutcome call() {
                    List<MediaArchive.Metadata> queued = new ArrayList<>();
                    List<String> failures = new ArrayList<>();
                    for (int index = 0; index < files.size(); index++) {
                        File file = files.get(index);
                        int photoNumber = index + 1;
                        updateMessage("Copie locale · photo " + photoNumber + "/" + files.size() + " · préparation…");
                        try {
                            MediaArchive.Metadata item = client.queueMedia(incidentId, file.toPath(), phase ->
                                updateMessage("Photo " + photoNumber + "/" + files.size() + " · " + phase));
                            queued.add(item);
                            Platform.runLater(() -> {
                                localGeneration.incrementAndGet();
                                localRows.removeIf(existing -> mediaKey(existing).equals(mediaKey(item)));
                                localRows.add(item);
                                renderRows.run();
                                photos.getSelectionModel().select(item);
                                localStatus.setText(simulatedUpload
                                    ? "Copie locale prête · " + item.filename() + " est disponible pour l’aperçu. Le transfert sera simulé, sans envoi réel."
                                    : "Enregistrement local réussi · " + item.filename()
                                        + " est disponible pour l’aperçu. L’état de transfert PC07 est indiqué séparément.");
                                remoteStatus.setText(simulatedUpload
                                    ? "DÉMO : " + item.filename() + " reste local; aucune photo n’est envoyée à PC07."
                                    : "PC07 : en attente de confirmation pour la copie locale de " + item.filename() + ".");
                            });
                        } catch (Exception error) {
                            failures.add(file.getName() + " · " + message(error));
                        }
                    }
                    return new QueueOutcome(List.copyOf(queued), List.copyOf(failures));
                }
            };
            startProgress(dialog, queueRow, queueProgress, queueMessage, null, task);
            task.setOnSucceeded(done -> {
                finishProgress(dialog, queueRow, queueProgress, queueMessage, null);
                queueBusy[0] = false;
                updateButtons.run();
                QueueOutcome outcome = task.getValue();
                if (simulatedUpload && !outcome.queued().isEmpty()) {
                    for (MediaArchive.Metadata item : outcome.queued()) {
                        localRows.removeIf(existing -> mediaKey(existing).equals(mediaKey(item)));
                        localRows.add(item);
                    }
                    renderRows.run();
                }
                if (!outcome.queued().isEmpty()) {
                    String result = outcome.queued().size() + " photo(s) enregistrée(s) localement et consultable(s) sur cet appareil.";
                    if (!outcome.failures().isEmpty()) result += " " + outcome.failures().size() + " fichier(s) refusé(s) · " + outcome.failures().get(0);
                    localStatus.setText(result + (simulatedUpload
                        ? " L’animation suivante est fictive; aucune photo n’est envoyée à PC07."
                        : " Le transfert PC07 est indépendant; son état est affiché séparément."));
                    startBackgroundTransfer[0].run();
                    if (changed != null) changed.run();
                } else if (!outcome.failures().isEmpty()) {
                    localStatus.setText("Aucune photo n’a été enregistrée localement · " + outcome.failures().get(0));
                }
                requestDialogPulse(dialog);
            });
            task.setOnFailed(failed -> {
                finishProgress(dialog, queueRow, queueProgress, queueMessage, null);
                queueBusy[0] = false;
                updateButtons.run();
                localStatus.setText("Préparation locale interrompue · " + message(task.getException())
                    + " · toutes les photos déjà enregistrées restent conservées sur cet appareil.");
                requestDialogPulse(dialog);
            });
            try { MEDIA_WORKERS.execute(task); }
            catch (RuntimeException error) {
                finishProgress(dialog, queueRow, queueProgress, queueMessage, null);
                queueBusy[0] = false;
                updateButtons.run();
                localStatus.setText("Travailleur de préparation indisponible · " + message(error));
            }
        });
        sync.setOnAction(event -> startBackgroundTransfer[0].run());
        upload.setTooltip(new Tooltip("JPEG/PNG · compression et enregistrement local d’abord · jusqu’à 5 Mo par photo"));
        sync.setTooltip(new Tooltip(simulatedUpload
            ? "Animation de présentation uniquement : aucune photo n’est transmise à PC07."
            : "Envoie en arrière-plan les copies locales en attente vers PC07; seul son accusé confirme le partage."));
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
        VBox body = new VBox(9, simulationNotice, galleryStatus, localStatus, remoteStatus, queueRow, transferRow, toolbar, content);
        body.setPadding(new Insets(12));
        VBox.setVgrow(content, Priority.ALWAYS);
        dialog.getDialogPane().setContent(body);
        dialog.getDialogPane().setPrefSize(1040, 730);
        dialog.setOnShown(event -> requestDialogPulse(dialog));
        dialog.setOnHidden(event -> {
            if (queueRow.getUserData() instanceof Timeline heartbeat) heartbeat.stop();
            if (transferRow.getUserData() instanceof Timeline heartbeat) heartbeat.stop();
        });
        reloadLocal.run();
        refreshArchive.run();
        dialog.showAndWait();
    }

    private static List<MediaArchive.Metadata> mergeRows(Collection<MediaArchive.Metadata> local,
                                                          Collection<MediaArchive.Metadata> shared) {
        LinkedHashMap<String, MediaArchive.Metadata> merged = new LinkedHashMap<>();
        if (local != null) local.stream().filter(Objects::nonNull).forEach(item -> merged.put(mediaKey(item), item));
        if (shared != null) shared.stream().filter(Objects::nonNull).forEach(item -> {
            String key = mediaKey(item);
            MediaArchive.Metadata existing = merged.get(key);
            if (existing == null || isLocal(existing)) merged.put(key, item);
        });
        return merged.values().stream().sorted(Comparator.comparingLong(MediaArchive.Metadata::uploadedAt)).toList();
    }

    private static boolean isLocal(MediaArchive.Metadata item) {
        return item != null && item.id().startsWith("LOCAL-");
    }

    private static String mediaKey(MediaArchive.Metadata item) {
        if (item == null) return "";
        String uploadId = Objects.toString(item.clientUploadId(), "");
        return uploadId.isBlank() ? "id:" + item.id() : "upload:" + uploadId;
    }

    private static void startProgress(Dialog<?> dialog, HBox row, ProgressBar progress,
                                      Label message, Label elapsed, Task<?> task) {
        progress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        boolean visible = dialog.isShowing();
        row.setManaged(visible);
        row.setVisible(visible);
        message.textProperty().bind(task.messageProperty());
        task.messageProperty().addListener((observable, before, after) -> requestDialogPulse(dialog));
        if (elapsed != null && visible) {
            long startNanos = System.nanoTime();
            Timeline heartbeat = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
                long seconds = (System.nanoTime() - startNanos) / 1_000_000_000L;
                elapsed.setText(String.format(Locale.ROOT, "En cours · %d:%02d", seconds / 60, seconds % 60));
                requestDialogPulse(dialog);
            }));
            heartbeat.setCycleCount(Timeline.INDEFINITE);
            row.setUserData(heartbeat);
            heartbeat.play();
        }
        requestDialogPulse(dialog);
    }

    private static void finishProgress(Dialog<?> dialog, HBox row, ProgressBar progress,
                                       Label message, Label elapsed) {
        if (message.textProperty().isBound()) message.textProperty().unbind();
        if (row.getUserData() instanceof Timeline heartbeat) heartbeat.stop();
        row.setUserData(null);
        if (elapsed != null) elapsed.setText("");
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
        return bytes < 1024 * 1024 ? (bytes / 1024) + " Ko" : String.format(Locale.ROOT, "%.1f Mo", bytes / (1024d * 1024d));
    }
}
