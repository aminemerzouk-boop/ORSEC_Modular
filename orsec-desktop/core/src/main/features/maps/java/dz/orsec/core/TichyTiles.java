package dz.orsec.core;

import javafx.application.Platform;
import javafx.scene.image.Image;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small, bounded XYZ tile cache. Only visible tiles are requested; no bulk/offline downloading. */
final class TichyTiles implements AutoCloseable {
    enum Base {
        PLAN("Plan", "orsec.map.planUrl", "https://tile.openstreetmap.org/{z}/{x}/{y}.png"),
        SATELLITE("Satellite", "orsec.map.satelliteUrl",
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}");
        final String title, property, defaultUrl;
        Base(String title, String property, String defaultUrl) {
            this.title = title; this.property = property; this.defaultUrl = defaultUrl;
        }
        String template() { return System.getProperty(property, defaultUrl); }
        String url(int zoom, int x, int y) {
            return template().replace("{z}", Integer.toString(zoom))
                .replace("{x}", Integer.toString(x)).replace("{y}", Integer.toString(y));
        }
    }
    record Key(Base base, int zoom, int x, int y) {}
    static final class Tile {
        Image image;
        boolean loading, failed;
        long retryAt, expires;
        CompletableFuture<Download> task;
    }
    private record Download(Image image, boolean failed, long expires) {}
    private static final int MAX_ENTRIES = 160, MAX_PENDING = 8, MAX_BYTES = 2 * 1024 * 1024;
    private static final long DEFAULT_TTL = Duration.ofDays(7).toMillis();
    private static final Pattern MAX_AGE = Pattern.compile("(?:^|[,\\s])max-age=(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(4, runnable -> {
        Thread worker = new Thread(runnable, "orsec-tichy-tile"); worker.setDaemon(true); return worker;
    });
    private final Map<Key, Tile> cache = new LinkedHashMap<>(32, .75f, true);
    private final Path disk;
    private final Runnable changed;
    private int pending;
    private boolean closed;

    TichyTiles(Runnable changed) {
        this.changed = changed;
        disk = Path.of(System.getProperty("orsec.map.tileCache",
            Path.of(System.getProperty("user.home"), ".orsec-tichy-tiles").toString()));
    }

    /** FX thread only. Disk/network I/O and image decoding always run on daemon workers. */
    Tile get(Base base, int zoom, int x, int y, boolean online) {
        Key key = new Key(base, zoom, x, y);
        Tile tile = cache.computeIfAbsent(key, ignored -> new Tile());
        long now = System.currentTimeMillis();
        if (!closed && !tile.loading && (tile.image == null || online && tile.expires <= now)
                && now >= tile.retryAt && pending < MAX_PENDING) {
            tile.loading = true; pending++;
            tile.task = CompletableFuture.supplyAsync(() -> download(key, online), WORKERS);
            tile.task.whenComplete((download, exception) -> Platform.runLater(() -> {
                pending--;
                if (closed) return;
                tile.loading = false;
                tile.failed = exception != null || download == null || download.failed;
                if (download != null) {
                    if (download.image != null) tile.image = download.image;
                    tile.expires = download.expires;
                }
                // Backoff applies to errors, absent offline tiles, and zero-TTL responses too.
                tile.retryAt = System.currentTimeMillis() + 30000;
                trim(); changed.run();
            }));
        }
        trim(); return tile;
    }
    void retry() {
        for (Tile tile : cache.values()) if (tile.failed || tile.expires <= System.currentTimeMillis()) tile.retryAt = 0;
        changed.run();
    }
    private void trim() {
        Iterator<Tile> iterator = cache.values().iterator();
        while (cache.size() > MAX_ENTRIES && iterator.hasNext()) if (!iterator.next().loading) iterator.remove();
    }

    private Download download(Key key, boolean online) {
        if(key.base==Base.PLAN){
            byte[] local=offlineTile(key.zoom,key.x,key.y);
            if(local!=null)try{return new Download(decode(local),false,Long.MAX_VALUE);}catch(IOException ignored){}
        }
        Image cached = null;
        long expires = 0;
        HttpURLConnection connection = null;
        try {
            // Hash the whole provider template: overridden sources cannot reuse another provider's cache.
            String provider = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(key.base.template().getBytes(StandardCharsets.UTF_8))).substring(0, 16);
            Path file = disk.resolve(key.base.name().toLowerCase(Locale.ROOT)).resolve(provider)
                .resolve(Integer.toString(key.zoom)).resolve(Integer.toString(key.x)).resolve(key.y + ".tile");
            Path expiry = file.resolveSibling(file.getFileName() + ".expires");
            try {
                if (Files.isRegularFile(file) && Files.size(file) <= MAX_BYTES) {
                    cached = decode(Files.readAllBytes(file));
                    if (Files.isRegularFile(expiry)) expires = Long.parseLong(Files.readString(expiry).trim());
                }
            } catch (IOException | NumberFormatException ignored) { /* Broken cache → fetch, never crash the map. */ }
            if (cached != null && (!online || expires > System.currentTimeMillis())) return new Download(cached, false, expires);
            if (!online) return new Download(null, false, 0);
            URI uri = URI.create(key.base.url(key.zoom, key.x, key.y));
            if (!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) throw new IOException("Protocole de tuiles invalide");
            connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setConnectTimeout(4000); connection.setReadTimeout(5000);
            connection.setRequestProperty("User-Agent", "ORSEC-Tichy/1.0 (JavaFX; github.com/aminemerzouk-boop/ORSEC_Sprint4_JavaFX_7PC)");
            connection.setRequestProperty("Accept", "image/png,image/jpeg,image/*;q=0.8");
            if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
            String type = connection.getContentType();
            if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("image/")) throw new IOException("Tuile non image");
            byte[] bytes;
            try (InputStream input = connection.getInputStream()) { bytes = input.readNBytes(MAX_BYTES + 1); }
            if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("Taille de tuile invalide");
            Image image = decode(bytes); // Validate before writing to disk; a corrupt cache cannot poison future loads.
            String control = connection.getHeaderField("Cache-Control");
            long ttl = DEFAULT_TTL;
            Matcher matcher = MAX_AGE.matcher(control == null ? "" : control);
            if (matcher.find()) ttl = Math.min(Duration.ofDays(365).toMillis(), Long.parseLong(matcher.group(1)) * 1000);
            else if (connection.getExpiration() > 0) ttl = Math.max(0, connection.getExpiration() - System.currentTimeMillis());
            if (control != null && control.toLowerCase(Locale.ROOT).contains("no-cache")) ttl = 0;
            expires = System.currentTimeMillis() + ttl;
            // Honor no-store; no persistent caching against provider instructions.
            if (control == null || !control.toLowerCase(Locale.ROOT).contains("no-store")) {
                try { writeCache(file, expiry, bytes, expires); }
                catch (IOException ignored) { /* Read-only home directories are supported. */ }
            }
            return new Download(image, false, expires);
        } catch (IOException | IllegalArgumentException | java.security.NoSuchAlgorithmException exception) {
            return new Download(cached, true, expires);
        } finally { if (connection != null) connection.disconnect(); }
    }
    static byte[] offlineTile(int zoom,int x,int y){
        if(zoom<9||zoom>16)return null;
        int n=1<<zoom;
        for(String name:java.util.List.of("Tichy","Setif")){
            boolean t=name.equals("Tichy");
            if(zoom<(t?12:9)||zoom>(t?16:13))continue;
            int west=(int)(TichyData.worldX(t?5.079:4.728)*n),east=(int)(TichyData.worldX(t?5.246:6.027)*n);
            int north=(int)(TichyData.worldY(t?36.690:36.597)*n),south=(int)(TichyData.worldY(t?36.522:35.615)*n);
            if(x<west||x>east||y<north||y>south)continue;
            Path file=Path.of(System.getProperty("orsec.map.directory","maps"),name+"_Satellite.mbtiles").toAbsolutePath();
            if(!Files.isRegularFile(file))continue;
            try(var db=java.sql.DriverManager.getConnection("jdbc:sqlite:"+file.toUri()+"?mode=ro");
                var query=db.prepareStatement("SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=?")){
                query.setInt(1,zoom);query.setInt(2,x);query.setInt(3,n-1-y);
                try(var rows=query.executeQuery()){if(rows.next())return rows.getBytes(1);}
            }catch(java.sql.SQLException ignored){}
        }
        return null;
    }
    private static Image decode(byte[] bytes) throws IOException {
        Image image = new Image(new ByteArrayInputStream(bytes));
        if (image.isError() || image.getWidth() != 256 || image.getHeight() != 256) throw new IOException("Image XYZ invalide");
        return image;
    }
    private static void writeCache(Path file, Path expiry, byte[] bytes, long expires) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "tile-", ".tmp");
        try {
            Files.write(temp, bytes); Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(expiry, Long.toString(expires), StandardCharsets.US_ASCII);
        } finally { Files.deleteIfExists(temp); }
    }
    @Override public void close() {
        closed = true;
        for (Tile tile : cache.values()) if (tile.task != null) tile.task.cancel(true);
        cache.clear();
    }
}
