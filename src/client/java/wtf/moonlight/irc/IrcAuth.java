package wtf.moonlight.irc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.function.Consumer;
import net.minecraft.util.Util;
import wtf.moonlight.Client;

/**
 * Website account sign-in for IRC (backend: /opt/edmoonlight-api/irc_auth.py on the server).
 * {@link #login} asks the site for a code, opens edmoonlight.store/authorize/ in the browser (one click when the
 * browser is already signed in) and polls until it is approved; the token is kept in EdMoonlight-NextGen/irc/account.json.
 */
public final class IrcAuth {
   private static final String API = "https://edmoonlight.store/api/irc";
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

   private volatile String token;
   private volatile String username;
   private volatile Thread loginThread;

   public IrcAuth() {
      this.load();
   }

   public String getToken() {
      return this.token;
   }

   public String getUsername() {
      return this.username;
   }

   public boolean isLoggingIn() {
      Thread t = this.loginThread;
      return t != null && t.isAlive();
   }

   /** Starts the browser sign-in. {@code out} gets status lines, {@code onDone} runs after a token was saved. */
   public void login(Consumer<String> out, Consumer<String> showLink, Runnable onDone) {
      if (this.isLoggingIn()) {
         out.accept("§7Sign-in already in progress, finish it in your browser.");
         return;
      }

      Thread t = new Thread(() -> this.runLogin(out, showLink, onDone), "EdMoonlight-IRC-Login");
      t.setDaemon(true);
      this.loginThread = t;
      t.start();
   }

   public void cancelLogin() {
      Thread t = this.loginThread;
      if (t != null) {
         t.interrupt();
      }
   }

   private void runLogin(Consumer<String> out, Consumer<String> showLink, Runnable onDone) {
      try {
         JsonObject start = post("/auth/start", new JsonObject());
         if (start == null || !start.has("requestId")) {
            out.accept("§cCould not start sign-in" + errorOf(start) + ".");
            return;
         }

         String requestId = start.get("requestId").getAsString();
         String code = start.get("code").getAsString();
         String url = start.get("url").getAsString();
         long deadline = System.currentTimeMillis() + start.get("expiresIn").getAsLong() * 1000L;
         long interval = Math.max(1L, start.get("interval").getAsLong()) * 1000L;
         out.accept("§7Your code: §f§l" + code + "§7. Approve it in the browser page that just opened.");
         showLink.accept(url);
         try {
            Util.getPlatform().openUri(URI.create(url));
         } catch (Exception e) {
            Client.LOGGER.warn("[IRC] Could not open the browser: {}", e.toString());
         }

         JsonObject body = new JsonObject();
         body.addProperty("requestId", requestId);
         while (System.currentTimeMillis() < deadline) {
            Thread.sleep(interval);
            JsonObject poll = post("/auth/poll", body);
            if (poll == null) {
               continue; // network hiccup: keep polling until the code expires
            }

            if (!poll.has("ok") || !poll.get("ok").getAsBoolean()) {
               out.accept("§cSign-in failed" + errorOf(poll) + ". Type .irc login to try again.");
               return;
            }

            if ("approved".equals(str(poll, "status"))) {
               this.token = str(poll, "token");
               this.username = str(poll, "username");
               this.save();
               out.accept("§aSigned in as §f" + this.username + "§a.");
               onDone.run();
               return;
            }
         }

         out.accept("§cThe sign-in code expired. Type .irc login to try again.");
      } catch (InterruptedException e) {
         out.accept("§7Sign-in cancelled.");
      } catch (Exception e) {
         Client.LOGGER.warn("[IRC] Sign-in failed", e);
         out.accept("§cSign-in failed: " + e.getMessage());
      }
   }

   /** Revokes the token on the site (best effort) and forgets it here. */
   public void logout() {
      String old = this.token;
      this.forget();
      if (old != null) {
         Thread t = new Thread(() -> {
            JsonObject body = new JsonObject();
            body.addProperty("token", old);
            post("/logout", body);
         }, "EdMoonlight-IRC-Logout");
         t.setDaemon(true);
         t.start();
      }
   }

   /** The relay rejected the token (expired, revoked, account disabled). */
   public void forget() {
      this.token = null;
      this.username = null;
      File file = file();
      if (file.exists() && !file.delete()) {
         Client.LOGGER.warn("[IRC] Could not delete {}", file);
      }
   }

   public void setUsername(String username) {
      if (username != null && !username.equals(this.username)) {
         this.username = username;
         this.save();
      }
   }

   static JsonObject post(String path, JsonObject body) {
      try {
         HttpRequest request = HttpRequest.newBuilder(URI.create(API + path))
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "EdMoonlight-IRC/" + Client.INSTANCE.getVersion())
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
            .build();
         HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
         try {
            return JsonParser.parseString(response.body()).getAsJsonObject();
         } catch (Exception e) {
            Client.LOGGER.warn("[IRC] {} returned HTTP {} without JSON", path, response.statusCode());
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

   private static String errorOf(JsonObject o) {
      String code = o == null ? "" : str(o, "error");
      return switch (code) {
         case "" -> o == null ? " (site unreachable)" : "";
         case "rate_limited" -> " (too many attempts, wait a minute)";
         case "account_disabled" -> " (account disabled)";
         case "invalid_token" -> " (code expired)";
         default -> " (" + code + ")";
      };
   }

   private static String str(JsonObject o, String key) {
      return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
   }

   /** In a subfolder: Client.migrateLegacyConfigs moves every *.json in the data root into configs/. */
   private static File file() {
      return new File(new File(Client.INSTANCE.getMainDir(), "irc"), "account.json");
   }

   private void load() {
      File file = file();
      if (!file.exists()) {
         return;
      }

      try {
         JsonObject o = JsonParser.parseString(Files.readString(file.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
         String t = str(o, "token");
         this.token = t.isEmpty() ? null : t;
         this.username = str(o, "username");
      } catch (Exception e) {
         Client.LOGGER.warn("[IRC] Could not read {}: {}", file, e.toString());
      }
   }

   private void save() {
      JsonObject o = new JsonObject();
      o.addProperty("token", this.token);
      o.addProperty("username", this.username);
      try {
         Files.createDirectories(file().toPath().getParent());
         Files.writeString(file().toPath(), o.toString(), StandardCharsets.UTF_8);
      } catch (IOException e) {
         Client.LOGGER.warn("[IRC] Could not save the IRC token: {}", e.toString());
      }
   }
}
