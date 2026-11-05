// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.auth;



import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import wtf.moonlight.music.core.util.AtomicFiles;

/**
 * 登录 cookie 的本地加密存储：AES-256-GCM，密钥由「用户名 + 主机名」与随机盐经 PBKDF2 派生。
 * 能防止把文件拷到别的机器直接用；防不住本机上以同一用户运行的恶意程序。
 */
public final class SessionStore {
   private static final byte[] MAGIC = "MLS1".getBytes(StandardCharsets.US_ASCII);
   private static final int NONCE_LEN = 12;
   private static final int ITERATIONS = 100_000;
   private static final SecureRandom RANDOM = new SecureRandom();
   private static final Gson GSON = new Gson();
   private static final Type MAP_TYPE = new TypeToken<Map<String, String>>() {
   }.getType();
   private final Path file;
   private final Path saltFile;
   private final String secret;
   private final AtomicFiles.Hook hook;
   private SecretKey key;

   public SessionStore(Path dir) {
      this(dir, defaultSecret(), AtomicFiles.NONE);
   }

   SessionStore(Path dir, String secret, AtomicFiles.Hook hook) {
      this.file = dir.resolve("session.dat");
      this.saltFile = dir.resolve("session.salt");
      this.secret = secret;
      this.hook = hook;
   }

   static String defaultSecret() {
      return "moonlight-music|" + System.getProperty("user.name", "") + "|" + Objects.requireNonNullElse(System.getenv("COMPUTERNAME"), "");
   }

   public synchronized Map<String, String> load() {
      if (!Files.isRegularFile(this.file)) {
         return null;
      }

      try {
         byte[] all = Files.readAllBytes(this.file);
         if (all.length < MAGIC.length + NONCE_LEN + 16 || !Arrays.equals(Arrays.copyOf(all, MAGIC.length), MAGIC)) {
            return null;
         }

         Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
         cipher.init(Cipher.DECRYPT_MODE, this.key(), new GCMParameterSpec(128, all, MAGIC.length, NONCE_LEN));
         int offset = MAGIC.length + NONCE_LEN;
         byte[] plain = cipher.doFinal(all, offset, all.length - offset);
         Map<String, String> cookies = GSON.fromJson(new String(plain, StandardCharsets.UTF_8), MAP_TYPE);
         return cookies == null ? null : new TreeMap<>(cookies);
      } catch (IOException | GeneralSecurityException | JsonParseException e) {
         return null;
      }
   }

   public synchronized void save(Map<String, String> cookies) throws IOException {
      try {
         byte[] nonce = new byte[NONCE_LEN];
         RANDOM.nextBytes(nonce);
         Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
         cipher.init(Cipher.ENCRYPT_MODE, this.key(), new GCMParameterSpec(128, nonce));
         byte[] sealed = cipher.doFinal(GSON.toJson(new TreeMap<>(cookies)).getBytes(StandardCharsets.UTF_8));
         byte[] out = ByteBuffer.allocate(MAGIC.length + NONCE_LEN + sealed.length).put(MAGIC).put(nonce).put(sealed).array();
         AtomicFiles.write(this.file, out, this.hook);
      } catch (GeneralSecurityException e) {
         throw new IOException("encrypt failed", e);
      }
   }

   public synchronized void delete() throws IOException {
      Files.deleteIfExists(this.file);
   }

   private SecretKey key() throws GeneralSecurityException, IOException {
      if (this.key == null) {
         PBEKeySpec spec = new PBEKeySpec(this.secret.toCharArray(), this.salt(), ITERATIONS, 256);
         byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
         spec.clearPassword();
         this.key = new SecretKeySpec(raw, "AES");
      }

      return this.key;
   }

   private byte[] salt() throws IOException {
      if (Files.isRegularFile(this.saltFile)) {
         byte[] salt = Files.readAllBytes(this.saltFile);
         if (salt.length == 16) {
            return salt;
         }
      }

      byte[] salt = new byte[16];
      RANDOM.nextBytes(salt);
      AtomicFiles.write(this.saltFile, salt);
      return salt;
   }
}
