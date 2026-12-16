package dz.orsec.core;

import dz.orsec.assistant.rag.*;
import dz.orsec.core.Domain.Role;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.lang.reflect.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** Real JavaFX controls plus an isolated HTTP RAG fixture; never invokes a model/index. */
public class RagAssistantUiTest {
    static int checks;
    static Stage stage;
    static AssistantPane pane;
    static void yes(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("RAG UI " + (++checks) + ": " + message);
    }
    static <T> T fx(Callable<T> action) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> { try { result.complete(action.call()); } catch (Throwable error) { result.completeExceptionally(error); } });
        return result.get(10, TimeUnit.SECONDS);
    }
    static void run(Runnable action) throws Exception { fx(() -> { action.run(); return null; }); }
    static void until(Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < deadline) { if (fx(condition)) return; Thread.sleep(25); }
        throw new AssertionError("timed out waiting for JavaFX state");
    }
    static <T extends Node> T node(String id, Class<T> type) { return type.cast(pane.lookup("#" + id)); }
    static VBox lastCard() {
        VBox history = node("rag-history", VBox.class);
        return (VBox) history.getChildren().get(history.getChildren().size() - 1);
    }
    static boolean textContains(Parent root, String part) {
        return root.lookupAll(".label").stream().anyMatch(n -> n instanceof Label label && label.getText().contains(part))
                || root.lookupAll(".text-area").stream().anyMatch(n -> n instanceof TextArea area && area.getText().contains(part));
    }
    static void mount(HttpRagClient client, AssistantPane.Session session) throws Exception {
        run(() -> {
            pane = new AssistantPane(client, session);
            stage.setScene(new Scene(pane, 1100, 850));
            stage.getScene().getStylesheets().add(RagAssistantUiTest.class.getResource("retro.css").toExternalForm());
            stage.show(); pane.applyCss(); pane.layout();
        });
    }
    static void send(String question) throws Exception {
        run(() -> { node("rag-question", TextField.class).setText(question); node("rag-send", Button.class).fire(); });
    }
    static void finish() throws Exception { until(() -> !node("rag-send", Button.class).isDisabled()); }
    static void set(Object target, String field, Object value) throws Exception {
        Field member = target.getClass().getDeclaredField(field); member.setAccessible(true); member.set(target, value);
    }
    static Object call(Object target, String name, Class<?>[] types, Object... arguments) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, types); method.setAccessible(true); return method.invoke(target, arguments);
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("user.home", Files.createTempDirectory("orsec-rag-ui-").toString());
        System.setProperty("orsec.dataset", "true");
        Platform.startup(() -> { }); Platform.setImplicitExit(false);
        AssistantPane.Session history = new AssistantPane.Session();
        try (RagClientIntegrationTest.Fixture fixture = new RagClientIntegrationTest.Fixture()) {
            run(() -> stage = new Stage());
            HttpRagClient client = fixture.client(Duration.ofSeconds(3)); mount(client, history);
            until(() -> node("rag-status", Label.class).getText().contains("Ollama et Qdrant répondent"));
            yes(fx(() -> node("rag-warning", Label.class).getText().contains("pas une validation officielle")), "provisional evidence warning is visible before asking");
            fixture.delay = 1200; send("Question documentaire العربية");
            yes(fx(() -> node("rag-send", Button.class).isDisabled() && node("rag-progress", javafx.scene.control.ProgressIndicator.class).isVisible()), "pending request disables duplicate sends and shows progress");
            CompletableFuture<Void> heartbeat = new CompletableFuture<>(); Platform.runLater(() -> heartbeat.complete(null));
            heartbeat.get(500, TimeUnit.MILLISECONDS);
            yes(fx(() -> node("rag-send", Button.class).isDisabled()), "JavaFX heartbeat runs while HTTP is still pending");
            finish();
            yes(fx(() -> textContains(lastCard(), "Réponse documentaire العربية.")), "backend answer is displayed with Unicode intact");
            run(() -> {
                TitledPane sources = (TitledPane) lastCard().lookup("#rag-sources"); sources.setAnimated(false); sources.setExpanded(true);
                pane.applyCss(); pane.layout();
            });
            yes(fx(() -> textContains(lastCard(), "TICHY-B12-S0") && textContains(lastCard(), "Fiche 09-07-س")
                    && textContains(lastCard(), "Téléphone") && textContains(lastCard(), "provisional")
                    && textContains(lastCard(), "Vérification officielle non établie")), "source reference, section, excerpt and unverified review status are rendered");
            yes(fx(() -> node("rag-question", TextField.class).getText().isEmpty()), "successful reply clears the question field");
            mount(client, history);
            yes(fx(() -> textContains(pane, "Réponse documentaire العربية.")), "history survives rebuilding the pane within the same role session");
            fixture.delay = 0; fixture.response = RagClientIntegrationTest.noEvidence(); send("Une fiche absente ?"); finish();
            yes(fx(() -> textContains(lastCard(), "Information non trouvée") && lastCard().lookup("#rag-sources") == null
                    && node("rag-history", VBox.class).getChildren().size() == 2), "no-evidence answer has no invented sources and earlier history is retained");
            fixture.status = 503; send("Question à conserver"); finish();
            yes(fx(() -> textContains(lastCard(), "RAG indisponible") && node("rag-question", TextField.class).getText().equals("Question à conserver")
                    && lastCard().lookup("#rag-answer") == null), "unavailable model/retrieval service shows an error, preserves input and does not invent an answer");
            fixture.status = 200; fixture.response = "{}"; send("Réponse incorrecte"); finish();
            yes(fx(() -> textContains(lastCard(), "Réponse IA invalide") && lastCard().lookup("#rag-answer") == null), "invalid JSON contract is shown as a recoverable error");
            fixture.response = RagClientIntegrationTest.evidence(); fixture.delay = 900; send("Annuler cette demande");
            run(() -> node("rag-cancel", Button.class).fire());
            Thread.sleep(1100);
            yes(fx(() -> textContains(lastCard(), "Requête annulée") && lastCard().lookup("#rag-answer") == null
                    && !node("rag-send", Button.class).isDisabled()), "cancelled request cannot overwrite history with a late answer");
            history.close();
            AssistantPane.Session timeoutSession = new AssistantPane.Session(); mount(fixture.client(Duration.ofMillis(150)), timeoutSession);
            send("Question trop lente"); finish();
            yes(fx(() -> textContains(lastCard(), "Délai de réponse IA dépassé") && !node("rag-question", TextField.class).isDisabled()), "timeout leaves the interface usable");
            timeoutSession.close();

            fixture.delay = 0;
            fixture.health = "{\"ready\":false,\"services\":{\"ollama\":\"error\",\"qdrant\":\"ok\"}}";
            AssistantPane.Session degraded = new AssistantPane.Session(); mount(client, degraded);
            until(() -> node("rag-status", Label.class).getText().contains("Services non prêts"));
            yes(fx(() -> !node("rag-send", Button.class).isDisabled()), "degraded health is visible without locking the documentary interface");
            degraded.close();

            String oldUrl = System.getProperty("orsec.ai.rag.url"); System.setProperty("orsec.ai.rag.url", fixture.uri().toString());
            try {
                ServerHost host = new ServerHost(AppPaths.data().resolve("ui-server.bin"), "rag-ui-test"); host.start(4178);
                try {
                    for (Role role : Role.values()) {
                        ClientService operational = new ClientService(role); operational.configure("127.0.0.1", "rag-ui-test"); operational.sync();
                        byte[] before = Codec.state(operational.getState());
                        fx(() -> {
                            DesktopApp app = new DesktopApp(); Stage window = new Stage(); app.start(window);
                            set(app, "role", role); set(app, "client", operational); call(app, "buildShell", new Class<?>[]{});
                            call(app, "showSection", new Class<?>[]{String.class}, "Assistant IA");
                            Parent root = window.getScene().getRoot(); root.applyCss(); root.layout();
                            TabPane tabs = (TabPane) root.lookup("#orsec-assistant-tabs");
                            yes(tabs != null && tabs.getSelectionModel().getSelectedItem().getText().equals("RAG documentaire")
                                    && root.lookup("#rag-question") != null, role + " real Assistant IA navigation opens the documentary RAG");
                            yes(tabs.getTabs().stream().map(Tab::getText).toList().containsAll(List.of("Questions", "Simulation", "Missions et moyens", "Rechercher dans le plan")),
                                    role + " deterministic questions, calculations, plans and simulation tabs remain available");
                            tabs.getSelectionModel().select(tabs.getTabs().stream().filter(t -> t.getText().equals("Questions")).findFirst().orElseThrow());
                            root.applyCss(); root.layout();
                            yes(root.lookupAll(".button").stream().anyMatch(n -> n instanceof Button b && b.getText().equals("Pourquoi manque-t-il des places ?")),
                                    role + " local question controls remain accessible");
                            ((AssistantPane.Session) get(app, "ragSession")).close(); window.close();
                            return null;
                        });
                        yes(Arrays.equals(before, Codec.state(operational.getState())), role + " opening RAG/navigation does not mutate operational state");
                    }
                } finally { host.stop(); }
            } finally {
                if (oldUrl == null) System.clearProperty("orsec.ai.rag.url"); else System.setProperty("orsec.ai.rag.url", oldUrl);
            }
            System.setProperty("orsec.ai.rag.url", "http://192.168.1.7:8000");
            try {
                run(() -> { pane = new AssistantPane(); stage.setScene(new Scene(pane, 1000, 800)); pane.applyCss(); });
                yes(fx(() -> node("rag-send", Button.class).isDisabled() && node("rag-status", Label.class).getText().contains("Configuration IA invalide")),
                        "invalid/remote configuration is contained in the pane and cannot crash ORSEC");
            } finally { System.clearProperty("orsec.ai.rag.url"); }
            int unavailablePort;
            try (var socket = new java.net.ServerSocket(0)) { unavailablePort = socket.getLocalPort(); }
            HttpRagClient unavailable = new HttpRagClient(new RagConfig(java.net.URI.create("http://127.0.0.1:" + unavailablePort),
                    Duration.ofMillis(200), Duration.ofSeconds(1), Duration.ofSeconds(1), "tichy"));
            AssistantPane.Session offlineSession = new AssistantPane.Session(); mount(unavailable, offlineSession);
            until(() -> node("rag-status", Label.class).getText().contains("API IA inaccessible"));
            send("Docker arrêté"); finish();
            yes(fx(() -> textContains(lastCard(), "API IA inaccessible") && !node("rag-send", Button.class).isDisabled()),
                    "stopped backend/Docker shows a recoverable error without crashing navigation");
            offlineSession.close();
        } finally { history.close(); run(() -> { if (stage != null) stage.close(); }); Platform.exit(); }
        System.out.println("ALL " + checks + " RAG JAVAFX CHECKS PASSED");
    }
    static Object get(Object target, String field) throws Exception {
        Field member = target.getClass().getDeclaredField(field); member.setAccessible(true); return member.get(target);
    }
}
