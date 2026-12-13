package wtf.moonlight.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Defensive check in front of every online call (IRC connect, IRC titles, config market). The UI greys these features
 * out already; this makes sure nothing reaches the network in restricted mode even when a command, script or stale
 * screen calls the API directly.
 */
public final class OnlineGuard {
   private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/Auth");
   public static final String MESSAGE = "需要登录后使用";

  /** Thrown by {@link #require} so futures fail with a readable message. */
   public static final class LoginRequiredException extends IllegalStateException {
      public LoginRequiredException(String feature) {
         super(feature + "：" + MESSAGE);
      }
   }

   private OnlineGuard() {
   }

   public static boolean allowed() {
      return AuthService.get().isSignedIn();
   }

  /** True when allowed; otherwise logs the refused call and returns false. */
   public static boolean check(String feature) {
      if (allowed()) {
         return true;
      }
      LOGGER.info("[Auth] Refused '{}' ({}): {}", feature, AuthService.get().state(), MESSAGE);
      return false;
   }

   public static void require(String feature) {
      if (!check(feature)) {
         throw new LoginRequiredException(feature);
      }
   }

  /** Short hint for greyed-out UI, e.g. "IRC：需要登录后使用". */
   public static String hint(String feature) {
      return feature + "：" + MESSAGE;
   }
}
