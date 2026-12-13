package wtf.moonlight.auth;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import wtf.moonlight.util.net.NetHttp;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import static wtf.moonlight.util.JsonUtil.str;

/**
 * JSON over HTTPS to the website's IRC sign-in API (server/irc/irc_auth.py). No Minecraft classes: it also runs in the
 * pre-launch login window, before the game exists.
 */
final class AuthApi {
  /** Override with -Dedmoonlight.auth.api=... (local test server). */
   static final String DEFAULT_BASE = "https://edmoonlight.store/api/irc";

   record Response(int status, JsonObject json) {
      boolean ok() {
         return this.status / 100 == 2 && this.json != null && this.json.has("ok") && this.json.get("ok").getAsBoolean();
      }

      String error() {
         return str(this.json, "error");
      }

      AuthResult failure() {
         return AuthResult.fromServer(this.status, this.error());
      }
   }

   private final String base;
   private final String userAgent;

   AuthApi(String base, String version) {
      this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
      this.userAgent = "EdMoonlight-Auth/" + version;
   }

  /**
  * POST {@code path} with a JSON body. Throws IOException for transport failures (the caller reports them as
  * network errors); a non-JSON answer comes back with {@code json == null}.
  */
   Response post(String path, JsonObject body, Duration timeout) throws IOException, InterruptedException {
      NetHttp.Response response = NetHttp.send("POST", URI.create(this.base + path),
         java.util.Map.of("Content-Type", "application/json", "Accept", "application/json", "User-Agent", this.userAgent),
         body.toString().getBytes(StandardCharsets.UTF_8), timeout);
      JsonObject json = null;
      try {
         JsonElement e = JsonParser.parseString(response.text());
         json = e.isJsonObject() ? e.getAsJsonObject() : null;
      } catch (RuntimeException ignored) {
  // reported as SERVER by the caller
      }
      return new Response(response.status(), json);
   }

  /** GET {@code path} with the token as a Bearer header (never in the URL). {@code retryAfter} is the header in seconds, or -1. */
   record GetResponse(int status, JsonObject json, long retryAfter) {
   }

   GetResponse getAuthorized(String path, String token, Duration timeout) throws IOException, InterruptedException {
      NetHttp.Response response = NetHttp.send("GET", URI.create(this.base + path),
         java.util.Map.of("Accept", "application/json", "Authorization", "Bearer " + token, "User-Agent", this.userAgent), null, timeout);
      JsonObject json = null;
      try {
         JsonElement e = JsonParser.parseString(response.text());
         json = e.isJsonObject() ? e.getAsJsonObject() : null;
      } catch (RuntimeException ignored) {
  // reported as a server error by the caller
      }
      long retry = response.header("Retry-After").map(v -> {
         try {
            return Long.parseLong(v.trim());
         } catch (NumberFormatException e) {
            return -1L;
         }
      }).orElse(-1L);
      return new GetResponse(response.status(), json, retry);
   }

   static long num(JsonObject o, String key, long fallback) {
      try {
         return o != null && o.has(key) ? o.get(key).getAsLong() : fallback;
      } catch (RuntimeException e) {
         return fallback;
      }
   }
}
