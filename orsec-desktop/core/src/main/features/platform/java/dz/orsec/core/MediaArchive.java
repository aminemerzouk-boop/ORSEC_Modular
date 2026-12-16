package dz.orsec.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.*;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.util.*;

/** Shared PC07 incident media store. Blobs and metadata stay outside operational record files. */
public final class MediaArchive {
    public static final int MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
    private static final String GENESIS = "GENESIS";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Type METADATA_LIST = new TypeToken<List<Metadata>>() { }.getType();

    public record Metadata(String id, String incidentId, String filename, String mediaType, String sha256,
                           long size, long uploadedAt, String uploadedByAccount, String uploadedByUsername,
                           String clientUploadId) { }
    public record AuditEvent(long sequence, long time, String actorAccount, String actor, String action,
                             String mediaId, String incidentId, String previousHash, String hash) { }

    private final Path directory;
    private final Path blobs;
    private final Path indexFile;
    private final Path auditFile;
    private final LinkedHashMap<String, Metadata> items = new LinkedHashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();
    private String lastAuditHash = GENESIS;

    public MediaArchive(Path directory) {
        this.directory = Objects.requireNonNull(directory, "directory");
        blobs = directory.resolve("blobs");
        indexFile = directory.resolve("metadata.json");
        auditFile = directory.resolve("media-audit.jsonl");
        try {
            Files.createDirectories(blobs);
            restrictDirectory(directory); restrictDirectory(blobs);
            loadIndex();
            loadAudit();
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("L’archive média PC07 est indisponible ou invalide.", e);
        }
    }

    public synchronized List<Metadata> list(String incidentId, State state, AccountSession actor) {
        requireReadableIncident(incidentId, state, actor);
        try { appendAudit(actor, "MEDIA_LIST", "", incidentId); }
        catch (IOException e) { throw new IllegalStateException("Impossible d’enregistrer la consultation de l’archive.", e); }
        return items.values().stream().filter(item -> item.incidentId().equals(incidentId))
            .sorted(Comparator.comparingLong(Metadata::uploadedAt).thenComparing(Metadata::id)).toList();
    }

    public synchronized Metadata listForId(String id) {
        Metadata metadata = items.get(id);
        if (metadata == null) throw new NoSuchElementException("Média introuvable.");
        return metadata;
    }

    public synchronized Metadata upload(String incidentId, String filename, String mediaType,
                                        String expectedSha256, String clientUploadId, byte[] content,
                                        State state, AccountSession actor) {
        Record incident = requireReadableIncident(incidentId, state, actor);
        if (!PermissionPolicy.canUploadMedia(actor, incident, state)) throw new SecurityException("Ajout de média non autorisé.");
        if (content == null || content.length == 0 || content.length > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("Une image doit faire entre 1 octet et 5 Mo.");
        }
        String cleanName = sanitizeFilename(filename);
        String detected = validateImage(content, mediaType);
        String actualHash = sha256(content);
        if (expectedSha256 == null || !MessageDigest.isEqual(actualHash.getBytes(StandardCharsets.US_ASCII),
            expectedSha256.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII))) {
            throw new IllegalArgumentException("L’empreinte du fichier transmis est invalide.");
        }
        if (clientUploadId == null || !clientUploadId.matches("[A-Fa-f0-9-]{36}")) throw new IllegalArgumentException("Identifiant de transfert média invalide.");
        Metadata previous = items.values().stream().filter(item -> clientUploadId.equals(item.clientUploadId())).findFirst().orElse(null);
        if (previous != null) {
            if (previous.uploadedByAccount().equals(actor.accountId()) && previous.incidentId().equals(incidentId)
                && previous.sha256().equals(actualHash)) return previous;
            throw new SecurityException("Identifiant de transfert déjà utilisé pour un autre contenu.");
        }
        String id = UUID.randomUUID().toString();
        Path target = blobs.resolve(id + extension(detected));
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.write(temp, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            restrict(temp);
            try { Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(temp, target); }
            Metadata metadata = new Metadata(id, incidentId, cleanName, detected, actualHash, content.length,
                System.currentTimeMillis(), actor.accountId(), actor.username(), clientUploadId);
            items.put(id, metadata);
            saveIndex();
            appendAudit(actor, "MEDIA_UPLOAD", metadata.id(), incidentId);
            return metadata;
        } catch (IOException | RuntimeException e) {
            items.remove(id);
            try { Files.deleteIfExists(temp); Files.deleteIfExists(target); saveIndex(); }
            catch (Exception ignored) { }
            if (e instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("Impossible d’enregistrer le média et sa métadonnée.", e);
        }
    }

    public synchronized byte[] read(String id, State state, AccountSession actor) {
        Metadata metadata = items.get(id);
        if (metadata == null) throw new NoSuchElementException("Média introuvable.");
        requireReadableIncident(metadata.incidentId(), state, actor);
        Path file = blobs.resolve(metadata.id() + extension(metadata.mediaType()));
        try {
            if (!Files.isRegularFile(file) || Files.size(file) != metadata.size()) throw new IOException("Média incomplet.");
            byte[] data = Files.readAllBytes(file);
            if (!sha256(data).equals(metadata.sha256())) throw new IOException("Empreinte du média invalide.");
            appendAudit(actor, "MEDIA_READ", metadata.id(), metadata.incidentId());
            return data;
        } catch (IOException e) {
            throw new IllegalStateException("Le fichier média est indisponible ou altéré.", e);
        }
    }

    public synchronized List<AuditEvent> audit(AccountSession actor) {
        if (actor == null || !ModuleCatalog.hasModule(actor, "M13")
            || !Set.of(SecurityProfile.ADMINISTRATEUR, SecurityProfile.DIRECTEUR,
            SecurityProfile.AUDITEUR).contains(actor.profile())) throw new SecurityException("Consultation de l’audit média non autorisée.");
        return List.copyOf(audit.subList(Math.max(0, audit.size() - 10_000), audit.size()));
    }

    private Record requireReadableIncident(String incidentId, State state, AccountSession actor) {
        if (incidentId == null || !incidentId.matches("[A-Za-z0-9_-]{1,80}")) throw new IllegalArgumentException("Référence d’incident invalide.");
        Record incident = state == null ? null : state.get(incidentId);
        if (incident == null || !Set.of("REPORT", "EVENT").contains(incident.kind)
            || !PermissionPolicy.canRead(actor, incident)) throw new SecurityException("Consultation de cet incident non autorisée.");
        return incident;
    }

    private static boolean imageWriteProfile(AccountSession actor) {
        return actor != null && (actor.profile() == SecurityProfile.RESPONSABLE_CRISE
            || actor.profile() == SecurityProfile.OPERATEUR || actor.profile() == SecurityProfile.COORDINATEUR);
    }

    private static String sanitizeFilename(String name) {
        String value = Objects.toString(name, "image.jpg").trim().replaceAll("[\\p{Cntrl}]", "_")
            .replaceAll("[/\\\\]+", "_").replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        value = value.replaceAll("\\s+", " ");
        if (value.isBlank() || value.length() > 120) throw new IllegalArgumentException("Nom de fichier invalide.");
        return value;
    }

    private static String validateImage(byte[] content, String claimedType) {
        if (claimedType == null || !Set.of("image/jpeg", "image/png").contains(claimedType.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Seules les images JPEG et PNG sont admises.");
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            if (input == null) throw new IOException("Image invalide.");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Format d’image non pris en charge.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (width < 1 || height < 1 || width > 8000 || height > 8000 || (long) width * height > 40_000_000L) {
                    throw new IOException("Dimensions d’image supérieures aux limites autorisées.");
                }
                String expected = format.equals("jpg") || format.equals("jpeg") ? "image/jpeg" : format.equals("png") ? "image/png" : "";
                if (expected.isBlank() || !expected.equalsIgnoreCase(claimedType)) throw new IOException("Le contenu ne correspond pas au type d’image déclaré.");
                return expected;
            } finally { reader.dispose(); }
        } catch (IOException e) {
            throw new IllegalArgumentException("Image illisible ou non autorisée: " + e.getMessage(), e);
        }
    }

    private static String extension(String mediaType) {
        return "image/png".equalsIgnoreCase(mediaType) ? ".png" : ".jpg";
    }

    private static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception e) { throw new IllegalStateException("SHA-256 indisponible", e); }
    }

    private synchronized void loadIndex() throws IOException {
        items.clear();
        if (!Files.exists(indexFile)) return;
        List<Metadata> rows = GSON.fromJson(Files.readString(indexFile, StandardCharsets.UTF_8), METADATA_LIST);
        if (rows == null) throw new IOException("Index de médias invalide.");
        for (Metadata metadata : rows) {
            if (metadata == null || metadata.id() == null || !metadata.id().matches("[A-Fa-f0-9-]{36}")
                || metadata.incidentId() == null || !metadata.incidentId().matches("[A-Za-z0-9_-]{1,80}")
                || !Set.of("image/jpeg", "image/png").contains(metadata.mediaType())
                || metadata.sha256() == null || !metadata.sha256().matches("[a-f0-9]{64}")
                || metadata.size() < 1 || metadata.size() > MAX_UPLOAD_BYTES) throw new IOException("Métadonnée de média invalide.");
            if (!Files.isRegularFile(blobs.resolve(metadata.id() + extension(metadata.mediaType())))) throw new IOException("Fichier média absent pour " + metadata.id());
            if (items.putIfAbsent(metadata.id(), metadata) != null) throw new IOException("Identifiant de média dupliqué.");
        }
    }

    private synchronized void saveIndex() throws IOException {
        Files.createDirectories(directory);
        Path temp = indexFile.resolveSibling(indexFile.getFileName() + ".tmp");
        Files.writeString(temp, GSON.toJson(items.values()), StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        restrict(temp);
        try { Files.move(temp, indexFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException ignored) { Files.move(temp, indexFile, StandardCopyOption.REPLACE_EXISTING); }
        restrict(indexFile);
    }

    private synchronized void loadAudit() throws IOException {
        audit.clear(); lastAuditHash = GENESIS;
        if (!Files.exists(auditFile)) return;
        long sequence = 0;
        for (String line : Files.readAllLines(auditFile, StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            AuditEvent event = GSON.fromJson(line, AuditEvent.class);
            if (event == null || event.sequence() != sequence || !event.previousHash().equals(lastAuditHash)
                || !event.hash().equals(hash(event.sequence(), event.time(), event.actorAccount(), event.actor(),
                    event.action(), event.mediaId(), event.incidentId(), event.previousHash()))) {
                throw new IOException("Chaîne d’audit média invalide.");
            }
            audit.add(event); lastAuditHash = event.hash(); sequence++;
        }
    }

    private synchronized void appendAudit(AccountSession actor, String action, String mediaId, String incidentId) throws IOException {
        long sequence = audit.size(), time = System.currentTimeMillis();
        AuditEvent event = new AuditEvent(sequence, time, actor.accountId(), actor.username(), action, mediaId,
            incidentId, lastAuditHash, hash(sequence, time, actor.accountId(), actor.username(), action, mediaId, incidentId, lastAuditHash));
        Files.writeString(auditFile, GSON.toJson(event) + System.lineSeparator(), StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE);
        restrict(auditFile);
        audit.add(event); lastAuditHash = event.hash();
    }

    private static String hash(long sequence, long time, String actorId, String actor, String action,
                               String mediaId, String incidentId, String previous) {
        String[] values = {Long.toString(sequence), Long.toString(time), actorId, actor, action, mediaId, incidentId, previous};
        StringBuilder value = new StringBuilder();
        for (String part : values) { String safe = Objects.toString(part, ""); value.append(safe.length()).append(':').append(safe); }
        return Domain.digest(value.toString());
    }

    private static void restrict(Path path) {
        try { Files.setPosixFilePermissions(path, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* Windows ACLs inherit from the private user profile. */ }
    }

    private static void restrictDirectory(Path path) {
        try { Files.setPosixFilePermissions(path, EnumSet.of(PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* Windows ACLs inherit from the private user profile. */ }
    }
}
