// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 网易云 weapi 请求加密（只实现 weapi）：
 * params = AES-128-CBC(AES-128-CBC(json, presetKey), secKey)，两轮都用固定 IV 0102030405060708、PKCS5、Base64；
 * encSecKey = RSA(反转后的 secKey)，无填充，BigInteger.modPow，补齐到 256 位十六进制。
 */
public final class NeteaseCrypto {
   static final String PRESET_KEY = "0CoJUm6Qyw8W8jud";
   static final String IV = "0102030405060708";
   static final BigInteger PUB_EXP = new BigInteger("010001", 16);
   static final BigInteger MODULUS = new BigInteger(
      "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7",
      16
   );
   private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
   private static final SecureRandom RANDOM = new SecureRandom();

   private NeteaseCrypto() {
   }

  /** weapi 表单：params / encSecKey。 */
   public static Map<String, String> weapi(String json) {
      return weapi(json, randomKey());
   }

   static Map<String, String> weapi(String json, String secKey) {
      Map<String, String> form = new LinkedHashMap<>();
      form.put("params", aesCbcBase64(aesCbcBase64(json, PRESET_KEY), secKey));
      form.put("encSecKey", rsaHex(secKey));
      return form;
   }

   static String aesCbcBase64(String text, String key) {
      try {
         Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
         cipher.init(
            Cipher.ENCRYPT_MODE,
            new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "AES"),
            new IvParameterSpec(IV.getBytes(StandardCharsets.UTF_8))
         );
         return Base64.getEncoder().encodeToString(cipher.doFinal(text.getBytes(StandardCharsets.UTF_8)));
      } catch (GeneralSecurityException e) {
         throw new IllegalStateException("AES unavailable", e);
      }
   }

   static String rsaHex(String secKey) {
      byte[] reversed = new StringBuilder(secKey).reverse().toString().getBytes(StandardCharsets.UTF_8);
      String hex = new BigInteger(1, reversed).modPow(PUB_EXP, MODULUS).toString(16);
      return "0".repeat(Math.max(0, 256 - hex.length())) + hex;
   }

   static String randomKey() {
      StringBuilder sb = new StringBuilder(16);
      for (int i = 0; i < 16; i++) {
         sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
      }

      return sb.toString();
   }
}
