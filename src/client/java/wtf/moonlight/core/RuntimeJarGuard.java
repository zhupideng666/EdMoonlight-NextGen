package wtf.moonlight.core;

import com.sun.nio.file.ExtendedOpenOption;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Keeps Windows from truncating or replacing a jar that the class loader is still reading. */
public final class RuntimeJarGuard {
    // Keep the handles until process exit, including while shutdown hooks load their classes.
    private static final Map<Path, FileChannel> OPEN_JARS = new HashMap<>();

    private RuntimeJarGuard() {
    }

    /** Development class directories and non-Windows platforms need no Windows sharing handle. */
    public static synchronized boolean protect(Path path) throws IOException {
        if (!System.getProperty("os.name", "").startsWith("Windows")
                || Files.isDirectory(path)
                || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            return false;
        }

        Path jar = path.toRealPath();
        if (!OPEN_JARS.containsKey(jar)) {
            OPEN_JARS.put(jar, FileChannel.open(jar, StandardOpenOption.READ,
                    ExtendedOpenOption.NOSHARE_WRITE, ExtendedOpenOption.NOSHARE_DELETE));
        }
        return true;
    }
}
