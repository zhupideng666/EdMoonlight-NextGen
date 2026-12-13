package wtf.moonlight.auth;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Desktop;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Opens sign-in pages in the user's browser, in the profile they used last.
 *
 * <p>Chromium browsers with several profiles show the profile picker when they are started with a bare URL while not
 * running. On Windows, when the default browser is Chrome, Edge, Brave or Vivaldi, the browser is started directly
 * with {@code --profile-directory=<last used profile>} (from its {@code Local State}), so the page opens in the profile
 * that is already signed in to the website. Anything else falls back to the system opener.
 *
 * <p>No Minecraft classes: also used by the pre-launch login window. {@code -Dedmoonlight.auth.openBrowser=false} only
 * logs the URL (tests, screenshots).
 */
public final class BrowserOpener {
   private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/Auth");
   private static final Pattern EXE = Pattern.compile("^\\s*\"([^\"]+\\.exe)\"|^\\s*(\\S+\\.exe)", Pattern.CASE_INSENSITIVE);

   private BrowserOpener() {
   }

   public static void open(String url) {
      if (url == null || url.isBlank()) {
         return;
      }
      if ("false".equalsIgnoreCase(System.getProperty("edmoonlight.auth.openBrowser", ""))) {
         LOGGER.info("[Auth] Browser opening disabled, sign-in URL: {}", url);
         return;
      }
      String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
      if (os.contains("win")) {
         try {
            if (openChromium(url)) {
               return;
            }
         } catch (Exception e) {
            LOGGER.debug("[Auth] Profile-aware browser launch failed: {}", e.toString());
         }
         try {
            new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            return;
         } catch (Exception e) {
            LOGGER.debug("[Auth] rundll32 failed: {}", e.toString());
         }
      }
      try {
         if (!java.awt.GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI.create(url));
            return;
         }
      } catch (Exception e) {
         LOGGER.debug("[Auth] Desktop.browse failed: {}", e.toString());
      }
      try {
         new ProcessBuilder(os.contains("mac") ? "open" : "xdg-open", url).start();
      } catch (Exception e) {
         LOGGER.warn("[Auth] Could not open the browser: {}", e.toString());
      }
   }

  /** Windows + a Chromium default browser: start it in the last used profile. */
   private static boolean openChromium(String url) throws Exception {
      String progId = regValue("HKCU\\Software\\Microsoft\\Windows\\Shell\\Associations\\UrlAssociations\\https\\UserChoice", "ProgId");
      if (progId == null) {
         return false;
      }
      String local = System.getenv("LOCALAPPDATA");
      if (local == null) {
         return false;
      }
      String p = progId.toLowerCase(Locale.ROOT);
      Path userData;
      if (p.startsWith("chromehtml")) {
         userData = Path.of(local, "Google", "Chrome", "User Data");
      } else if (p.startsWith("msedgehtm")) {
         userData = Path.of(local, "Microsoft", "Edge", "User Data");
      } else if (p.startsWith("bravehtml")) {
         userData = Path.of(local, "BraveSoftware", "Brave-Browser", "User Data");
      } else if (p.startsWith("vivaldihtm")) {
         userData = Path.of(local, "Vivaldi", "User Data");
      } else {
         return false;
      }
      String command = regValue("HKCR\\" + progId + "\\shell\\open\\command", null);
      if (command == null) {
         return false;
      }
      Matcher m = EXE.matcher(command);
      if (!m.find()) {
         return false;
      }
      String exe = m.group(1) != null ? m.group(1) : m.group(2);
      if (!Files.isRegularFile(Path.of(exe))) {
         return false;
      }
      String profile = lastProfile(userData.resolve("Local State"));
      List<String> cmd = new ArrayList<>();
      cmd.add(exe);
      if (profile != null) {
         cmd.add("--profile-directory=" + profile);
      }
      cmd.add(url);
      new ProcessBuilder(cmd).start();
      LOGGER.info("[Auth] Opened the browser ({}, profile {})", Path.of(exe).getFileName(), profile == null ? "default" : profile);
      return true;
   }

  /** {@code profile.last_used} from the browser's Local State, when that profile still exists. */
   static String lastProfile(Path localState) {
      try {
         if (!Files.isRegularFile(localState)) {
            return null;
         }
         JsonObject root = JsonParser.parseString(Files.readString(localState, StandardCharsets.UTF_8)).getAsJsonObject();
         JsonObject prof = root.getAsJsonObject("profile");
         if (prof == null) {
            return null;
         }
         String last = null;
         JsonElement lu = prof.get("last_used");
         if (lu != null && lu.isJsonPrimitive()) {
            last = lu.getAsString();
         }
         if ((last == null || last.isBlank()) && prof.has("last_active_profiles") && prof.get("last_active_profiles").isJsonArray()
            && !prof.getAsJsonArray("last_active_profiles").isEmpty()) {
            last = prof.getAsJsonArray("last_active_profiles").get(0).getAsString();
         }
         if (last == null || last.isBlank() || !last.matches("[A-Za-z0-9 _.-]{1,64}")) {
            return null;
         }
         JsonObject cache = prof.getAsJsonObject("info_cache");
         return cache == null || cache.has(last) ? last : null;
      } catch (Exception e) {
         LOGGER.debug("[Auth] Could not read {}: {}", localState, e.toString());
         return null;
      }
   }

  /** One registry value through reg.exe (null = default value). */
   private static String regValue(String key, String name) throws Exception {
      List<String> cmd = new ArrayList<>(List.of("reg", "query", key));
      if (name == null) {
         cmd.add("/ve");
      } else {
         cmd.add("/v");
         cmd.add(name);
      }
      Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
      ByteArrayOutputStream buf = new ByteArrayOutputStream();
      try (InputStream in = proc.getInputStream()) {
         in.transferTo(buf);
      }
      if (!proc.waitFor(3, TimeUnit.SECONDS)) {
         proc.destroyForcibly();
         return null;
      }
      if (proc.exitValue() != 0) {
         return null;
      }
      String out = buf.toString(Charset.defaultCharset());
      for (String line : out.split("\\R")) {
         int i = line.indexOf("REG_SZ");
         if (i < 0) {
            i = line.indexOf("REG_EXPAND_SZ");
            if (i >= 0) {
               return line.substring(i + "REG_EXPAND_SZ".length()).trim();
            }
            continue;
         }
         return line.substring(i + "REG_SZ".length()).trim();
      }
      return null;
   }
}
