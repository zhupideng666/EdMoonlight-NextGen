package wtf.moonlight.auth;

import wtf.moonlight.util.JsonUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Encrypted storage of the website token ({@link SecretBox}: DPAPI on Windows, AES-GCM elsewhere). Passwords are
 * never stored.
 *
 * File: {@code <data>/auth/session.dat}, JSON {@code {"v":1,"scheme":"dpapi|aes-gcm","data":"base64"}}; the sealed
 * payload is {@code {"token":..,"username":..}}. A file that cannot be decrypted is treated as "not signed in".
 */
final class TokenStore {
   private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/Auth");
   private static final byte[] ENTROPY = "EdMoonlight-NextGen/auth/v1".getBytes(StandardCharsets.UTF_8);

   record Session(String token, String username) {
   }

   private final Path file;
   private final Path legacyIrcFile;

   TokenStore(Path dataDir) {
      this.file = dataDir.resolve("auth").resolve("session.dat");
      this.legacyIrcFile = dataDir.resolve("irc").resolve("account.json");
   }

   Path file() {
      return this.file;
   }

  /** Stored session, or null. Migrates the old plaintext irc/account.json once. */
   Session load() {
      Session s = this.read();
      if (s == null) {
         s = this.migrateLegacy();
      }
      return s;
   }

   private Session read() {
      if (!Files.isRegularFile(this.file)) {
         return null;
      }
      try {
         JsonObject o = JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8)).getAsJsonObject();
         String scheme = JsonUtil.str(o, "scheme");
         byte[] sealed = Base64.getDecoder().decode(JsonUtil.str(o, "data"));
         byte[] plain = SecretBox.open(scheme, sealed, ENTROPY);
         JsonObject p = JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
         String token = JsonUtil.str(p, "token");
         return token.isEmpty() ? null : new Session(token, JsonUtil.str(p, "username"));
      } catch (Exception | LinkageError e) {
  // other machine / other OS user / corrupted: forget it, the user signs in again
         LOGGER.warn("[Auth] Stored session in {} could not be read ({}); signing in again is required", this.file, e.toString());
         return null;
      }
   }

   void save(Session session) {
      JsonObject p = new JsonObject();
      p.addProperty("token", session.token());
      p.addProperty("username", session.username());
      byte[] plain = p.toString().getBytes(StandardCharsets.UTF_8);
      try {
         SecretBox.Sealed box = SecretBox.seal(plain, ENTROPY);
         String scheme = box.scheme();
         byte[] sealed = box.data();
         JsonObject o = new JsonObject();
         o.addProperty("v", 1);
         o.addProperty("scheme", scheme);
         o.addProperty("data", Base64.getEncoder().encodeToString(sealed));
         Files.createDirectories(this.file.getParent());
         Path tmp = this.file.resolveSibling("session.dat.tmp");
         Files.writeString(tmp, o.toString(), StandardCharsets.UTF_8);
         try {
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
         }
         LOGGER.info("[Auth] Session saved ({})", scheme);
      } catch (Exception | LinkageError e) {
  // not fatal: the user stays signed in for this launch and signs in again next time
         LOGGER.warn("[Auth] Could not save the session: {}", e.toString());
      } finally {
         java.util.Arrays.fill(plain, (byte)0);
      }
   }

   void clear() {
      try {
         Files.deleteIfExists(this.file);
      } catch (IOException e) {
         LOGGER.warn("[Auth] Could not delete {}: {}", this.file, e.toString());
      }
   }

  /** Older builds kept the IRC token in plain text; move it into the encrypted store and delete the old file. */
   private Session migrateLegacy() {
      if (!Files.isRegularFile(this.legacyIrcFile)) {
         return null;
      }
      try {
         JsonObject o = JsonParser.parseString(Files.readString(this.legacyIrcFile, StandardCharsets.UTF_8)).getAsJsonObject();
         String token = JsonUtil.str(o, "token");
         Session s = token.isEmpty() ? null : new Session(token, JsonUtil.str(o, "username"));
         if (s != null) {
            this.save(s);
         }
         Files.deleteIfExists(this.legacyIrcFile);
         LOGGER.info("[Auth] Migrated the plaintext irc/account.json into the encrypted store");
         return s;
      } catch (Exception e) {
         LOGGER.warn("[Auth] Could not migrate {}: {}", this.legacyIrcFile, e.toString());
         return null;
      }
   }

   static boolean isWindows() {
      return SecretBox.isWindows();
   }
}
