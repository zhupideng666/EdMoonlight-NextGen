package wtf.moonlight.auth.ui;

import java.time.Duration;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.moonlight.auth.AuthService;

/**
 * Startup sign-in, started from Fabric {@code preLaunch}: creates {@link AuthService}.
 *
 * <ul>
 *  <li>No stored session: the standalone {@link LoginWindow} opens before the game window and preLaunch waits until
 *  the user signs in or confirms the skip (closing it ends the launch).</li>
 *  <li>Stored session: it is verified in the background while Minecraft loads (no window, no delay).</li>
 * </ul>
 * Where the window is unavailable (macOS, Android launchers, no display), or a stored session is rejected later, the
 * first screen after the splash is {@link LoginScreen} (gate mode), chosen in ClientHookHandler.replaceScreen.
 *
 * <p>{@code -Dedmoonlight.auth.gate=off} (and gametests): no prompt; without a valid session the client starts in
 * restricted mode. {@code -Dedmoonlight.auth.window=off}: never open the standalone window.
 */
public final class AuthGate {
   private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/Auth");
   private static final Duration VERIFY_TIMEOUT = Duration.ofSeconds(6);

   private AuthGate() {
   }

   public static void run() {
      var loader = FabricLoader.getInstance();
      String version = loader.getModContainer("edmoonlight").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");
      AuthService auth = AuthService.init(loader.getGameDir().resolve("EdMoonlight-NextGen"), version);
      boolean off = "off".equalsIgnoreCase(System.getProperty("edmoonlight.auth.gate", "")) || System.getProperty("edmoonlight.gametest") != null;
      if (!off && !auth.hasStoredSession() && LoginWindow.supported()) {
         auth.verifyStored(VERIFY_TIMEOUT); // no token: just marks SIGNED_OUT
         long shown = System.nanoTime();
         if (LoginWindow.showAndWait(auth, version)) {
            LOGGER.info("[Auth] Login window finished after {} ms: {}", (System.nanoTime() - shown) / 1_000_000L, auth.state());
            return;
         }
      }
      long start = System.nanoTime();
      auth.verifyStored(VERIFY_TIMEOUT).thenAccept(r -> {
         LOGGER.info("[Auth] Startup check finished in {} ms: {}", (System.nanoTime() - start) / 1_000_000L, auth.state());
         if (off && !r.isOk()) {
            auth.continueAsGuest();
         }
      });
   }
}
