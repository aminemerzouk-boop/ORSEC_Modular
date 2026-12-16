package dz.orsec.core;

import dz.orsec.assistant.rag.*;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.*;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.Objects;
import java.util.concurrent.*;

/** Documentary RAG view. No operational ClientService or record mutation is available here. */
public final class AssistantPane extends BorderPane {
    private record Turn(String question, DocumentAnswer answer, String error, boolean pending) { }

    /** In-memory history scoped to one desktop role session; never written to disk. */
    public static final class Session {
        private final ObservableList<Turn> history = FXCollections.observableArrayList();
        private final StringProperty draft = new SimpleStringProperty("");
        private final StringProperty connection = new SimpleStringProperty("Connexion IA non vérifiée");
        private final StringProperty activity = new SimpleStringProperty("Posez une question documentaire sur le plan ORSEC.");
        private final BooleanProperty busy = new SimpleBooleanProperty(false), checking = new SimpleBooleanProperty(false);
        private boolean checked;
        private long generation, healthGeneration;
        private CompletableFuture<?> request, healthRequest;
        private int pendingIndex = -1;

        public void cancel() {
            if (!Platform.isFxApplicationThread()) { onFx(this::cancel); return; }
            generation++;
            if (request != null) request.cancel(true);
            if (busy.get() && pendingIndex >= 0) {
                Turn old = history.get(pendingIndex);
                history.set(pendingIndex, new Turn(old.question(), null,
                        "Requête annulée sur ce poste. Le serveur peut encore terminer le calcul.", false));
                activity.set("Requête annulée ; votre question est conservée.");
            }
            busy.set(false);
        }
        public void close() {
            if (!Platform.isFxApplicationThread()) { onFx(this::close); return; }
            cancel(); healthGeneration++;
            if (healthRequest != null) healthRequest.cancel(true);
            checking.set(false);
        }
    }

    private final Session session;
    private final DocumentAssistant assistant;
    private final TextField questionField = new TextField();
    private final VBox history = new VBox(12);
    private final ScrollPane scroll = new ScrollPane(history);
    private final ListChangeListener<Turn> historyListener = change -> renderHistory();

    public AssistantPane() { this(new Session()); }
    public AssistantPane(Session session) { this(null, session); }

    /** Injectable API for deterministic HTTP/UI tests and shared role-session history. */
    public AssistantPane(DocumentAssistant supplied, Session session) {
        this.session = Objects.requireNonNull(session);
        DocumentAssistant configured = supplied;
        if (configured == null) {
            try { configured = new OrsecAiClient(); }
            catch (RuntimeException error) {
                session.connection.set("Configuration IA invalide : vérifiez ai.properties, l'URL locale et les délais.");
            }
        }
        assistant = configured;
        setId("rag-assistant"); getStyleClass().add("page");
        setPadding(new Insets(14)); setPrefHeight(640); setMinHeight(460);
        Label title = label("Assistant documentaire RAG · Llama", "page-title");
        Label description = label("Questions sur les documents ORSEC. Les calculs et simulations restent disponibles dans leurs onglets locaux.", "muted");
        Label warning = label("Réponses provisoires : vérifiez les sources. Une source retrouvée n'est pas une validation officielle. Cet assistant ne modifie aucun dossier opérationnel.", "warning");
        warning.setId("rag-warning");
        Label connection = new Label(); connection.setId("rag-status"); connection.setWrapText(true);
        connection.textProperty().bind(session.connection); connection.getStyleClass().add("status-line");
        Button check = new Button("Vérifier la connexion"); check.setId("rag-check"); check.setOnAction(e -> checkHealth());
        check.disableProperty().bind(session.busy.or(session.checking).or(new SimpleBooleanProperty(assistant == null)));
        setTop(new VBox(8, title, description, warning, new HBox(10, check, connection)));

        history.setPadding(new Insets(12, 2, 12, 2)); history.setId("rag-history");
        scroll.setFitToWidth(true); scroll.setMinHeight(200); setCenter(scroll);
        session.history.addListener(new WeakListChangeListener<>(historyListener)); renderHistory();
        questionField.setId("rag-question"); questionField.setPromptText("Exemple : Quelles sont les responsabilités du plan ORSEC ?");
        questionField.textProperty().bindBidirectional(session.draft); questionField.disableProperty().bind(session.busy);
        questionField.setOnAction(e -> sendMessage()); HBox.setHgrow(questionField, Priority.ALWAYS);
        Button send = new Button("Envoyer"); send.setId("rag-send"); send.getStyleClass().add("primary");
        send.disableProperty().bind(session.busy.or(new SimpleBooleanProperty(assistant == null))); send.setOnAction(e -> sendMessage());
        Button cancel = new Button("Annuler"); cancel.setId("rag-cancel");
        cancel.disableProperty().bind(session.busy.not()); cancel.setOnAction(e -> session.cancel());
        ProgressIndicator progress = new ProgressIndicator(); progress.setId("rag-progress");
        progress.setPrefSize(24, 24); progress.setMaxSize(24, 24);
        progress.visibleProperty().bind(session.busy.or(session.checking)); progress.managedProperty().bind(progress.visibleProperty());
        Label activity = new Label(); activity.setId("rag-activity"); activity.setWrapText(true);
        activity.textProperty().bind(session.activity); activity.getStyleClass().add("muted");
        VBox bottom = new VBox(8, new HBox(8, questionField, send, cancel, progress), activity);
        bottom.setPadding(new Insets(10, 0, 0, 0)); setBottom(bottom);
        if (assistant != null && !session.checked && !session.checking.get()) checkHealth();
    }

    private void checkHealth() {
        if (assistant == null || session.busy.get() || session.checking.get()) return;
        long token = ++session.healthGeneration;
        session.checked = true; session.checking.set(true); session.connection.set("Vérification de l'API IA…");
        try {
            CompletableFuture<BackendHealth> request = assistant.health(); session.healthRequest = request;
            request.whenComplete((health, error) -> onFx(() -> {
                if (token != session.healthGeneration) return;
                session.checking.set(false);
                if (error != null) session.connection.set(message(error));
                else if (health.ready()) session.connection.set("API joignable · Ollama et Qdrant répondent");
                else session.connection.set("API joignable · Services non prêts : Ollama=" + health.services().get("ollama") + ", Qdrant=" + health.services().get("qdrant"));
            }));
        } catch (RuntimeException error) { session.checking.set(false); session.connection.set(message(error)); }
    }

    private void sendMessage() {
        if (assistant == null || session.busy.get()) return;
        String question = session.draft.get().strip();
        if (question.isBlank() || question.codePointCount(0, question.length()) > 2000) {
            session.activity.set("Saisissez une question de 1 à 2000 caractères."); return;
        }
        session.healthGeneration++;
        if (session.healthRequest != null) session.healthRequest.cancel(true);
        session.checking.set(false);
        long token = ++session.generation; int index = session.history.size(); session.pendingIndex = index;
        session.history.add(new Turn(question, null, null, true)); session.busy.set(true);
        session.activity.set("Recherche documentaire en cours… Le modèle local peut prendre plusieurs minutes.");
        try {
            CompletableFuture<DocumentAnswer> future = assistant.ask(question, assistant.region()); session.request = future;
            future.whenComplete((answer, error) -> onFx(() -> {
                if (token != session.generation) return;
                session.busy.set(false);
                if (error != null) {
                    String text = message(error); session.history.set(index, new Turn(question, null, text, false));
                    session.activity.set(text); session.connection.set("Erreur IA · Les outils locaux restent disponibles");
                } else {
                    session.history.set(index, new Turn(question, answer, null, false)); session.draft.set("");
                    session.connection.set("API joignable · Réponse reçue");
                    session.activity.set(answer.noEvidence() ? "Aucune source retrouvée pour cette question. Essayez une fiche plus précise."
                            : "Réponse reçue · Consultez les références et leur état de vérification.");
                }
            }));
        } catch (RuntimeException error) {
            session.busy.set(false); session.history.set(index, new Turn(question, null, message(error), false)); session.activity.set(message(error));
        }
    }

    private void renderHistory() {
        history.getChildren().clear();
        if (session.history.isEmpty()) history.getChildren().add(label("Historique de cette session : aucune question envoyée.", "muted"));
        for (Turn turn : session.history) {
            VBox card = new VBox(8); card.getStyleClass().add("card"); card.getChildren().add(label("Vous · " + turn.question(), "field-label"));
            if (turn.pending()) card.getChildren().add(label("Recherche et génération en cours…", "muted"));
            else if (turn.error() != null) card.getChildren().add(label(turn.error(), "error"));
            else renderAnswer(card, turn.answer());
            history.getChildren().add(card);
        }
        onFx(() -> scroll.setVvalue(1));
    }

    private void renderAnswer(VBox card, DocumentAnswer answer) {
        TextArea text = readOnly(answer.answer(), 6); text.setId("rag-answer"); card.getChildren().add(text);
        String provenance = switch (answer.citationStatus()) {
            case "indexed_table_header" -> "En-têtes extraits d'un tableau indexé ; document à vérifier.";
            case "none" -> "Aucune source documentaire retrouvée.";
            default -> "Sources retrouvées ; les affirmations générées ne sont pas vérifiées individuellement.";
        };
        card.getChildren().add(label(provenance + " État de révision : " + answer.reviewStatus(), "warning"));
        if (!answer.citationRefs().isEmpty()) card.getChildren().add(label("Références associées : " + String.join(", ", answer.citationRefs()), "hint"));
        VBox metadata = new VBox(4, label("Recherche : " + answer.retrievalMethod(), "hint"),
                label("Réponse : " + answer.answerMethod() + " · Citations : " + answer.citationStatus(), "hint"));
        if (answer.requestedFiche() != null) metadata.getChildren().add(label("Fiche demandée : " + answer.requestedFiche(), "hint"));
        TitledPane details = new TitledPane("Détails de la recherche", metadata); details.setExpanded(false); card.getChildren().add(details);
        if (answer.sources().isEmpty()) return;
        VBox sources = new VBox(10);
        for (DocumentAnswer.Source source : answer.sources()) {
            VBox item = new VBox(5, label("Référence : " + available(source.ref()), "field-label"), label("Section : " + available(source.section()), "hint"),
                    label("Statut transmis : " + available(source.reviewStatus()) + " · Vérification officielle non établie", "warning"),
                    label("Type : " + available(source.kind()) + " · Recherche : " + available(source.retrieval()), "hint"));
            if (source.score() != null) item.getChildren().add(label("Score de récupération : " + source.score() + " (ce n'est pas un taux de confiance)", "hint"));
            TextArea excerpt = readOnly(available(source.excerpt()), 3); excerpt.setId("rag-source-excerpt"); item.getChildren().add(excerpt); sources.getChildren().add(item);
        }
        TitledPane sourcePane = new TitledPane("Sources documentaires retrouvées (" + answer.sources().size() + ")", sources);
        sourcePane.setId("rag-sources"); sourcePane.setExpanded(false); card.getChildren().add(sourcePane);
    }

    private static String available(String value) { return value == null || value.isBlank() ? "Non fourni" : value; }
    private static Label label(String value, String style) {
        Label label = new Label(value); label.setWrapText(true); label.getStyleClass().add(style); return label;
    }
    private static TextArea readOnly(String value, int rows) {
        TextArea area = new TextArea(value); area.setEditable(false); area.setWrapText(true); area.setPrefRowCount(rows); area.setMaxWidth(Double.MAX_VALUE); return area;
    }
    private static String message(Throwable error) {
        while ((error instanceof CompletionException || error instanceof ExecutionException) && error.getCause() != null) error = error.getCause();
        if (error instanceof HttpRagClient.RagException || error instanceof IllegalArgumentException || error instanceof CancellationException) return error.getMessage();
        return "Erreur IA inattendue. Vérifiez le service documentaire ; votre question est conservée.";
    }
    private static void onFx(Runnable action) {
        if (Platform.isFxApplicationThread()) action.run();
        else try { Platform.runLater(action); } catch (IllegalStateException ignored) { /* Application is closing. */ }
    }
}
