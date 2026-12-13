package wtf.moonlight.auth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Local encryption of secrets at rest (website token, Microsoft alt tokens).
 *
 * <ul>
 *  <li>Windows: DPAPI ({@code CryptProtectData}, through the JNA that Minecraft ships). Only the same Windows user on
 *  the same machine can decrypt it; copying the file elsewhere makes it unreadable.</li>
 *  <li>Other systems: AES-256-GCM with a random key in {@code ~/.edmoonlight/auth.key} (mode 600). This keeps the
 *  secret out of the game folder (shared instances, config screenshots), but another process of the same OS user
 *  can read both files.</li>
 * </ul>
 *
 * {@code entropy} separates purposes: a blob sealed for one purpose does not open for another. No Minecraft classes.
 */
public final class SecretBox {
   public static final String DPAPI = "dpapi";
   public static final String AES_GCM = "aes-gcm";
  /** Prefix of {@link #sealString} output: {@code enc1:<scheme>:<base64>}. */
   private static final String PREFIX = "enc1:";

   private SecretBox() {
   }

   public record Sealed(String scheme, byte[] data) {
   }

   public static boolean isWindows() {
      return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
   }

   public static Sealed seal(byte[] plain, byte[] entropy) throws GeneralSecurityException, IOException {
      return isWindows() ? new Sealed(DPAPI, Dpapi.protect(plain, entropy)) : new Sealed(AES_GCM, AesGcm.seal(plain, entropy));
   }

   public static byte[] open(String scheme, byte[] sealed, byte[] entropy) throws GeneralSecurityException, IOException {
      return switch (scheme) {
         case DPAPI -> Dpapi.unprotect(sealed, entropy);
         case AES_GCM -> AesGcm.open(sealed, entropy);
         default -> throw new IOException("unknown scheme " + scheme);
      };
   }

  /** One string as {@code enc1:<scheme>:<base64>}; empty stays empty. */
   public static String sealString(String plain, byte[] entropy) throws GeneralSecurityException, IOException {
      if (plain == null || plain.isEmpty()) {
         return "";
      }
      byte[] p = plain.getBytes(StandardCharsets.UTF_8);
      try {
         Sealed s = seal(p, entropy);
         return PREFIX + s.scheme() + ":" + Base64.getEncoder().encodeToString(s.data());
      } finally {
         java.util.Arrays.fill(p, (byte)0);
      }
   }

   public static boolean isSealed(String value) {
      return value != null && value.startsWith(PREFIX);
   }

  /** Reverse of {@link #sealString}. Throws when the value was sealed by another user / machine or is damaged. */
   public static String openString(String value, byte[] entropy) throws GeneralSecurityException, IOException {
      if (value == null || value.isEmpty()) {
         return "";
      }
      if (!isSealed(value)) {
         throw new IOException("not a sealed value");
      }
      int colon = value.indexOf(':', PREFIX.length());
      if (colon < 0) {
         throw new IOException("malformed sealed value");
      }
      String scheme = value.substring(PREFIX.length(), colon);
      byte[] sealed = Base64.getDecoder().decode(value.substring(colon + 1));
      return new String(open(scheme, sealed, entropy), StandardCharsets.UTF_8);
   }

  /** Kept in its own class so non-Windows systems never load the JNA Win32 bindings. */
   private static final class Dpapi {
      static byte[] protect(byte[] data, byte[] entropy) {
         return com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(data, entropy, 0, "EdMoonlight", null);
      }

      static byte[] unprotect(byte[] data, byte[] entropy) {
         return com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(data, entropy, 0, null);
      }
   }

   private static final class AesGcm {
      private static final SecureRandom RANDOM = new SecureRandom();

      static byte[] seal(byte[] plain, byte[] aad) throws GeneralSecurityException, IOException {
         byte[] iv = new byte[12];
         RANDOM.nextBytes(iv);
         Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
         c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key(), "AES"), new GCMParameterSpec(128, iv));
         c.updateAAD(aad);
         byte[] body = c.doFinal(plain);
         byte[] out = new byte[iv.length + body.length];
         System.arraycopy(iv, 0, out, 0, iv.length);
         System.arraycopy(body, 0, out, iv.length, body.length);
         return out;
      }

      static byte[] open(byte[] sealed, byte[] aad) throws GeneralSecurityException, IOException {
         if (sealed.length < 12 + 16) {
            throw new IOException("sealed value too short");
         }
         Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
         c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key(), "AES"), new GCMParameterSpec(128, sealed, 0, 12));
         c.updateAAD(aad);
         return c.doFinal(sealed, 12, sealed.length - 12);
      }

      private static synchronized byte[] key() throws IOException {
         Path dir = Path.of(System.getProperty("user.home"), ".edmoonlight");
         Path key = dir.resolve("auth.key");
         if (Files.isRegularFile(key)) {
            byte[] k = Files.readAllBytes(key);
            if (k.length == 32) {
               return k;
            }
         }
         byte[] k = new byte[32];
         RANDOM.nextBytes(k);
         Files.createDirectories(dir);
         Files.write(key, k);
         try {
            Files.setPosixFilePermissions(key, PosixFilePermissions.fromString("rw-------"));
         } catch (UnsupportedOperationException ignored) {
  // non-POSIX file system
         }
         return k;
      }
   }
}
