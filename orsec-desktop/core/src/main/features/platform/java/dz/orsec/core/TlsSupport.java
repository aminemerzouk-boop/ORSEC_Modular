package dz.orsec.core;

import javax.net.ssl.*;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.*;

/** TLS 1.2+ transport and explicit SHA-256 certificate pinning (TOFU with user confirmation). */
public final class TlsSupport {
    private static final String ALIAS = "orsec-pc07";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record ServerIdentity(SSLContext context, String fingerprint) { }

    private TlsSupport() { }

    public static ServerIdentity loadOrCreate(Path directory) throws IOException {
        Files.createDirectories(directory);
        restrictDirectory(directory);
        Path keyStorePath = directory.resolve("pc07-identity.p12");
        Path passwordPath = directory.resolve("pc07-identity.pass");
        if (!Files.exists(keyStorePath) && !Files.exists(passwordPath)) createIdentity(keyStorePath, passwordPath);
        if (!Files.isRegularFile(keyStorePath) || !Files.isRegularFile(passwordPath)) {
            throw new IOException("Le certificat TLS de PC07 est incomplet; les deux fichiers d’identité doivent être restaurés ensemble.");
        }
        String password = Files.readString(passwordPath, StandardCharsets.UTF_8).trim();
        if (password.length() < 32 || password.length() > 128) throw new IOException("Fichier d’identité TLS invalide.");
        char[] secret = password.toCharArray();
        try {
            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            try (var input = Files.newInputStream(keyStorePath)) { keyStore.load(input, secret); }
            Certificate certificate = keyStore.getCertificate(ALIAS);
            if (!(certificate instanceof X509Certificate x509)) throw new IOException("Certificat serveur PC07 absent du magasin TLS.");
            KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            factory.init(keyStore, secret);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(factory.getKeyManagers(), null, new SecureRandom());
            return new ServerIdentity(context, fingerprint(x509));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Impossible de charger l’identité TLS de PC07.", e);
        } finally {
            Arrays.fill(secret, '\0');
        }
    }

    /** Probe only the TLS handshake; the caller must not send credentials before the user pins this value. */
    public static String inspectFingerprint(String host, int port, Duration timeout) throws IOException {
        if (host == null || host.isBlank() || host.contains("/") || host.contains("@")) throw new IOException("Adresse PC07 invalide.");
        int timeoutMs = (int) Math.min(10_000, Math.max(500, timeout.toMillis()));
        SSLContext context = permissiveProbeContext();
        try (Socket raw = new Socket()) {
            raw.connect(new InetSocketAddress(host, port), timeoutMs);
            raw.setSoTimeout(timeoutMs);
            try (SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket(raw, host, port, true)) {
                socket.setSoTimeout(timeoutMs);
                SSLParameters parameters = socket.getSSLParameters();
                parameters.setProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
                parameters.setEndpointIdentificationAlgorithm("");
                socket.setSSLParameters(parameters);
                socket.startHandshake();
                Certificate[] chain = socket.getSession().getPeerCertificates();
                if (chain.length == 0 || !(chain[0] instanceof X509Certificate x509)) throw new IOException("Le serveur n’a pas présenté de certificat X.509.");
                return fingerprint(x509);
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Impossible de lire le certificat TLS de PC07.", e);
        }
    }

    public static SSLContext pinnedClientContext(String expectedFingerprint) throws IOException {
        String expected = normalizeFingerprint(expectedFingerprint);
        X509TrustManager trustManager = new X509TrustManager() {
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws java.security.cert.CertificateException {
                throw new java.security.cert.CertificateException("Client certificates are not used.");
            }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws java.security.cert.CertificateException {
                if (chain == null || chain.length == 0) throw new java.security.cert.CertificateException("Server certificate missing.");
                try {
                    String actual = fingerprint(chain[0]);
                    if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII), actual.getBytes(StandardCharsets.US_ASCII))) {
                        throw new java.security.cert.CertificateException("PC07 certificate fingerprint changed; credentials were not sent.");
                    }
                } catch (IOException e) {
                    throw new java.security.cert.CertificateException("Unable to verify the pinned PC07 certificate.", e);
                }
            }
        };
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{trustManager}, new SecureRandom());
            return context;
        } catch (Exception e) {
            throw new IOException("TLS n’est pas disponible sur ce poste.", e);
        }
    }

    public static javax.net.ssl.SSLParameters pinnedClientParameters() {
        SSLParameters parameters = new SSLParameters();
        parameters.setProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
        // Identity is checked by the user-approved leaf-certificate pin, not DNS/IP SANs.
        parameters.setEndpointIdentificationAlgorithm("");
        return parameters;
    }

    public static String fingerprint(X509Certificate certificate) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
            return HexFormat.ofDelimiter(":").withUpperCase().formatHex(digest);
        } catch (Exception e) {
            throw new IOException("Impossible de calculer l’empreinte SHA-256 du certificat.", e);
        }
    }

    public static String normalizeFingerprint(String value) throws IOException {
        String compact = Objects.toString(value, "").replace(":", "").replace(" ", "").toUpperCase(Locale.ROOT);
        if (!compact.matches("[0-9A-F]{64}")) throw new IOException("Empreinte de certificat invalide.");
        return HexFormat.ofDelimiter(":").withUpperCase().formatHex(HexFormat.of().parseHex(compact));
    }

    private static SSLContext permissiveProbeContext() throws IOException {
        X509TrustManager trustAllForFingerprintProbe = new X509TrustManager() {
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) { }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) { }
        };
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{trustAllForFingerprintProbe}, new SecureRandom());
            return context;
        } catch (Exception e) {
            throw new IOException("TLS n’est pas disponible pour vérifier le certificat PC07.", e);
        }
    }

    private static void createIdentity(Path keyStore, Path passwordFile) throws IOException {
        Path parent = keyStore.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        byte[] random = new byte[36];
        RANDOM.nextBytes(random);
        String password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        Arrays.fill(random, (byte) 0);
        Path passwordTemp = passwordFile.resolveSibling(passwordFile.getFileName() + ".tmp");
        Path storeTemp = keyStore.resolveSibling(keyStore.getFileName() + ".tmp");
        Files.writeString(passwordTemp, password + System.lineSeparator(), StandardCharsets.UTF_8,
            StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        restrict(passwordTemp);
        List<String> command = new ArrayList<>(List.of(keytool().toString(), "-genkeypair", "-noprompt",
            "-alias", ALIAS, "-keyalg", "RSA", "-keysize", "3072", "-validity", "3650",
            "-dname", "CN=ORSEC-PC07", "-ext", "SAN=DNS:localhost,IP:127.0.0.1",
            "-storetype", "PKCS12", "-keystore", storeTemp.toString(),
            "-storepass:env", "ORSEC_PC07_TLS_PASSWORD", "-keypass:env", "ORSEC_PC07_TLS_PASSWORD"));
        Process process;
        try {
            ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
            builder.environment().put("ORSEC_PC07_TLS_PASSWORD", password);
            process = builder.start();
        } catch (IOException e) {
            Files.deleteIfExists(passwordTemp);
            throw new IOException("PC07 doit disposer de keytool (JDK/JRE complet) pour générer son certificat TLS au premier démarrage.", e);
        }
        byte[] output;
        try (var stream = process.getInputStream()) { output = stream.readNBytes(32_768); }
        try {
            if (!process.waitFor(45, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("La génération du certificat TLS de PC07 a dépassé 45 secondes.");
            }
            if (process.exitValue() != 0 || !Files.isRegularFile(storeTemp)) {
                String diagnostic = new String(output, StandardCharsets.UTF_8).replaceAll("(?i)" + java.util.regex.Pattern.quote(password), "[masqué]");
                throw new IOException("keytool n’a pas généré le certificat TLS de PC07. " + diagnostic.strip());
            }
            restrict(storeTemp);
            try { Files.move(storeTemp, keyStore, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(storeTemp, keyStore); }
            try { Files.move(passwordTemp, passwordFile, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(passwordTemp, passwordFile); }
            restrict(keyStore);
            restrict(passwordFile);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Génération du certificat TLS interrompue.", e);
        } catch (IOException e) {
            Files.deleteIfExists(storeTemp);
            Files.deleteIfExists(passwordTemp);
            throw e;
        }
    }

    private static Path keytool() throws IOException {
        String executable = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "keytool.exe" : "keytool";
        List<Path> candidates = new ArrayList<>();
        String home = System.getProperty("java.home", "");
        if (!home.isBlank()) {
            Path javaHome = Path.of(home);
            candidates.add(javaHome.resolve("bin").resolve(executable));
            if (javaHome.getParent() != null) candidates.add(javaHome.getParent().resolve("bin").resolve(executable));
        }
        String envHome = System.getenv("JAVA_HOME");
        if (envHome != null && !envHome.isBlank()) candidates.add(Path.of(envHome).resolve("bin").resolve(executable));
        for (Path candidate : candidates) if (Files.isRegularFile(candidate)) return candidate;
        String path = System.getenv("PATH");
        if (path != null) for (String directory : path.split(java.util.regex.Pattern.quote(System.getProperty("path.separator")))) {
            Path candidate = Path.of(directory).resolve(executable);
            if (Files.isRegularFile(candidate)) return candidate;
        }
        throw new IOException("keytool introuvable; installez un runtime Java contenant keytool avant le premier démarrage PC07.");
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
