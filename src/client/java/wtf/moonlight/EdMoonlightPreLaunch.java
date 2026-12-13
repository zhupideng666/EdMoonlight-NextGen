package wtf.moonlight;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.moonlight.core.RuntimeJarGuard;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/** Protect the mod before Minecraft starts lazily loading its classes and resources. */
public final class EdMoonlightPreLaunch implements PreLaunchEntrypoint {
    private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/JarGuard");

    @Override
    public void onPreLaunch() {
        var loader = FabricLoader.getInstance();
        Set<Path> paths = new LinkedHashSet<>(loader.getModContainer("edmoonlight")
                .orElseThrow().getOrigin().getPaths());
  // Also protect the actual class source if Fabric has processed the original mod jar.
        var source = EdMoonlightPreLaunch.class.getProtectionDomain().getCodeSource();
        if (source != null && "file".equalsIgnoreCase(source.getLocation().getProtocol())) {
            try {
                paths.add(Path.of(source.getLocation().toURI()));
            } catch (URISyntaxException e) {
                throw new IllegalStateException("Cannot resolve the EdMoonlight mod jar", e);
            }
        }

        for (Path path : paths) {
            try {
                if (RuntimeJarGuard.protect(path)) {
                    LOGGER.info("Protected mod jar against writes and replacement until JVM exit: {}", path);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Cannot protect the EdMoonlight mod jar: " + path
                        + ". Finish any mod update before starting Minecraft; deploy with deploy.ps1 after exiting.", e);
            }
        }

  // Website sign-in: verify the stored token in the background while the game loads
        wtf.moonlight.auth.ui.AuthGate.run();
    }
}
