import dz.orsec.core.ClientService;
import dz.orsec.core.MediaArchive;
import dz.orsec.core.MediaArchiveClient;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Regression checks for responsive, memory-bounded local photo queueing. */
public final class MediaArchiveClientTest {
    public static void main(String[] args) throws Exception {
        var queueMethod = ClientService.class.getMethod("queueMedia", String.class, Path.class);
        var imageMethod = MediaArchiveClient.class.getMethod("queueImage", String.class, Path.class, java.util.function.Consumer.class);
        if (Modifier.isSynchronized(queueMethod.getModifiers()) || Modifier.isSynchronized(imageMethod.getModifiers())) {
            throw new AssertionError("Image decoding and compression must not hold a shared client monitor");
        }

        Path temporary = Files.createTempDirectory("orsec-media-queue-");
        try {
            Path source = temporary.resolve("large-source.png");
            BufferedImage original = new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = original.createGraphics();
            graphics.setColor(new Color(48, 112, 176));
            graphics.fillRect(0, 0, original.getWidth(), original.getHeight());
            graphics.dispose();
            if (!javax.imageio.ImageIO.write(original, "png", source.toFile())) throw new AssertionError("PNG writer unavailable");

            Path account = temporary.resolve("account");
            MediaArchiveClient client = new MediaArchiveClient(account, "127.0.0.1", 4178,
                "00".repeat(32), "test-session-token");
            List<String> progress = new ArrayList<>();
            MediaArchive.Metadata queued = client.queueImage("EVT-TEST", source, progress::add);
            Path prepared = account.resolve("media/pending").resolve(queued.clientUploadId() + ".jpg");
            BufferedImage compressed = javax.imageio.ImageIO.read(prepared.toFile());
            if (compressed == null || Math.max(compressed.getWidth(), compressed.getHeight()) > 2048) {
                throw new AssertionError("Large source was not reduced before being queued");
            }
            if (client.pendingCount() != 1 || client.pending("EVT-TEST").size() != 1) {
                throw new AssertionError("Queued image is missing from the durable local queue");
            }
            if (progress.size() < 4 || !progress.get(progress.size() - 1).contains("file locale")) {
                throw new AssertionError("Image preparation progress was not reported");
            }
            System.out.println("PASS: image work is outside the client lock, downsampled, queued, and reports progress");
        } finally {
            try (var paths = Files.walk(temporary)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
