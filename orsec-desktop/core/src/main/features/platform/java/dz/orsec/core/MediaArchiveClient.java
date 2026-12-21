package dz.orsec.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dz.orsec.core.Domain.State;

import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Flow;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Per-account multi-image gallery cache and durable offline upload queue. */
public final class MediaArchiveClient {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Type METADATA_LIST = new TypeToken<List<MediaArchive.Metadata>>() { }.getType();
    private static final int MAX_SOURCE_BYTES = 15 * 1024 * 1024;

    private final Path root;
    private final Path pendingDirectory;
    private final Path metadataDirectory;
    private final Path fileCache;
    private final String host;
    private final int port;
    private final String moduleCode;
    private volatile String token;
    private final HttpClient http;
    private final Runnable authenticationFailure;
    private final Map<String, RetryState> transferRetries = new ConcurrentHashMap<>();
    private volatile boolean sessionActive = true;

    private record RetryState(int failures, long retryAfter, String message) { }
    public record TransferSummary(int transferred, int pending, String detail) { }

    public MediaArchiveClient(Path accountDirectory, String host, int port, String fingerprint, String token) throws IOException {
        this(accountDirectory, host, port, fingerprint, token, ModuleCatalog.PUBLIC_INFORMATION, () -> { });
    }

    public MediaArchiveClient(Path accountDirectory, String host, int port, String fingerprint, String token,
                              Runnable authenticationFailure) throws IOException {
        this(accountDirectory, host, port, fingerprint, token, ModuleCatalog.PUBLIC_INFORMATION, authenticationFailure);
    }

    public MediaArchiveClient(Path accountDirectory, String host, int port, String fingerprint, String token,
                              String moduleCode, Runnable authenticationFailure) throws IOException {
        root = accountDirectory.resolve("media");
        pendingDirectory = root.resolve("pending");
        metadataDirectory = root.resolve("metadata");
        fileCache = root.resolve("files");
        Files.createDirectories(pendingDirectory);
        Files.createDirectories(metadataDirectory);
        Files.createDirectories(fileCache);
        restrict(root); restrict(pendingDirectory); restrict(metadataDirectory); restrict(fileCache);
        this.host = TlsPinStore.normalizeHost(host);
        this.port = port;
        this.moduleCode = ModuleCatalog.require(moduleCode).code();
        this.token = Objects.requireNonNull(token, "authenticated token");
        this.authenticationFailure = Objects.requireNonNull(authenticationFailure, "authenticationFailure");
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .sslContext(TlsSupport.pinnedClientContext(fingerprint))
            .sslParameters(TlsSupport.pinnedClientParameters())
            .followRedirects(HttpClient.Redirect.NEVER).version(HttpClient.Version.HTTP_1_1).build();
    }

    public MediaArchive.Metadata queueImage(String incidentId, Path source) throws IOException {
        return queueImage(incidentId, source, ignored -> { });
    }

    public MediaArchive.Metadata queueImage(String incidentId, Path source, Consumer<String> progress) throws IOException {
        Consumer<String> report = progress == null ? ignored -> { } : progress;
        if (!sessionActive) throw new IOException("Session PC07 fermée ou expirée; aucune nouvelle photo ne peut être mise en file.");
        if (incidentId == null || !incidentId.matches("[A-Za-z0-9_-]{1,80}")) throw new IOException("Référence d’incident invalide.");
        if (source == null || !Files.isRegularFile(source) || Files.size(source) < 1 || Files.size(source) > MAX_SOURCE_BYTES) {
            throw new IOException("Choisissez une image existante de 1 octet à 15 Mo.");
        }
        String name = sanitizeFilename(source.getFileName().toString());
        reportProgress(report, "Contrôle du format et des dimensions…");
        BufferedImage decoded = decode(source);
        reportProgress(report, "Réduction et compression locale…");
        BufferedImage resized = resize(decoded, 2048);
        byte[] bytes = encodeJpeg(resized);
        if (bytes.length > MediaArchive.MAX_UPLOAD_BYTES) bytes = encodeSmaller(resized);
        if (bytes.length > MediaArchive.MAX_UPLOAD_BYTES) throw new IOException("L’image compressée reste supérieure à 5 Mo.");
        reportProgress(report, "Enregistrement sécurisé dans la file locale…");
        String id = UUID.randomUUID().toString();
        String digest = sha256(bytes);
        long now = System.currentTimeMillis();
        MediaArchive.Metadata metadata = new MediaArchive.Metadata("LOCAL-" + id, incidentId, name,
            "image/jpeg", digest, bytes.length, now, "", "", id);
        Path localImage = fileCache.resolve(metadata.id() + ".jpg");
        Path imageTemp = fileCache.resolve(metadata.id() + ".jpg.tmp");
        Path metadataTemp = pendingDirectory.resolve(id + ".json.tmp");
        Files.write(imageTemp, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        Files.writeString(metadataTemp, GSON.toJson(metadata), StandardCharsets.UTF_8,
            StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        restrict(imageTemp); restrict(metadataTemp);
        atomicMove(imageTemp, localImage);
        try { atomicMove(metadataTemp, pendingDirectory.resolve(id + ".json")); }
        catch (IOException error) { Files.deleteIfExists(localImage); throw error; }
        reportProgress(report, "Photo ajoutée à la file locale.");
        return metadata;
    }

    private static void reportProgress(Consumer<String> progress, String message) {
        try { progress.accept(message); }
        catch (RuntimeException ignored) { /* Progress reporting must never cancel an upload. */ }
    }

    public List<MediaArchive.Metadata> pending(String incidentId) {
        return loadPending().stream().filter(item -> item.incidentId().equals(incidentId))
            .sorted(Comparator.comparingLong(MediaArchive.Metadata::uploadedAt)).toList();
    }

    public int pendingCount() { return loadPending().size(); }

    /** Stops all authenticated network activity and local queue writes for this session. */
    public void logout() {
        sessionActive = false;
        token = "";
    }

    private void rejectAuthentication() {
        if (!sessionActive) return;
        logout();
        try { authenticationFailure.run(); } catch (RuntimeException ignored) { }
    }

    /** Uploads only after the associated operational record has reached PC07. */
    public int flush(State serverState) {
        return flush(serverState, () -> true);
    }

    public int flush(State serverState, BooleanSupplier continueTransfer) {
        return flushDetailed(serverState, continueTransfer, false, ignored -> { }).transferred();
    }

    /** Manual retry bypasses the auto-retry backoff and reports transfer progress and failures. */
    public TransferSummary flushDetailed(State serverState, BooleanSupplier continueTransfer,
                                         boolean manualRetry, Consumer<String> progress) {
        Objects.requireNonNull(continueTransfer, "continueTransfer");
        Consumer<String> report = progress == null ? ignored -> { } : progress;
        List<MediaArchive.Metadata> queued = loadPending();
        if (queued.isEmpty()) return new TransferSummary(0, 0, "Aucune photo en attente.");
        if (AppPaths.presentation()) {
            return new TransferSummary(0, queued.size(),
                "Mode présentation · transfert simulé uniquement, aucune photo envoyée à PC07.");
        }
        if (!sessionActive || !continueTransfer.getAsBoolean()) {
            return new TransferSummary(0, queued.size(), "Session fermée ou transfert suspendu; les fichiers locaux sont conservés.");
        }
        int transferred = 0;
        List<String> issues = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (int index = 0; index < queued.size(); index++) {
            if (!sessionActive || !continueTransfer.getAsBoolean()) break;
            MediaArchive.Metadata local = queued.get(index);
            String opId = local.clientUploadId();
            RetryState retry = transferRetries.get(opId);
            if (!manualRetry && retry != null && retry.retryAfter() > now) {
                issues.add(retry.message() + " · nouvel essai automatique après "
                    + Math.max(1, (retry.retryAfter() - now + 999) / 1000) + " s");
                continue;
            }
            if (serverState == null || serverState.get(local.incidentId()) == null) {
                issues.add(local.filename() + " : l’incident n’est pas encore confirmé sur PC07.");
                continue;
            }
            Path image = localImagePath(local);
            Path metadata = pendingDirectory.resolve(opId + ".json");
            if (!Files.isRegularFile(image) || !Files.isRegularFile(metadata)) {
                issues.add(local.filename() + " : fichier de la file locale introuvable.");
                recordTransferFailure(opId, local.filename() + " : fichier local introuvable.");
                continue;
            }
            int photoNumber = index + 1;
            try {
                long fileLength = Files.size(image);
                reportProgress(report, "Envoi photo " + photoNumber + "/" + queued.size() + " · " + local.filename() + " · 0%");
                HttpRequest.BodyPublisher body = progressPublisher(image, (sent, total) -> {
                    int percent = total <= 0 ? 100 : (int) Math.min(100, sent * 100 / total);
                    reportProgress(report, "Envoi photo " + photoNumber + "/" + queued.size() + " · " + local.filename() + " · " + percent + "%");
                });
                if (body.contentLength() != fileLength) throw new IOException("Taille de fichier instable pendant le transfert.");
                HttpRequest request = HttpRequest.newBuilder(uri("/api/media/upload"))
                    .timeout(Duration.ofSeconds(30)).header("Authorization", "Bearer " + token)
                    .header("X-ORSEC-MODULE", moduleCode)
                    .header("X-ORSEC-INCIDENT", local.incidentId())
                    .header("X-ORSEC-FILENAME", URLEncoder.encode(local.filename(), StandardCharsets.UTF_8))
                    .header("X-ORSEC-SHA256", local.sha256())
                    .header("X-ORSEC-MEDIA-OPID", opId)
                    .header("Content-Type", local.mediaType())
                    .POST(body).build();
                HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() == 401) {
                    rejectAuthentication();
                    issues.add("Session PC07 expirée; reconnectez-vous. Les photos locales restent conservées.");
                    break;
                }
                if (response.statusCode() != 201) {
                    String failure = local.filename() + " : " + responseError(response);
                    issues.add(failure);
                    recordTransferFailure(opId, failure);
                    continue;
                }
                MediaArchive.Metadata saved = GSON.fromJson(new String(response.body(), StandardCharsets.UTF_8), MediaArchive.Metadata.class);
                if (saved == null || !Objects.equals(saved.clientUploadId(), opId)
                    || !Objects.equals(saved.sha256(), local.sha256())) {
                    String failure = local.filename() + " : réponse PC07 invalide; le fichier reste en attente.";
                    issues.add(failure);
                    recordTransferFailure(opId, failure);
                    continue;
                }
                appendCache(saved);
                Path retainedLocalImage = fileCache.resolve(local.id() + ".jpg");
                if (!image.equals(retainedLocalImage) && Files.isRegularFile(image)) {
                    Path retainedTemp = retainedLocalImage.resolveSibling(retainedLocalImage.getFileName() + ".tmp");
                    try {
                        Files.copy(image, retainedTemp, StandardCopyOption.REPLACE_EXISTING);
                        restrict(retainedTemp);
                        atomicMove(retainedTemp, retainedLocalImage);
                        restrict(retainedLocalImage);
                        Files.deleteIfExists(image);
                    } catch (IOException ignored) {
                        Files.deleteIfExists(retainedTemp);
                        // Keep a legacy queue file if it could not be promoted to the stable local cache.
                    }
                }
                Files.deleteIfExists(metadata);
                transferRetries.remove(opId);
                transferred++;
                reportProgress(report, "PC07 a confirmé " + local.filename() + " · archive partagée.");
            } catch (Exception error) {
                String failure = local.filename() + " : " + errorText(error);
                issues.add(failure);
                recordTransferFailure(opId, failure);
            }
        }
        int pending = pendingCount();
        String detail;
        if (pending == 0) detail = transferred + " photo(s) confirmée(s) par PC07 dans l’archive partagée.";
        else if (issues.isEmpty()) detail = pending + " photo(s) en attente; le transfert n’a pas été lancé.";
        else detail = pending + " photo(s) en attente · " + issues.get(0)
            + (issues.size() > 1 ? " · +" + (issues.size() - 1) + " autre(s) problème(s)" : "");
        return new TransferSummary(transferred, pending, detail);
    }

    private void recordTransferFailure(String uploadId, String message) {
        RetryState previous = transferRetries.get(uploadId);
        int failures = previous == null ? 1 : previous.failures() + 1;
        long delay = Math.min(Duration.ofMinutes(5).toMillis(), 5_000L << Math.min(failures - 1, 5));
        transferRetries.put(uploadId, new RetryState(failures, System.currentTimeMillis() + delay, message));
    }

    private static String errorText(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) current = current.getCause();
        String value = Objects.toString(current.getMessage(), current.getClass().getSimpleName());
        return value.length() > 180 ? value.substring(0, 180) : value;
    }

    private static HttpRequest.BodyPublisher progressPublisher(Path file, BiConsumer<Long, Long> progress) throws IOException {
        HttpRequest.BodyPublisher source = HttpRequest.BodyPublishers.ofFile(file);
        long length = source.contentLength();
        return new HttpRequest.BodyPublisher() {
            @Override public long contentLength() { return source.contentLength(); }
            @Override public void subscribe(Flow.Subscriber<? super ByteBuffer> downstream) {
                source.subscribe(new Flow.Subscriber<>() {
                    private long sent;
                    private int lastPercent = -1;
                    @Override public void onSubscribe(Flow.Subscription subscription) { downstream.onSubscribe(subscription); }
                    @Override public void onNext(ByteBuffer item) {
                        int count = item.remaining();
                        downstream.onNext(item);
                        sent += count;
                        int percent = length <= 0 ? 100 : (int) Math.min(100, sent * 100 / length);
                        if (percent == 100 || percent >= lastPercent + 5) {
                            lastPercent = percent;
                            try { progress.accept(sent, length); } catch (RuntimeException ignored) { }
                        }
                    }
                    @Override public void onError(Throwable error) { downstream.onError(error); }
                    @Override public void onComplete() { downstream.onComplete(); }
                });
            }
        };
    }

    /** Returns cached/shared metadata and queued photos without making a network request. */
    public List<MediaArchive.Metadata> listLocal(String incidentId) throws IOException {
        if (incidentId == null || !incidentId.matches("[A-Za-z0-9_-]{1,80}")) {
            throw new IOException("Référence d’incident invalide.");
        }
        return combineRows(loadCache(incidentId), pending(incidentId));
    }

    /** Returns the shared gallery plus not-yet-transferred local photos. */
    public List<MediaArchive.Metadata> list(String incidentId) throws IOException {
        if (AppPaths.presentation()) return listLocal(incidentId);
        String encoded = URLEncoder.encode(incidentId, StandardCharsets.UTF_8);
        List<MediaArchive.Metadata> rows;
        if (!sessionActive) rows = loadCache(incidentId);
        else try {
            HttpRequest request = HttpRequest.newBuilder(uri("/api/media?incident=" + encoded))
                .timeout(Duration.ofSeconds(8)).header("Authorization", "Bearer " + token)
                .header("X-ORSEC-MODULE", moduleCode).GET().build();
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 401) rejectAuthentication();
            if (response.statusCode() != 200) throw new IOException(responseError(response));
            rows = GSON.fromJson(new String(response.body(), StandardCharsets.UTF_8), METADATA_LIST);
            if (rows == null) rows = List.of();
            saveCache(incidentId, rows);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            rows = loadCache(incidentId);
        } catch (IOException e) {
            rows = loadCache(incidentId);
        }
        return combineRows(rows, pending(incidentId));
    }

    private static List<MediaArchive.Metadata> combineRows(Collection<MediaArchive.Metadata> shared,
                                                            Collection<MediaArchive.Metadata> local) {
        LinkedHashMap<String, MediaArchive.Metadata> combined = new LinkedHashMap<>();
        if (shared != null) shared.stream().filter(Objects::nonNull).forEach(item -> combined.put(mediaKey(item), item));
        if (local != null) local.stream().filter(Objects::nonNull).forEach(item -> combined.putIfAbsent(mediaKey(item), item));
        return combined.values().stream().sorted(Comparator.comparingLong(MediaArchive.Metadata::uploadedAt)).toList();
    }

    private static String mediaKey(MediaArchive.Metadata metadata) {
        String uploadId = Objects.toString(metadata.clientUploadId(), "");
        return uploadId.isBlank() ? "id:" + metadata.id() : "upload:" + uploadId;
    }

    /** Download is integrity-checked; previously cached images remain viewable offline. */
    public Path download(MediaArchive.Metadata metadata) throws IOException {
        String extension = "image/png".equals(metadata.mediaType()) ? ".png" : ".jpg";
        Path cached = fileCache.resolve(metadata.id() + extension);
        if (Files.isRegularFile(cached) && sha256(Files.readAllBytes(cached)).equals(metadata.sha256())) return cached;
        String uploadId = Objects.toString(metadata.clientUploadId(), "");
        if (!uploadId.isBlank()) {
            Path retainedUpload = fileCache.resolve("LOCAL-" + uploadId + ".jpg");
            if (Files.isRegularFile(retainedUpload)
                && sha256(Files.readAllBytes(retainedUpload)).equals(metadata.sha256())) return retainedUpload;
        }
        if (!uploadId.isBlank()) {
            Path legacyQueued = pendingDirectory.resolve(uploadId + ".jpg");
            if (Files.isRegularFile(legacyQueued)) {
                if (!sha256(Files.readAllBytes(legacyQueued)).equals(metadata.sha256())) {
                    throw new IOException("L’empreinte de la copie locale ne correspond pas à ses métadonnées.");
                }
                return legacyQueued;
            }
        }
        if (metadata.id().startsWith("LOCAL-")) throw new IOException("Photo locale en attente introuvable.");
        if (AppPaths.presentation()) {
            throw new IOException("Mode présentation : seules les photos locales/en cache sont consultables; aucune lecture PC07 n’est faite.");
        }
        if (!sessionActive) throw new IOException("Session PC07 fermée ou expirée; seules les photos déjà en cache restent consultables.");
        HttpRequest request = HttpRequest.newBuilder(uri("/api/media/" + metadata.id()))
            .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + token)
            .header("X-ORSEC-MODULE", moduleCode).GET().build();
        try {
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 401) rejectAuthentication();
            if (response.statusCode() != 200) throw new IOException(responseError(response));
            byte[] bytes = response.body();
            if (bytes.length != metadata.size() || !sha256(bytes).equals(metadata.sha256())) throw new IOException("L’empreinte de la photo téléchargée ne correspond pas.");
            atomicWrite(cached, bytes);
            return cached;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Téléchargement interrompu.", e);
        }
    }

    private Path localImagePath(MediaArchive.Metadata metadata) {
        Path retained = fileCache.resolve(metadata.id() + ".jpg");
        if (Files.isRegularFile(retained)) return retained;
        return pendingDirectory.resolve(Objects.toString(metadata.clientUploadId(), "") + ".jpg");
    }

    private List<MediaArchive.Metadata> loadPending() {
        try (var paths = Files.list(pendingDirectory)) {
            return paths.filter(path -> path.getFileName().toString().endsWith(".json"))
                .map(path -> {
                    try { return GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), MediaArchive.Metadata.class); }
                    catch (Exception ignored) { return null; }
                }).filter(Objects::nonNull).toList();
        } catch (IOException e) { return List.of(); }
    }

    private void appendCache(MediaArchive.Metadata metadata) throws IOException {
        List<MediaArchive.Metadata> rows = loadCache(metadata.incidentId());
        LinkedHashMap<String, MediaArchive.Metadata> merged = new LinkedHashMap<>();
        rows.forEach(item -> merged.put(mediaKey(item), item));
        merged.put(mediaKey(metadata), metadata);
        saveCache(metadata.incidentId(), merged.values());
    }

    private List<MediaArchive.Metadata> loadCache(String incidentId) {
        Path cache = metadataDirectory.resolve(Domain.digest(incidentId) + ".json");
        if (!Files.isRegularFile(cache)) return List.of();
        try {
            List<MediaArchive.Metadata> rows = GSON.fromJson(Files.readString(cache, StandardCharsets.UTF_8), METADATA_LIST);
            return rows == null ? List.of() : rows;
        } catch (Exception ignored) { return List.of(); }
    }

    private void saveCache(String incidentId, Collection<MediaArchive.Metadata> rows) throws IOException {
        Path cache = metadataDirectory.resolve(Domain.digest(incidentId) + ".json");
        atomicWrite(cache, GSON.toJson(rows).getBytes(StandardCharsets.UTF_8));
    }

    private URI uri(String path) throws IOException {
        String uriHost = host.contains(":") ? "[" + host + "]" : host;
        return URI.create("https://" + uriHost + ":" + port + path);
    }

    private static String responseError(HttpResponse<byte[]> response) {
        try {
            var value = GSON.fromJson(new String(response.body(), StandardCharsets.UTF_8), Map.class);
            return "PC07 HTTP " + response.statusCode() + (value == null ? "" : " · " + value.get("detail"));
        } catch (RuntimeException e) { return "PC07 HTTP " + response.statusCode(); }
    }

    private static BufferedImage decode(Path source) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(source.toFile())) {
            if (input == null) throw new IOException("Format d’image illisible.");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Format d’image non pris en charge.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!Set.of("jpg", "jpeg", "png").contains(format) || width < 1 || height < 1
                    || width > 12_000 || height > 12_000 || (long) width * height > 40_000_000L) {
                    throw new IOException("Choisissez un JPEG/PNG inférieur à 40 mégapixels.");
                }
                int sample = Math.max(1, (int) Math.ceil(Math.max(width, height) / 2048.0));
                ImageReadParam parameters = reader.getDefaultReadParam();
                parameters.setSourceSubsampling(Math.min(sample, width), Math.min(sample, height), 0, 0);
                BufferedImage image = reader.read(0, parameters);
                if (image == null) throw new IOException("Image vide.");
                return image;
            } finally { reader.dispose(); }
        }
    }

    private static BufferedImage resize(BufferedImage source, int maxDimension) {
        double scale = Math.min(1.0, (double) maxDimension / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();
        return result;
    }

    private static byte[] encodeJpeg(BufferedImage image) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) throw new IOException("Encodeur JPEG indisponible.");
        ImageWriter writer = writers.next();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(output)) {
            writer.setOutput(stream);
            ImageWriteParam params = writer.getDefaultWriteParam();
            if (params.canWriteCompressed()) { params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT); params.setCompressionQuality(0.82f); }
            writer.write(null, new IIOImage(image, null, null), params);
        } finally { writer.dispose(); }
        return output.toByteArray();
    }

    private static byte[] encodeSmaller(BufferedImage image) throws IOException {
        BufferedImage current = image;
        for (int attempt = 0; attempt < 4; attempt++) {
            double scale = 0.82;
            int width = Math.max(1, (int) (current.getWidth() * scale));
            int height = Math.max(1, (int) (current.getHeight() * scale));
            BufferedImage smaller = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = smaller.createGraphics();
            graphics.setColor(Color.WHITE); graphics.fillRect(0, 0, width, height);
            graphics.drawImage(current, 0, 0, width, height, null); graphics.dispose();
            current = smaller;
            byte[] encoded = encodeJpeg(current);
            if (encoded.length <= MediaArchive.MAX_UPLOAD_BYTES) return encoded;
        }
        return encodeJpeg(current);
    }

    private static String sanitizeFilename(String filename) {
        String value = Objects.toString(filename, "photo.jpg").replaceAll("[\\p{Cntrl}]", "_")
            .replaceAll("[/\\\\]+", "_").replaceAll("[^\\p{L}\\p{N}._ -]", "_").trim();
        if (value.isBlank()) return "photo.jpg";
        return value.length() > 120 ? value.substring(value.length() - 120) : value;
    }

    private static String sha256(byte[] data) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (Exception e) { throw new IllegalStateException("SHA-256 indisponible", e); }
    }

    private static void atomicWrite(Path target, byte[] bytes) throws IOException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(temp, bytes, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        restrict(temp);
        atomicMove(temp, target);
        restrict(target);
    }

    private static void atomicMove(Path from, Path to) throws IOException {
        try { Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException ignored) { Files.move(from, to, StandardCopyOption.REPLACE_EXISTING); }
    }

    private static void restrict(Path path) {
        try {
            Set<PosixFilePermission> permissions = Files.isDirectory(path)
                ? EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)
                : EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(path, permissions);
        } catch (UnsupportedOperationException | IOException ignored) {
            // On Windows these files inherit the current user's protected profile ACL.
        }
    }
}
