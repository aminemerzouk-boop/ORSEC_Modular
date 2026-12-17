import com.google.gson.Gson;
import dz.orsec.core.AppPaths;
import dz.orsec.core.ClientService;
import dz.orsec.core.Domain;
import dz.orsec.core.MediaArchive;
import dz.orsec.core.MediaArchiveClient;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Regression checks for responsive, memory-bounded local photo queueing. */
public final class MediaArchiveClientTest {
    public static void main(String[] args) throws Exception {
        var queueMethod = ClientService.class.getMethod("queueMedia", String.class, Path.class);
        var imageMethod = MediaArchiveClient.class.getMethod("queueImage", String.class, Path.class, java.util.function.Consumer.class);
        if (Modifier.isSynchronized(queueMethod.getModifiers()) || Modifier.isSynchronized(imageMethod.getModifiers())) {
            throw new AssertionError("Image decoding and compression must not hold a shared client monitor");
        }

        Path temporary = Files.createTempDirectory("orsec-media-queue-");
        ServerSocket networkProbe = new ServerSocket(0);
        AtomicInteger remoteMediaRequests = new AtomicInteger();
        Thread networkProbeThread = new Thread(() -> {
            while (!networkProbe.isClosed()) {
                try (var ignored = networkProbe.accept()) { remoteMediaRequests.incrementAndGet(); }
                catch (IOException error) { if (!networkProbe.isClosed()) return; }
            }
        }, "orsec-media-network-probe");
        networkProbeThread.setDaemon(true);
        networkProbeThread.start();
        try {
            Path source = temporary.resolve("large-source.png");
            BufferedImage original = new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = original.createGraphics();
            graphics.setColor(new Color(48, 112, 176));
            graphics.fillRect(0, 0, original.getWidth(), original.getHeight());
            graphics.dispose();
            if (!javax.imageio.ImageIO.write(original, "png", source.toFile())) throw new AssertionError("PNG writer unavailable");

            Path account = temporary.resolve("account");
            MediaArchiveClient client = new MediaArchiveClient(account, "127.0.0.1", networkProbe.getLocalPort(),
                "00".repeat(32), "test-session-token");
            List<String> progress = new ArrayList<>();
            MediaArchive.Metadata queued = client.queueImage("EVT-TEST", source, progress::add);
            Path prepared = account.resolve("media/files").resolve(queued.id() + ".jpg");
            BufferedImage compressed = javax.imageio.ImageIO.read(prepared.toFile());
            if (compressed == null || Math.max(compressed.getWidth(), compressed.getHeight()) > 2048) {
                throw new AssertionError("Large source was not reduced before being queued");
            }
            if (client.pendingCount() != 1 || client.pending("EVT-TEST").size() != 1) {
                throw new AssertionError("Queued image is missing from the durable local queue");
            }
            var localGallery = client.listLocal("EVT-TEST");
            var sharedAfterTransfer = new MediaArchive.Metadata("SERVER-TEST", queued.incidentId(), queued.filename(),
                queued.mediaType(), queued.sha256(), queued.size(), queued.uploadedAt(), "account-id", "demo", queued.clientUploadId());
            if (localGallery.size() != 1 || !localGallery.get(0).id().equals(queued.id())
                || !client.download(queued).equals(prepared) || !client.download(sharedAfterTransfer).equals(prepared)) {
                throw new AssertionError("Locally saved photo was not immediately previewable before and after transfer");
            }
            Path metadataCache = account.resolve("media/metadata").resolve(Domain.digest("EVT-TEST") + ".json");
            Files.writeString(metadataCache, new Gson().toJson(List.of(sharedAfterTransfer)));
            var mergedGallery = client.listLocal("EVT-TEST");
            if (mergedGallery.size() != 1 || !mergedGallery.get(0).id().equals(sharedAfterTransfer.id())) {
                throw new AssertionError("The same client upload ID appeared twice or preferred the stale local row");
            }
            Path legacyPendingCopy = account.resolve("media/pending").resolve(queued.clientUploadId() + ".jpg");
            Files.copy(prepared, legacyPendingCopy);
            Files.delete(prepared);
            if (!client.download(sharedAfterTransfer).equals(legacyPendingCopy)) {
                throw new AssertionError("A retained legacy queue copy stopped being previewable after transfer");
            }
            String previousDataset = System.getProperty("orsec.dataset");
            String previousDemo = System.getProperty("orsec.demo");
            System.setProperty("orsec.dataset", "true");
            System.clearProperty("orsec.demo");
            try {
                if (!AppPaths.presentation() || client.list("EVT-TEST").size() != 1) {
                    throw new AssertionError("Presentation mode did not keep the gallery local-only");
                }
                var remoteOnly = new MediaArchive.Metadata("REMOTE-ONLY", "EVT-TEST", "remote.jpg", "image/jpeg",
                    "00".repeat(32), 1, System.currentTimeMillis(), "", "", "");
                try {
                    client.download(remoteOnly);
                    throw new AssertionError("Presentation mode unexpectedly downloaded a remote-only photo");
                } catch (IOException expected) {
                    if (!expected.getMessage().contains("Mode présentation")) throw expected;
                }
                Domain.State serverState = new Domain.State();
                serverState.records.put("EVT-TEST", Domain.Record.of("EVT-TEST", "EVENT", "Demo", "PC01",
                    "ACTIF", "Fictif", "Tichy", 0, 0));
                var simulated = client.flushDetailed(serverState, () -> true, true, progress::add);
                Thread.sleep(100);
                if (simulated.transferred() != 0 || simulated.pending() != 1 || !simulated.detail().contains("simulé")
                    || remoteMediaRequests.get() != 0) {
                    throw new AssertionError("Presentation mode attempted a real media request or did not keep the item pending");
                }
            } finally {
                if (previousDataset == null) System.clearProperty("orsec.dataset");
                else System.setProperty("orsec.dataset", previousDataset);
                if (previousDemo == null) System.clearProperty("orsec.demo");
                else System.setProperty("orsec.demo", previousDemo);
            }
            if (progress.size() < 4 || !progress.get(progress.size() - 1).contains("file locale")) {
                throw new AssertionError("Image preparation progress was not reported");
            }
            System.out.println("PASS: local media queue is responsive, downsampled, deduplicated and previewable; presentation mode blocks remote media calls");
        } finally {
            networkProbe.close();
            networkProbeThread.join(500);
            try (var paths = Files.walk(temporary)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
