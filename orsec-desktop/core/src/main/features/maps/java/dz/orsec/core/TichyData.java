package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/** Lossless, local road data. Coordinates are WGS84; screen/tile coordinates use Web Mercator. */
public final class TichyData {
    private TichyData() {}
    public static final double MAX_LATITUDE = 85.05112878;

    public record Bounds(double west, double south, double east, double north) {
        public boolean contains(double lon, double lat) {
            return lon >= west && lon <= east && lat >= south && lat <= north;
        }
    }

    public static final class Road {
        public final String id, name, ref, highway, surface, oneway, maxspeed;
        /** Flattened paths in normalized XYZ/Web Mercator coordinates, computed once. */
        final List<double[]> paths;
        final double minX, minY, maxX, maxY;
        private final Bounds bounds;

        private Road(String[] tags, List<double[]> coordinates) {
            id = tags[0]; name = tags[1]; ref = tags[2]; highway = tags[3];
            surface = tags[4]; oneway = tags[5]; maxspeed = tags[6];
            double west = 180, east = -180, south = 90, north = -90;
            List<double[]> projected = new ArrayList<>();
            for (double[] points : coordinates) {
                double[] path = new double[points.length];
                for (int i = 0; i < points.length; i += 2) {
                    double lon = points[i], lat = points[i + 1];
                    if (!validGps(lon, lat)) throw new IllegalArgumentException("GPS invalide : " + id);
                    west = Math.min(west, lon); east = Math.max(east, lon);
                    south = Math.min(south, lat); north = Math.max(north, lat);
                    path[i] = worldX(lon); path[i + 1] = worldY(lat);
                }
                projected.add(path);
            }
            paths = List.copyOf(projected);
            bounds = new Bounds(west, south, east, north);
            minX = worldX(west); maxX = worldX(east);
            minY = worldY(north); maxY = worldY(south);
        }

        public Bounds bounds() { return bounds; }
        public String title() { return !name.isBlank() ? name : !ref.isBlank() ? ref : "Voie sans nom"; }
        public double longitude() { return longitudeOf((minX + maxX) / 2); }
        public double latitude() { return latitudeOf((minY + maxY) / 2); }
        public String details() {
            return title() + " · " + id + " · " + highway
                + (ref.isBlank() || ref.equals(name) ? "" : " · " + ref)
                + (surface.isBlank() ? "" : " · sol : " + surface)
                + (oneway.isBlank() ? "" : " · oneway : " + oneway)
                + (maxspeed.isBlank() ? "" : " · maxspeed OSM : " + maxspeed);
        }

        /** Adapter for the application's existing roadDossier(OsmData.Feature) callback. */
        public OsmData.Feature feature() {
            OsmData.Feature feature = new OsmData.Feature();
            feature.layer = "road"; feature.id = id;
            feature.name = !name.isBlank() ? name : ref;
            feature.category = highway; feature.kind = ref;
            feature.address = details(); feature.type = paths.size() == 1 ? "LineString" : "MultiLineString";
            for (double[] points : paths) {
                double[] path = new double[points.length];
                for (int i = 0; i < points.length; i += 2) {
                    // The legacy feature format uses longitude / Mercator degrees, not XYZ fractions.
                    path[i] = longitudeOf(points[i]);
                    path[i + 1] = 180 - points[i + 1] * 360;
                    feature.minX = Math.min(feature.minX, path[i]);
                    feature.maxX = Math.max(feature.maxX, path[i]);
                    feature.minY = Math.min(feature.minY, path[i + 1]);
                    feature.maxY = Math.max(feature.maxY, path[i + 1]);
                }
                feature.paths.add(path);
            }
            return feature;
        }
        @Override public String toString() { return title() + " · " + id; }
    }

    public enum Reference {
        LAND_USE("Occupation des sols", "occupation-sols.jpg"),
        LANDSLIDES("Chutes de pierres / glissements", "mouvements-terrain.jpg"),
        FLOODS("Inondations", "inondations.jpg"),
        RISKS("Synthèse des risques naturels", "synthese-risques.jpg"),
        FOREST_FIRES("Feux de forêts", "feux-forets.jpg"),
        HOUSING("Concentration d'habitation", "habitat.jpg");
        public final String title, filename;
        Reference(String title, String filename) { this.title = title; this.filename = filename; }
        @Override public String toString() { return title; }
    }

    /** Suggested operational profiles, not access-control rules. The server still authorizes every write. */
    public static Set<String> layersFor(Role role) {
        return switch (role) {
            case PC01, PC07 -> Set.of("REPORT", "EVENT", "MISSION", "FACILITY", "SHELTER", "TEAM", "RESOURCE");
            case PC02 -> Set.of("EVENT", "MISSION", "FACILITY", "SHELTER", "TEAM", "RESOURCE");
            case PC03, PC05 -> Set.of("EVENT", "MISSION", "TEAM", "RESOURCE");
            case PC04 -> Set.of("EVENT", "MISSION", "FACILITY", "TEAM", "RESOURCE");
            case PC06 -> Set.of("EVENT", "MISSION", "SHELTER", "TEAM", "RESOURCE");
        };
    }

    public static List<Reference> referencesFor(Role role) {
        return switch (role) {
            case PC01, PC07 -> List.of(Reference.RISKS, Reference.LANDSLIDES, Reference.FLOODS,
                Reference.FOREST_FIRES, Reference.HOUSING, Reference.LAND_USE);
            case PC02 -> List.of(Reference.RISKS, Reference.FOREST_FIRES, Reference.FLOODS, Reference.LANDSLIDES);
            case PC03 -> List.of(Reference.FLOODS, Reference.LANDSLIDES, Reference.HOUSING);
            case PC04 -> List.of(Reference.HOUSING, Reference.RISKS, Reference.FLOODS);
            case PC05 -> List.of(Reference.LANDSLIDES, Reference.FLOODS, Reference.LAND_USE);
            case PC06 -> List.of(Reference.HOUSING, Reference.FLOODS, Reference.RISKS);
        };
    }

    public static boolean relevant(Role role, Record record) {
        if (!layersFor(role).contains(record.kind)) return false;
        return role == Role.PC01 || role == Role.PC07
            || !Set.of("MISSION", "TEAM", "RESOURCE").contains(record.kind)
            || record.owner.equals(role.name());
    }

    /** Only explicit GPS or event-inherited GPS. No invented positions from a commune name. */
    public static double[] position(Record record, State state) {
        double[] gps = gps(record);
        if (gps != null) return gps;
        Record event = state.get(record.f("eventId"));
        return event == null || event == record ? null : gps(event);
    }

    public static boolean hasGps(Record record) { return gps(record) != null; }

    private static double[] gps(Record record) {
        try {
            double lon = Double.parseDouble(record.f("longitude"));
            double lat = Double.parseDouble(record.f("latitude"));
            return validGps(lon, lat) ? new double[] {lon, lat} : null;
        } catch (NumberFormatException exception) { return null; }
    }

    public static boolean validGps(double lon, double lat) {
        return Double.isFinite(lon) && Double.isFinite(lat)
            && lon >= -180 && lon <= 180 && lat >= -MAX_LATITUDE && lat <= MAX_LATITUDE;
    }
    public static double worldX(double lon) { return (lon + 180) / 360; }
    public static double worldY(double lat) {
        lat = Math.max(-MAX_LATITUDE, Math.min(MAX_LATITUDE, lat));
        return (1 - Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)) / Math.PI) / 2;
    }
    public static double longitudeOf(double x) { return x * 360 - 180; }
    public static double latitudeOf(double y) { return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y)))); }
    public static String normalize(String text) {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private record Bundle(String timestamp, List<Road> roads) {}
    private static final Bundle BUNDLE = read();
    public static final String TIMESTAMP = BUNDLE.timestamp();
    public static final List<Road> ROADS = BUNDLE.roads();
    private static final Map<String, Road> INDEX = new LinkedHashMap<>();
    public static final Bounds BOUNDS;
    static {
        double west = 180, south = 90, east = -180, north = -90;
        for (Road road : ROADS) {
            if (INDEX.put(road.id, road) != null) throw new IllegalStateException("ID Tichy dupliqué : " + road.id);
            west = Math.min(west, road.bounds.west); south = Math.min(south, road.bounds.south);
            east = Math.max(east, road.bounds.east); north = Math.max(north, road.bounds.north);
        }
        BOUNDS = new Bounds(west, south, east, north);
    }
    public static Road road(String id) { return INDEX.get(id); }
    /** Keep raw OSM IDs in osmId, but use a slash-free application record ID accepted by ServerEngine. */
    public static String recordId(String osmId) { return "OSM-" + osmId.replace('/', '-'); }
    static InputStream resource(String filename) throws IOException {
        InputStream stream = TichyData.class.getResourceAsStream("tichy/" + filename);
        if (stream == null) throw new IOException("Ressource Tichy manquante : " + filename);
        return stream;
    }

    private static Bundle read() {
        try (DataInputStream input = new DataInputStream(new GZIPInputStream(resource("routes.bin.gz")))) {
            if (input.readInt() != 0x54434859 || input.readInt() != 1) throw new IOException("Format TCHY invalide");
            String timestamp = text(input);
            int count = count(input, 10000);
            List<Road> roads = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                String[] tags = new String[7];
                for (int j = 0; j < tags.length; j++) tags[j] = text(input);
                List<double[]> paths = new ArrayList<>();
                int pathCount = count(input, 1000);
                for (int j = 0; j < pathCount; j++) {
                    int points = count(input, 200000);
                    if (points < 2) throw new IOException("Tronçon trop court");
                    double[] path = new double[points * 2];
                    for (int k = 0; k < path.length; k++) path[k] = input.readDouble();
                    paths.add(path);
                }
                if (tags[0].isBlank()) throw new IOException("ID Tichy manquant");
                roads.add(new Road(tags, paths));
            }
            if (input.read() != -1) throw new IOException("Données Tichy superflues");
            return new Bundle(timestamp, List.copyOf(roads));
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Impossible de charger les routes locales de Tichy", exception);
        }
    }
    private static int count(DataInputStream input, int maximum) throws IOException {
        int count = input.readInt();
        if (count < 1 || count > maximum) throw new IOException("Taille Tichy invalide");
        return count;
    }
    private static String text(DataInputStream input) throws IOException {
        int size = input.readInt();
        if (size < 0 || size > 100000) throw new IOException("Champ Tichy invalide");
        byte[] bytes = input.readNBytes(size);
        if (bytes.length != size) throw new EOFException("Champ Tichy tronqué");
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
