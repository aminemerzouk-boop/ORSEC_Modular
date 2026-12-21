package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Drop-in JavaFX component for the supplied Tichy export. No WebView, JavaScript, or new libraries.
 * Plan and Satellite share exactly the same projected, selectable road geometry and live state.
 */
public final class TichyMap extends BorderPane {
    private final Role role;
    private final Pane viewport = new Pane();
    private final Canvas tilesCanvas = new Canvas(), roadsCanvas = new Canvas(), overlayCanvas = new Canvas();
    private final Label selection = new Label("Cliquez un tronçon pour le sélectionner ; double-cliquez pour ouvrir sa fiche.");
    private final Label status = new Label(), attribution = new Label(), summary = new Label();
    private final ToggleButton plan = new ToggleButton("Plan"), satellite = new ToggleButton("Satellite");
    private final CheckBox onlineSwitch = new CheckBox("Fond en ligne"), history = new CheckBox("Dossiers clôturés");
    private final CheckBox scope = new CheckBox("Exercice courant uniquement");
    private final Set<String> active = new HashSet<>();
    private final Map<String, CheckBox> layerChecks = new HashMap<>();
    private boolean initialState = true;
    private final Tooltip tooltip = new Tooltip();
    private final List<Marker> markers = new ArrayList<>();
    private final Map<String, Record> roadStates = new HashMap<>();
    private final Map<String, Color> colors = new HashMap<>();
    private State state = new State();
    private TichyTiles tiles;
    private TichyTiles.Base base = TichyTiles.Base.PLAN;
    private String viewKey = "", selectedRoad = "", hoveredRoad = "", selectedRecord = "";
    private double centerX, centerY, pressX, pressY, lastX, lastY;
    private int zoom = 12;
    private boolean fitOnResize = true, drawPending, tilesDirty = true, dragged;
    private boolean online = !Boolean.getBoolean("orsec.map.offline");
    @SuppressWarnings("unused")
    private long baseRenderCount;
    private Consumer<OsmData.Feature> roadHandler;
    private Consumer<Record> recordHandler;
    private BiConsumer<Double, Double> placement;
    private record Marker(double x, double y, Record record, boolean inherited) {}

    public TichyMap(Role role) {
        this.role = Objects.requireNonNull(role);
        setId("tichy-map");
        setMinSize(0, 420); setPrefSize(1000, 660);
        active.addAll(TichyData.layersFor(role));
        TichyData.Bounds bounds = TichyData.BOUNDS;
        centerX = (TichyData.worldX(bounds.west()) + TichyData.worldX(bounds.east())) / 2;
        centerY = (TichyData.worldY(bounds.south()) + TichyData.worldY(bounds.north())) / 2;

        viewport.setMinSize(0, 220); viewport.setPrefSize(1000, 460);
        viewport.setId("tichy-viewport"); viewport.setFocusTraversable(true);
        viewport.setCursor(Cursor.OPEN_HAND);
        viewport.getChildren().addAll(tilesCanvas, roadsCanvas, overlayCanvas);
        for (Canvas canvas : List.of(tilesCanvas, roadsCanvas, overlayCanvas)) {
            canvas.widthProperty().bind(viewport.widthProperty());
            canvas.heightProperty().bind(viewport.heightProperty());
            canvas.setMouseTransparent(true);
        }
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(viewport.widthProperty()); clip.heightProperty().bind(viewport.heightProperty());
        viewport.setClip(clip);
        viewport.widthProperty().addListener((observable, old, value) -> requestDraw());
        viewport.heightProperty().addListener((observable, old, value) -> requestDraw());
        setTop(toolbar()); setCenter(viewport); setBottom(footer());
        installMouse();
        sceneProperty().addListener((observable, old, scene) -> {
            if (tiles != null) { tiles.close(); tiles = null; }
            if (scene != null) tiles = new TichyTiles(() -> { tilesDirty = true; requestDraw(); });
            viewKey = ""; requestDraw();
        });
        setSatellite(false);
    }

    public void onRoad(Consumer<OsmData.Feature> callback) { roadHandler = callback; }
    public void onSelect(Consumer<Record> callback) { recordHandler = callback; }
    public Role role() { return role; }
    public boolean isSatellite() { return base == TichyTiles.Base.SATELLITE; }
    public void setSatellite(boolean enabled) {
        base = enabled ? TichyTiles.Base.SATELLITE : TichyTiles.Base.PLAN;
        plan.setSelected(!enabled); satellite.setSelected(enabled);
        // These credits are outside the canvas, so they remain visible even with missing tiles.
        attribution.setText("Routes : © OpenStreetMap contributors · ODbL 1.0 · "
            + (enabled ? "Imagerie : Tiles © Esri — Esri, Maxar, Earthstar Geographics et la communauté SIG."
                : "Fond : © OpenStreetMap contributors · openstreetmap.org/copyright"));
        viewKey = ""; tilesDirty = true; requestDraw();
    }
    public void reset() { fitOnResize = true; viewKey = ""; requestDraw(); }
    public void zoom(double factor) {
        zoomAt(factor > 1 ? 1 : -1, viewport.getWidth() / 2, viewport.getHeight() / 2);
    }
    public void focus(double longitude, double latitude) {
        if (!TichyData.validGps(longitude, latitude)) return;
        fitOnResize = false; centerX = TichyData.worldX(longitude); centerY = TichyData.worldY(latitude);
        zoom = Math.max(zoom, 15); requestDraw();
    }
    public void placeNext(BiConsumer<Double, Double> callback) {
        placement = Objects.requireNonNull(callback); viewport.setCursor(Cursor.CROSSHAIR); viewport.requestFocus();
        selection.setText("Cliquez pour choisir un GPS ; Échap pour annuler. L'application doit ensuite enregistrer la modification.");
    }

    /** Call on the FX thread after synchronization. This never resets the view, base, or selection. */
    public void render(State state) {
        this.state = Objects.requireNonNull(state);
        if (initialState) {
            initialState = false;
            // Preserve the existing exercise map's opt-in inventory and current-session scope.
            if (Exercise.current(state) != null) for (String kind : List.of("TEAM", "RESOURCE")) {
                active.remove(kind);
                if (layerChecks.containsKey(kind)) layerChecks.get(kind).setSelected(false);
            }
        }
        roadStates.clear();
        for (Record record : state.byKind("ROAD")) {
            if (TichyData.road(record.f("osmId")) != null && inScope(record)) roadStates.put(record.f("osmId"), record);
        }
        updateSelection(); requestDraw();
    }
    private String exerciseFilter=null;
    public void selectExercise(String id){exerciseFilter=id;requestDraw();}
    private boolean inScope(Record record) {
        if(exerciseFilter!=null)return TichyPlan.scope(record).equals(exerciseFilter);
        return BejaiaMap.inScope(record, state, scope.isSelected());
    }

    private VBox toolbar() {
        plan.setId("tichy-plan"); satellite.setId("tichy-satellite");
        plan.setOnAction(event -> setSatellite(false)); satellite.setOnAction(event -> setSatellite(true));
        onlineSwitch.setSelected(online); onlineSwitch.setId("tichy-online");
        onlineSwitch.setOnAction(event -> {
            online = onlineSwitch.isSelected();
            // Cancel queued network work when the operator switches off online backgrounds.
            if (tiles != null) tiles.close();
            tiles = getScene() == null ? null : new TichyTiles(() -> { tilesDirty = true; requestDraw(); });
            tilesDirty = true; requestDraw();
        });
        TextField search = new TextField(); search.setPromptText("Route : nom, RN 9, identifiant OSM…");
        search.setId("tichy-search"); search.setPrefColumnCount(20);
        search.setOnAction(event -> searchRoads(search.getText()));
        FlowPane navigation = new FlowPane(8, 6, plan, satellite, button("Vue Tichy", this::reset),
            button("+", () -> zoom(2)), button("−", () -> zoom(.5)), onlineSwitch,
            button("Réessayer le fond", () -> { if (tiles != null) tiles.retry(); }),
            search, button("Chercher", () -> searchRoads(search.getText())));
        FlowPane layers = new FlowPane(10, 6);
        for (String kind : List.of("REPORT", "EVENT", "MISSION", "FACILITY", "SHELTER", "TEAM", "RESOURCE")) {
            if (!active.contains(kind)) continue;
            CheckBox check = new CheckBox(Catalog.kindName(kind)); check.setSelected(true);
            check.setGraphic(new javafx.scene.shape.Circle(5, Color.web(BejaiaMap.markerColor(kind))));
            check.setId("tichy-layer-" + kind.toLowerCase(java.util.Locale.ROOT));
            check.setOnAction(event -> { if (check.isSelected()) active.add(kind); else active.remove(kind); requestDraw(); });
            layerChecks.put(kind, check); layers.getChildren().add(check);
        }
        history.setOnAction(event -> requestDraw()); layers.getChildren().add(history);
        scope.setSelected(true); scope.setId("tichy-exercise-scope");
        scope.setOnAction(event -> render(state)); layers.getChildren().add(scope);
        ComboBox<TichyData.Reference> references = new ComboBox<>();
        references.getItems().setAll(TichyData.referencesFor(role)); references.getSelectionModel().selectFirst();
        references.setId("tichy-references"); references.setMaxWidth(280);
        Button consult = button("Consulter le plan ORSEC", () -> showReference(references.getValue()));
        consult.setId("tichy-reference-open");
        FlowPane documents = new FlowPane(8, 6, new Label(role.name() + " · " + role.title), references, consult);
        Label note = new Label("Plans ORSEC = images de référence non géoréférencées, pas des zones GPS cliquables.");
        note.setWrapText(true); note.getStyleClass().add("muted");
        VBox box = new VBox(8, navigation, layers, documents, note); box.setPadding(new Insets(0, 0, 10, 0));
        return box;
    }

    private VBox footer() {
        selection.setWrapText(true); selection.setId("tichy-selection");
        status.setWrapText(true); status.setId("tichy-status");
        attribution.setWrapText(true); attribution.getStyleClass().add("muted");
        summary.setWrapText(true); summary.setId("tichy-summary");
        Label legend = new Label("Routes : bleu = OSM sans état renseigné · vert = ouverte · rouge pointillé = bloquée · orange = restreinte · gris = inconnue · violet = sélection");
        legend.setWrapText(true);
        FlowPane selected = new FlowPane(8, 6, selection, button("Ouvrir la fiche sélectionnée", this::openSelection));
        VBox box = new VBox(5, selected, legend, status, summary, attribution);
        box.setPadding(new Insets(10, 0, 0, 0)); return box;
    }

    private void installMouse() {
        Tooltip.install(viewport, tooltip);
        viewport.setOnScroll(event -> {
            if (event.getDeltaY() != 0) zoomAt(event.getDeltaY() > 0 ? 1 : -1, event.getX(), event.getY());
            event.consume();
        });
        viewport.setOnMousePressed(event -> {
            viewport.requestFocus(); pressX = lastX = event.getX(); pressY = lastY = event.getY(); dragged = false;
        });
        viewport.setOnMouseDragged(event -> {
            if (placement != null) return;
            if (Math.hypot(event.getX() - pressX, event.getY() - pressY) > 4) dragged = true;
            if (!dragged) return;
            fitOnResize = false;
            centerX = clamp(centerX - (event.getX() - lastX) / worldSize(), 0, 1);
            centerY = clamp(centerY - (event.getY() - lastY) / worldSize(), 0, 1);
            lastX = event.getX(); lastY = event.getY(); viewport.setCursor(Cursor.CLOSED_HAND); requestDraw();
        });
        viewport.setOnMouseReleased(event -> viewport.setCursor(placement != null ? Cursor.CROSSHAIR : Cursor.OPEN_HAND));
        viewport.setOnMouseClicked(event -> {
            if (dragged) return;
            if (placement != null) {
                BiConsumer<Double, Double> callback = placement; placement = null; viewport.setCursor(Cursor.OPEN_HAND);
                callback.accept(TichyData.longitudeOf(worldX(event.getX())), TichyData.latitudeOf(worldY(event.getY())));
                updateSelection(); return;
            }
            Marker marker = markerAt(event.getX(), event.getY());
            if (marker != null) { selectedRecord = marker.record.id; selectedRoad = ""; }
            else {
                TichyData.Road road = pickRoad(event.getX(), event.getY());
                if (road == null) return;
                selectedRoad = road.id; selectedRecord = "";
            }
            updateSelection(); requestDraw();
            if (event.getClickCount() == 2) openSelection();
        });
        viewport.setOnMouseMoved(event -> {
            if (placement != null) return;
            Marker marker = markerAt(event.getX(), event.getY());
            TichyData.Road road = marker == null ? pickRoad(event.getX(), event.getY()) : null;
            String hover = road == null ? "" : road.id;
            if (!hoveredRoad.equals(hover)) { hoveredRoad = hover; requestDraw(); }
            viewport.setCursor(marker != null || road != null ? Cursor.HAND : Cursor.OPEN_HAND);
            tooltip.setText(marker != null ? marker.record.title + " · " + marker.record.status
                + (marker.inherited ? "\nGPS hérité de l'événement" : "\nGPS du dossier")
                : road != null ? road.details() + "\nÉtat : " + roadStatus(road.id)
                : String.format(java.util.Locale.ROOT, "GPS %.6f, %.6f",
                    TichyData.latitudeOf(worldY(event.getY())), TichyData.longitudeOf(worldX(event.getX()))));
        });
        viewport.setOnMouseExited(event -> { if (!hoveredRoad.isEmpty()) { hoveredRoad = ""; requestDraw(); } });
        viewport.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE && placement != null) {
                placement = null; viewport.setCursor(Cursor.OPEN_HAND); updateSelection(); event.consume();
            }
        });
    }

    private void zoomAt(int delta, double px, double py) {
        fitOnResize = false;
        double anchorX = worldX(px), anchorY = worldY(py);
        zoom = Math.max(8, Math.min(19, zoom + delta));
        centerX = clamp(anchorX - (px - viewport.getWidth() / 2) / worldSize(), 0, 1);
        centerY = clamp(anchorY - (py - viewport.getHeight() / 2) / worldSize(), 0, 1); requestDraw();
    }
    private double worldSize() { return Math.scalb(256.0, zoom); }
    private double x(double world) { return (world - centerX) * worldSize() + viewport.getWidth() / 2; }
    private double y(double world) { return (world - centerY) * worldSize() + viewport.getHeight() / 2; }
    private double worldX(double pixel) { return centerX + (pixel - viewport.getWidth() / 2) / worldSize(); }
    private double worldY(double pixel) { return centerY + (pixel - viewport.getHeight() / 2) / worldSize(); }
    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
    private void fit(TichyData.Bounds bounds) {
        centerX = (TichyData.worldX(bounds.west()) + TichyData.worldX(bounds.east())) / 2;
        centerY = (TichyData.worldY(bounds.north()) + TichyData.worldY(bounds.south())) / 2;
        double dx = Math.max(.000005, TichyData.worldX(bounds.east()) - TichyData.worldX(bounds.west()));
        double dy = Math.max(.000005, TichyData.worldY(bounds.south()) - TichyData.worldY(bounds.north()));
        double scale = Math.min(Math.max(100, viewport.getWidth() - 70) / (256 * dx),
            Math.max(100, viewport.getHeight() - 70) / (256 * dy));
        zoom = (int) clamp(Math.floor(Math.log(scale) / Math.log(2)), 8, 18);
    }
    @Override protected void layoutChildren(){
        super.layoutChildren();
        draw();
    }

    private void requestDraw() {
        if (drawPending) return;
        drawPending = true;
        Platform.runLater(() -> { drawPending = false; if (getScene() != null && isVisible()) draw(); });
    }
    private void draw() {
        if (viewport.getWidth() < 1 || viewport.getHeight() < 1) return;
        if (fitOnResize) fit(TichyData.BOUNDS);
        String key = centerX + ":" + centerY + ":" + zoom + ":" + viewport.getWidth() + ":" + viewport.getHeight() + ":" + base;
        boolean moved = !key.equals(viewKey);
        if (moved || tilesDirty) { drawTiles(); tilesDirty = false; }
        if (moved) { drawRoads(); viewKey = key; }
        drawOverlay();
    }
    private void drawTiles() {
        GraphicsContext graphics = tilesCanvas.getGraphicsContext2D();
        graphics.setFill(color(isSatellite() ? "#203441" : "#edf0e6"));
        graphics.fillRect(0, 0, viewport.getWidth(), viewport.getHeight());
        int count = 1 << zoom;
        int left = Math.max(0, (int) Math.floor(worldX(0) * count));
        int right = Math.min(count - 1, (int) Math.floor(worldX(viewport.getWidth()) * count));
        int top = Math.max(0, (int) Math.floor(worldY(0) * count));
        int bottom = Math.min(count - 1, (int) Math.floor(worldY(viewport.getHeight()) * count));
        int total = 0, ready = 0, failed = 0, loading = 0;
        for (int tx = left; tx <= right; tx++) for (int ty = top; ty <= bottom; ty++) {
            total++;
            TichyTiles.Tile tile = tiles == null ? null : tiles.get(base, zoom, tx, ty, online);
            if (tile != null && tile.image != null) { graphics.drawImage(tile.image, x(tx / (double) count), y(ty / (double) count), 256, 256); ready++; }
            if (tile != null && tile.failed) failed++;
            if (tile != null && tile.loading) loading++;
        }
        String message = base.title + " · ";
        if (!online) message += ready == total && total > 0 ? "fond en cache, réseau désactivé" : "hors ligne : fond absent/partiel, routes locales actives";
        else if (failed > 0) message += "fond indisponible/partiel (réseau ou fournisseur), routes locales actives";
        else if (ready < total || loading > 0) message += "chargement du fond… routes locales déjà actives";
        else message += "fond chargé";
        status.setText(message);
    }
    private boolean visible(TichyData.Road road) {
        return x(road.maxX) >= -10 && x(road.minX) <= viewport.getWidth() + 10
            && y(road.maxY) >= -10 && y(road.minY) <= viewport.getHeight() + 10;
    }
    private void path(GraphicsContext graphics, TichyData.Road road) {
        graphics.beginPath();
        for (double[] points : road.paths) {
            graphics.moveTo(x(points[0]), y(points[1]));
            for (int i = 2; i < points.length; i += 2) graphics.lineTo(x(points[i]), y(points[i + 1]));
        }
        graphics.stroke();
    }
    private void drawRoads() {
        baseRenderCount++;
        GraphicsContext graphics = roadsCanvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, viewport.getWidth(), viewport.getHeight());
        graphics.setLineCap(javafx.scene.shape.StrokeLineCap.ROUND); graphics.setLineDashes();
        for (TichyData.Road road : TichyData.ROADS) if (visible(road)) {
            graphics.setLineWidth(5); graphics.setStroke(color(isSatellite() ? "#132939" : "#ffffff")); path(graphics, road);
            graphics.setLineWidth(2.5); graphics.setStroke(color("#159ddd")); path(graphics, road);
        }
    }
    private void drawOverlay() {
        GraphicsContext graphics = overlayCanvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, viewport.getWidth(), viewport.getHeight()); graphics.setLineDashes(); markers.clear();
        for (Map.Entry<String, Record> entry : roadStates.entrySet()) {
            TichyData.Road road = TichyData.road(entry.getKey());
            if (!visible(road)) continue;
            String status = entry.getValue().status;
            graphics.setStroke(color(switch (status) {
                case "OUVERTE" -> "#16945c"; case "BLOQUÉE" -> "#ed4659";
                case "RESTREINTE" -> "#f3a51e"; default -> "#8491a1";
            }));
            graphics.setLineWidth(3.5);
            if (status.equals("BLOQUÉE")) graphics.setLineDashes(8, 5);
            path(graphics, road); graphics.setLineDashes();
        }
        for (String id : List.of(hoveredRoad, selectedRoad)) {
            TichyData.Road road = TichyData.road(id);
            if (road != null && visible(road)) {
                // Purple casing preserves the operational state color down the center.
                graphics.setLineWidth(8); graphics.setStroke(color("#a855f7")); path(graphics, road);
                Record record = roadStates.get(id);
                graphics.setLineWidth(3.5);
                graphics.setStroke(color(record == null ? "#159ddd" : switch (record.status) {
                    case "OUVERTE" -> "#16945c"; case "BLOQUÉE" -> "#ed4659";
                    case "RESTREINTE" -> "#f3a51e"; default -> "#8491a1";
                }));
                if (record != null && record.status.equals("BLOQUÉE")) graphics.setLineDashes(8, 5);
                path(graphics, road); graphics.setLineDashes();
            }
        }
        int unplaced = 0, outside = 0, inArea = 0;
        for (Record record : state.records.values()) {
            if (!active.contains(record.kind) || !TichyData.relevant(role, record) || !inScope(record)
                    || !history.isSelected() && Catalog.closed(record)) continue;
            double[] gps = TichyData.position(record, state);
            if (gps == null) { unplaced++; continue; }
            if (!TichyData.BOUNDS.contains(gps[0], gps[1])) { outside++; continue; }
            inArea++;
            double px = x(TichyData.worldX(gps[0])), py = y(TichyData.worldY(gps[1]));
            if (px < -12 || py < -12 || px > viewport.getWidth() + 12 || py > viewport.getHeight() + 12) continue;
            graphics.setFill(color(BejaiaMap.markerColor(record.kind))); graphics.fillOval(px - 7, py - 7, 14, 14);
            graphics.setStroke(Color.WHITE); graphics.setLineWidth(2); graphics.strokeOval(px - 7, py - 7, 14, 14);
            if (record.id.equals(selectedRecord)) {
                graphics.setStroke(color("#a855f7")); graphics.setLineWidth(3); graphics.strokeOval(px - 11, py - 11, 22, 22);
            }
            markers.add(new Marker(px, py, record, !TichyData.hasGps(record)));
        }
        summary.setText(TichyData.ROADS.size() + " tronçons OSM · " + inArea + " dossier(s) dans l'emprise de l'export · "
            + outside + " hors emprise · " + unplaced + " sans GPS. Aucun ancien dossier n'est déplacé automatiquement à Tichy.");
    }
    private TichyData.Road pickRoad(double px, double py) {
        TichyData.Road best = null; double distance = 9;
        for (TichyData.Road road : TichyData.ROADS) if (visible(road)) for (double[] points : road.paths) {
            for (int i = 2; i < points.length; i += 2) {
                double ax = x(points[i - 2]), ay = y(points[i - 1]), dx = x(points[i]) - ax, dy = y(points[i + 1]) - ay;
                double t = clamp(((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy + 1e-20), 0, 1);
                double candidate = Math.hypot(px - ax - t * dx, py - ay - t * dy);
                if (candidate < distance) { distance = candidate; best = road; }
            }
        }
        return best;
    }
    private Marker markerAt(double x, double y) {
        Marker best = null; double distance = 11;
        for (Marker marker : markers) {
            double candidate = Math.hypot(marker.x - x, marker.y - y);
            if (candidate < distance) { best = marker; distance = candidate; }
        }
        return best;
    }
    private String roadStatus(String id) {
        Record record = roadStates.get(id); return record == null ? "non renseigné (OSM ne donne pas l'état opérationnel)" : record.status;
    }
    private void updateSelection() {
        if (placement != null) return;
        TichyData.Road road = TichyData.road(selectedRoad); Record record = state.get(selectedRecord);
        selection.setText(road != null ? road.details() + " · État : " + roadStatus(road.id)
            : record != null ? record.id + " · " + record.title + " · " + record.status
            : "Cliquez un tronçon pour le sélectionner ; double-cliquez pour ouvrir sa fiche.");
    }
    private void openSelection() {
        TichyData.Road road = TichyData.road(selectedRoad); Record record = state.get(selectedRecord);
        if (road != null && roadHandler != null) roadHandler.accept(road.feature());
        else if (record != null && recordHandler != null) recordHandler.accept(record);
        else if (road != null || record != null) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION, selection.getText(), ButtonType.CLOSE);
            if (getScene() != null) alert.initOwner(getScene().getWindow());
            alert.setHeaderText("Lecture cartographique"); alert.showAndWait();
        }
    }
    private void searchRoads(String query) {
        String normalized = TichyData.normalize(query);
        if (normalized.isEmpty()) { selection.setText("Saisissez un nom, une référence (RN 9) ou un identifiant OSM."); return; }
        List<TichyData.Road> found = TichyData.ROADS.stream()
            .filter(road -> TichyData.normalize(road.title() + " " + road.ref + " " + road.id).contains(normalized)).toList();
        if (found.isEmpty()) { selection.setText("Aucun tronçon de l'export ne correspond à « " + query + " »."); return; }
        Dialog<TichyData.Road> dialog = new Dialog<>(); dialog.setTitle("Routes de Tichy · " + found.size() + " résultat(s)");
        if (getScene() != null) dialog.initOwner(getScene().getWindow());
        ListView<TichyData.Road> list = new ListView<>(); list.getItems().setAll(found); list.getSelectionModel().selectFirst();
        list.setPrefSize(580, 330); dialog.getDialogPane().setContent(list);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button == ButtonType.OK ? list.getSelectionModel().getSelectedItem() : null);
        dialog.showAndWait().ifPresent(road -> {
            selectedRoad = road.id; selectedRecord = ""; fitOnResize = false; fit(road.bounds()); updateSelection(); requestDraw();
        });
    }
    private void showReference(TichyData.Reference reference) {
        if (reference == null) return;
        Dialog<Void> dialog = new Dialog<>(); dialog.setTitle("Plan ORSEC Tichy · " + reference.title); dialog.setResizable(true);
        if (getScene() != null) dialog.initOwner(getScene().getWindow());
        Label note = new Label("Document fourni : plan ORSEC Tichy_Bejaia · Image non géoréférencée.\n"
            + "Consultation uniquement : aucune zone ni fermeture routière n'est déduite de cette image.");
        note.setWrapText(true); note.setId("tichy-reference-warning");
        try (InputStream input = TichyData.resource(reference.filename)) {
            Image image = new Image(input); if (image.isError()) throw new IOException("Image illisible");
            ImageView view = new ImageView(image); view.setPreserveRatio(true);
            Slider size = new Slider(.25, 1.75, .65); size.setShowTickLabels(true);
            view.fitWidthProperty().bind(size.valueProperty().multiply(image.getWidth()));
            ScrollPane scroll = new ScrollPane(view); scroll.setPannable(true); scroll.setPrefViewportWidth(760); scroll.setPrefViewportHeight(510);
            dialog.getDialogPane().setContent(new VBox(10, note, new Label("Zoom du document"), size, scroll));
        } catch (IOException exception) { dialog.getDialogPane().setContent(new Label(exception.getMessage())); }
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE); dialog.showAndWait();
    }
    private Color color(String value) { return colors.computeIfAbsent(value, Color::web); }
    private static Button button(String title, Runnable action) {
        Button button = new Button(title); button.setOnAction(event -> action.run()); return button;
    }
}
