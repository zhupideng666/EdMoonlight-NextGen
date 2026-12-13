package wtf.moonlight.irc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import wtf.moonlight.util.net.NetHttp;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Consumer;
import net.minecraft.util.Util;
import wtf.moonlight.Client;
import wtf.moonlight.auth.AuthResult;
import wtf.moonlight.auth.AuthService;
import wtf.moonlight.auth.BrowserLogin;

/**
 * IRC's view of the client-wide website sign-in ({@link AuthService}): the token, browser sign-in and logout all go
 * through it, so IRC, titles and the config market share one session and react to it at once. {@link #getToken()}
 * is null outside {@link wtf.moonlight.auth.AuthState#SIGNED_IN} (restricted mode included).
 */
public final class IrcAuth {
   private static final String API = "https://edmoonlight.store/api/irc";

   public IrcAuth() {
   }

   public String getToken() {
      return AuthService.get().token();
   }

   public String getUsername() {
      return AuthService.get().isSignedIn() ? AuthService.get().username() : null;
   }

   public boolean isLoggingIn() {
      return AuthService.get().isBrowserLoginRunning();
   }

  /** Starts the browser sign-in. {@code out} gets status lines, {@code onDone} runs after a token was saved. */
   public void login(Consumer<String> out, Consumer<String> showLink, Runnable onDone) {
      if (this.isLoggingIn()) {
         out.accept("§7Sign-in already in progress, finish it in your browser.");
         return;
      }

      BrowserLogin b = AuthService.get().loginBrowser(url -> {
         try {
            Util.getPlatform().openUri(URI.create(url));
         } catch (Exception e) {
            Client.LOGGER.warn("[IRC] Could not open the browser: {}", e.toString());
         }
      }, (code, url, deadline) -> {
         out.accept("§7Your code: §f§l" + code + "§7. Approve it in the browser page that just opened.");
         showLink.accept(url);
      }, Duration.ofMinutes(10));
      b.result().thenAccept(r -> {
         if (r.isOk()) {
            out.accept("§aSigned in as §f" + AuthService.get().username() + "§a.");
            onDone.run();
         } else if (r.kind() == AuthResult.Kind.CANCELLED) {
            out.accept("§7Sign-in cancelled.");
         } else {
            out.accept("§c" + r.message() + "。Type .irc login to try again.");
         }
      });
   }

   public void cancelLogin() {
      AuthService.get().cancelBrowserLogin();
   }

  /** Revokes the token on the site (best effort) and forgets it here. */
   public void logout() {
      AuthService.get().logout();
   }

  /** The relay rejected the token (expired, revoked, account disabled). */
   public void forget() {
      AuthService.get().invalidate("登录已失效，请重新登录");
   }

   public void setUsername(String username) {
  // the relay's answer is informational; the stored name comes from the sign-in itself
   }

   static JsonObject post(String path, JsonObject body) {
      try {
         NetHttp.Response response = NetHttp.send("POST", URI.create(API + path),
            java.util.Map.of("Content-Type", "application/json", "Accept", "application/json", "User-Agent", "EdMoonlight-IRC/" + Client.INSTANCE.getVersion()),
            body.toString().getBytes(StandardCharsets.UTF_8), Duration.ofSeconds(15));
         try {
            return JsonParser.parseString(response.text()).getAsJsonObject();
         } catch (Exception e) {
            Client.LOGGER.warn("[IRC] {} returned HTTP {} without JSON", path, response.status());
            return null;
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         return null;
      } catch (Exception e) {
         Client.LOGGER.warn("[IRC] {} failed: {}", path, e.toString());
         return null;
      }
   }

}
