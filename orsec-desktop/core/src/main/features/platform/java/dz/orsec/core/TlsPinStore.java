package dz.orsec.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.IDN;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.util.*;

/** Per-user certificate pins for PC07 endpoints, keyed by normalized host and port. */
public final class TlsPinStore {
    private final Path file;

    public TlsPinStore(Path file) {
        this.file = Objects.requireNonNull(file, "file");
    }

    public synchronized Optional<String> fingerprint(String host, int port) throws IOException {
        Properties pins = load();
        return Optional.ofNullable(pins.getProperty(key(host, port)));
    }

    /** First-use pin only. A changed certificate requires a separate, explicit replacement action. */
    public synchronized void trustFirstUse(String host, int port, String fingerprint) throws IOException {
        String normalized = TlsSupport.normalizeFingerprint(fingerprint);
        Properties pins = load();
        String key = key(host, port);
        String existing = pins.getProperty(key);
        if (existing != null && !existing.equals(normalized)) {
            throw new IOException("L’empreinte PC07 a changé. Vérifiez ce changement avec l’administrateur avant toute mise à jour de l’épinglage.");
        }
        pins.setProperty(key, normalized);
        save(pins);
    }

    public synchronized void replaceAfterVerification(String host, int port, String fingerprint) throws IOException {
        Properties pins = load();
        pins.setProperty(key(host, port), TlsSupport.normalizeFingerprint(fingerprint));
        save(pins);
    }

    private Properties load() throws IOException {
        Properties pins = new Properties();
        if (Files.exists(file)) {
            try (InputStream input = Files.newInputStream(file)) { pins.load(input); }
        }
        return pins;
    }

    private void save(Properties pins) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream output = Files.newOutputStream(temp, StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            pins.store(output, "ORSEC PC07 certificate pins; change only after out-of-band fingerprint verification");
        }
        restrict(temp);
        try { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException ignored) { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING); }
        restrict(file);
    }

    private static String key(String host, int port) throws IOException {
        if (port < 1 || port > 65535) throw new IOException("Port PC07 invalide.");
        String normalized = normalizeHost(host);
        return "pin." + Domain.digest(normalized + "|" + port);
    }

    public static String normalizeHost(String host) throws IOException {
        String value = Objects.toString(host, "").trim();
        if (value.startsWith("[") && value.endsWith("]")) value = value.substring(1, value.length() - 1);
        if (value.isBlank() || value.length() > 253 || value.contains("/") || value.contains("\\")
            || value.contains("@") || value.chars().anyMatch(Character::isWhitespace)) throw new IOException("Adresse PC07 invalide.");
        if (value.contains(":") || value.matches("[0-9.]+")) return value.toLowerCase(Locale.ROOT);
        try { return IDN.toASCII(value, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT); }
        catch (IllegalArgumentException e) { throw new IOException("Nom d’hôte PC07 invalide.", e); }
    }

    private static void restrict(Path path) {
        try { Files.setPosixFilePermissions(path, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* Windows ACLs inherit from the user's private profile. */ }
    }
}
