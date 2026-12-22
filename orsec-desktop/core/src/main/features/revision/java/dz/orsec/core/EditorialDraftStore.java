package dz.orsec.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;

/**
 * Account-scoped, unencrypted local recovery for the SG's editorial section drafts.
 * This store is deliberately separate from authoritative plan persistence: only an explicit
 * ClientService operation writes editorial text into a plan or its offline sync queue.
 */
final class EditorialDraftStore {
    static final int MAX_CONTENT_CHARS = 200_000;
    private static final long MAX_FILE_BYTES = 1_500_000;
    private static final String SCHEMA_VERSION = "1";

    record Draft(int baseVersion, long savedAtEpochMillis, String content) { }

    private final Path root;

    EditorialDraftStore(Path root) {
        this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
    }

    Optional<Draft> load(String ownerKey, String planId, String module) throws IOException {
        Path file = file(ownerKey, planId, module);
        verifyDirectories(file);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Le brouillon local n’est pas un fichier régulier.");
        }
        if (Files.size(file) > MAX_FILE_BYTES) throw new IOException("Le brouillon local dépasse la taille autorisée.");

        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            try {
                values.load(input);
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Le contenu du brouillon local est invalide.", malformed);
            }
        }
        if (!SCHEMA_VERSION.equals(values.getProperty("schemaVersion"))
            || !planId.equals(values.getProperty("planId"))
            || !module.equals(values.getProperty("module"))) {
            throw new IOException("Le brouillon local ne correspond pas à cette section.");
        }
        try {
            int baseVersion = Integer.parseInt(values.getProperty("baseVersion", "-1"));
            long savedAt = Long.parseLong(values.getProperty("savedAtEpochMillis", "-1"));
            String content = values.getProperty("content");
            if (baseVersion < 0 || savedAt < 0 || content == null || content.length() > MAX_CONTENT_CHARS) {
                throw new IOException("Le brouillon local est incomplet ou invalide.");
            }
            return Optional.of(new Draft(baseVersion, savedAt, content));
        } catch (NumberFormatException error) {
            throw new IOException("Les métadonnées du brouillon local sont invalides.", error);
        }
    }

    void save(String ownerKey, String planId, String module, int baseVersion, String content) throws IOException {
        Objects.requireNonNull(content, "content");
        if (baseVersion < 0) throw new IllegalArgumentException("Version de base invalide.");
        if (content.length() > MAX_CONTENT_CHARS) throw new IllegalArgumentException("Le texte dépasse la taille autorisée.");
        Path file = file(ownerKey, planId, module);
        verifyDirectories(file);
        if (Files.isSymbolicLink(file)) throw new IOException("Le chemin du brouillon local n’est pas sûr.");
        Path directory = file.getParent();
        Files.createDirectories(directory);
        verifyDirectories(file);
        restrictDirectory(root);
        restrictDirectory(directory.getParent());
        restrictDirectory(directory);

        Properties values = new Properties();
        values.setProperty("schemaVersion", SCHEMA_VERSION);
        values.setProperty("planId", planId);
        values.setProperty("module", module);
        values.setProperty("baseVersion", Integer.toString(baseVersion));
        values.setProperty("savedAtEpochMillis", Long.toString(System.currentTimeMillis()));
        values.setProperty("content", content);

        Path temporary = Files.createTempFile(directory, ".editorial-draft-", ".tmp");
        try {
            restrictFile(temporary);
            try (OutputStream output = Files.newOutputStream(temporary)) {
                values.store(output, "ORSEC local editorial draft; not submitted to the shared plan");
            }
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            restrictFile(file);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    void clear(String ownerKey, String planId, String module) throws IOException {
        Path file = file(ownerKey, planId, module);
        verifyDirectories(file);
        if (Files.isSymbolicLink(file)) throw new IOException("Le chemin du brouillon local n’est pas sûr.");
        Files.deleteIfExists(file);
    }

    private void verifyDirectories(Path file) throws IOException {
        Path accountDirectory = file.getParent().getParent();
        Path planDirectory = file.getParent();
        for (Path directory : new Path[]{root, accountDirectory, planDirectory}) {
            if (Files.isSymbolicLink(directory)) throw new IOException("Le chemin du brouillon local contient un lien symbolique.");
            if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Le chemin du brouillon local n’est pas un dossier régulier.");
            }
        }
    }

    private Path file(String ownerKey, String planId, String module) {
        if (ownerKey == null || ownerKey.isBlank()) throw new IllegalArgumentException("Compte local requis.");
        if (planId == null || planId.isBlank() || planId.length() > 200) throw new IllegalArgumentException("Plan invalide.");
        String canonicalModule = ModuleCatalog.canonicalCode(module);
        if (canonicalModule == null || !canonicalModule.equals(module)) throw new IllegalArgumentException("Module canonique requis.");
        return root.resolve(Domain.digest(ownerKey)).resolve(Domain.digest(planId)).resolve(canonicalModule + ".properties");
    }

    private static void restrictDirectory(Path directory) {
        try {
            Files.setPosixFilePermissions(directory, EnumSet.of(PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows inherits the current user's profile ACL; other file systems may not expose POSIX permissions.
        }
    }

    private static void restrictFile(Path file) {
        try {
            Files.setPosixFilePermissions(file, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows inherits the current user's profile ACL; other file systems may not expose POSIX permissions.
        }
    }
}
