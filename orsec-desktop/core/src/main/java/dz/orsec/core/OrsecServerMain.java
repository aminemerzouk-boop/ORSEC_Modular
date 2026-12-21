package dz.orsec.core;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/** Headless shared ORSEC platform service; module interfaces are separate desktop launchers. */
public final class OrsecServerMain {
    private static final int PORT = 4178;

    private OrsecServerMain() { }

    public static void main(String[] args) throws Exception {
        Path stateFile = AppPaths.data().resolve("server/state.bin");
        ServerHost service = new ServerHost(stateFile);
        service.start(PORT);
        Runtime.getRuntime().addShutdownHook(new Thread(service::stop, "orsec-service-shutdown"));
        System.out.println("Service ORSEC actif · HTTPS · port " + PORT);
        System.out.println("Empreinte TLS SHA-256 : " + service.fingerprint());
        new CountDownLatch(1).await();
    }
}
