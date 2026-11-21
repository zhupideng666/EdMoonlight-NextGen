import wtf.moonlight.core.RuntimeJarGuard;

import java.nio.file.Path;
import java.util.zip.ZipFile;

/** Runs separately so the regression exercises real Windows file sharing between processes. */
public final class RuntimeJarGuardProbe {
    public static void main(String[] args) throws Exception {
        Path jar = Path.of(args[0]);
        if (RuntimeJarGuard.protect(jar.getParent())) {
            throw new AssertionError("Development directories must remain writable");
        }
        // Fabric already has the jar open before invoking the preLaunch entrypoint.
        try (ZipFile archive = new ZipFile(jar.toFile())) {
            if (!RuntimeJarGuard.protect(jar) || !RuntimeJarGuard.protect(jar.toAbsolutePath())) {
                throw new AssertionError("Expected the runtime jar to be protected");
            }
            System.out.println("READY");
            System.out.flush();
            if (System.in.read() == -1) {
                throw new AssertionError("Missing test completion signal");
            }
            // Simulate the class loader reading a class for the first time after attempted updates.
            try (var stream = archive.getInputStream(archive.getEntry("lazy-class.bin"))) {
                if (!new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).equals("original")) {
                    throw new AssertionError("The runtime jar changed during the test");
                }
            }
        }
        System.out.println("PASS: lazy jar read remained intact");
    }
}
