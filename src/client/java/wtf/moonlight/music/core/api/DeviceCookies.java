// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import wtf.moonlight.music.core.util.AtomicFiles;

/**
 * 匿名设备 cookie：浏览器第一次访问 music.163.com 就会有的那几项（_ntes_nuid / NMTID / WNMCID 等），全部本地随机生成，不含任何账号信息。
 * 网易云风控会拒绝不带这些的请求（扫码 unikey 返回 -462「网络环境存在风险」）。
 * 不能再加 os=pc：网页指纹 + 自称 PC 客户端是矛盾组合，同样会被判 -462（2026-10 实测）。
 * 生成一次后落盘复用：每次启动都换一套设备标识反而更像异常流量。
 */
public final class DeviceCookies {
   private static final SecureRandom RANDOM = new SecureRandom();
   private static final Gson GSON = new Gson();
   private static final Type MAP_TYPE = new TypeToken<Map<String, String>>() {
   }.getType();
   private static final String LETTERS = "abcdefghijklmnopqrstuvwxyz";

   private DeviceCookies() {
   }

  /** 读 file；不存在或损坏就生成一套新的并保存（保存失败也返回生成的值，只是下次启动会换）。file 为 null 时只生成不保存。 */
   public static Map<String, String> loadOrCreate(Path file) {
      if (file != null && Files.isRegularFile(file)) {
         try {
            Map<String, String> saved = GSON.fromJson(new String(Files.readAllBytes(file), StandardCharsets.UTF_8), MAP_TYPE);
  // 旧版本生成的带 os=pc，那一套会被风控拒绝：视为无效重新生成
            if (saved != null && saved.containsKey("_ntes_nuid") && saved.containsKey("NMTID") && !saved.containsKey("os")) {
               return new TreeMap<>(saved);
            }
         } catch (IOException | JsonParseException ignored) {
         }
      }

      Map<String, String> fresh = generate();
      if (file != null) {
         try {
            AtomicFiles.write(file, GSON.toJson(fresh).getBytes(StandardCharsets.UTF_8));
         } catch (IOException ignored) {
         }
      }

      return fresh;
   }

   static Map<String, String> generate() {
      long now = System.currentTimeMillis();
      String nuid = hex(16);
      StringBuilder wnm = new StringBuilder();
      for (int i = 0; i < 6; i++) {
         wnm.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
      }

      Map<String, String> c = new LinkedHashMap<>();
      c.put("_ntes_nuid", nuid);
      c.put("_ntes_nnid", nuid + "," + now);
      c.put("NMTID", "00O" + hex(10));
      c.put("WNMCID", wnm + "." + now + ".01.0");
      c.put("WEVNSM", "1.0.0");
      c.put("__remember_me", "true");
      return new TreeMap<>(c);
   }

  /** PC 客户端的额外 cookie；deviceId 由 _ntes_nuid 派生，同一台机器始终一致，不用另外存。 */
   public static Map<String, String> pcClient(Map<String, String> device) {
      Map<String, String> c = new TreeMap<>();
      c.put("os", "pc");
      c.put("osver", "Microsoft-Windows-10-Professional-build-19045-64bit");
      c.put("appver", "3.1.17.204416");
      c.put("channel", "netease");
      String nuid = device.getOrDefault("_ntes_nuid", "");
      c.put("deviceId", nuid.isEmpty() ? hex(16).toUpperCase() : nuid.toUpperCase());
      return c;
   }

   private static String hex(int bytes) {
      byte[] b = new byte[bytes];
      RANDOM.nextBytes(b);
      return HexFormat.of().formatHex(b);
   }
}
