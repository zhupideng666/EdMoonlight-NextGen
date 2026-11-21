package wtf.moonlight.music.core.player;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.Client;
import wtf.moonlight.util.misc.Platform;
import wtf.moonlight.util.net.MirrorDownload;

/**
 * FFmpeg / JavaCPP 本地库不再打进 jar（Windows 版约 26 MB，而且只有 Windows）：第一次放音乐时按当前平台从 Maven 镜像下载
 * javacpp-1.5.10-&lt;平台&gt;.jar 和 ffmpeg-6.1.1-1.5.10-&lt;平台&gt;.jar，校验 SHA-1 后加入模组的类路径，JavaCPP 照常从类路径解出本地库。
 *
 * <p>安卓启动器（FCL / Pojav 等）的 JVM 报告 os.name=Linux，但 libc 是 bionic，要用 android-* 版本；这里强制
 * org.bytedeco.javacpp.platform。缓存在 &lt;数据目录&gt;/natives。</p>
 */
public final class FFmpegNatives {
   private static final Logger LOGGER = LogManager.getLogger("EdMoonlight/FFmpeg");
   private static final String JAVACPP = "1.5.10";
   private static final String FFMPEG = "6.1.1-1.5.10";
   /** 平台 → {javacpp jar SHA-1, ffmpeg jar SHA-1}（repo1.maven.org 上的 .sha1）。 */
   private static final Map<String, String[]> SHA1 = Map.of(
      "windows-x86_64", new String[]{"74b7b5dffb083c2ca322ddbff86b710db95abf6b", "36756dcfedb5cda1f31e273d02c3246ca5cae611"},
      "linux-x86_64", new String[]{"3648159c3165fd41b65229e6c20e47a021b0d24b", "c1163b90f929ecb7645eb2fd5b1b37b7dbf7fd54"},
      "linux-arm64", new String[]{"4ed43f715b28bfe22c721b048d887f550eff5108", "ee36360a198bc74fdb56f8f5ead82850fef6444a"},
      "macosx-x86_64", new String[]{"86e917e54c8d9b903410edc865912f653eaa947a", "4e48df2da2887b462374a65a8be531a5818c1679"},
      "macosx-arm64", new String[]{"59a8dfe3ccd3dc501b50e9f5363abc2778874478", "366cbcf4319462092cae87ec7a3fbff4eb1e17be"},
      "android-arm64", new String[]{"ab5d3badd1f79925ad858ada6f500915ea3b58b6", "6c91edd05ebe3490e8f0032b7dfda41dcc08b54c"},
      "android-x86_64", new String[]{"70e7f6862d92d4fa915b6fcb20779ab7ef5a1136", "570f61f9184abaca278389e6bf7ab1aa2d4b56f8"}
   );
   private static final String[] REPOS = {
      "https://maven.aliyun.com/repository/public/",
      "https://repo.huaweicloud.com/repository/maven/",
      "https://repo1.maven.org/maven2/"
   };
   /** 两个 jar 的下载进度（启动下载界面读）；预计大小在拿到 Content-Length 前用 */
   public static final wtf.moonlight.util.net.MirrorDownload.Progress JAVACPP_PROGRESS = new wtf.moonlight.util.net.MirrorDownload.Progress(500_000L);
   public static final wtf.moonlight.util.net.MirrorDownload.Progress FFMPEG_PROGRESS = new wtf.moonlight.util.net.MirrorDownload.Progress(22_000_000L);
   private static volatile Throwable failure;
   private static volatile boolean ready;

   private FFmpegNatives() {
   }

   /** 在第一次碰 FFmpeg 类之前调用（音频线程，可能下载约 25 MB）。失败时抛出，音乐功能随之禁用。 */
   public static synchronized void ensure() throws Throwable {
      if (ready) {
         return;
      }

      if (failure != null) {
         throw failure;
      }

      try {
         String platform = platform();
         String[] sha = SHA1.get(platform);
         if (sha == null) {
            throw new UnsupportedOperationException("FFmpeg natives are not available for " + platform);
         }

         if (platform.startsWith("android")) {
            System.setProperty("org.bytedeco.javacpp.platform", platform);
            // android-* 的本地库在 jar 的 lib/<abi>/ 下（给 APK 打包用），JavaCPP 只有 pathsFirst 才会去
            // platform.library.path 里找，否则直接 System.loadLibrary 失败（no jniavutil in java.library.path）
            System.setProperty("org.bytedeco.javacpp.pathsFirst", "true");
         }

         File dir = dir();
         // JavaCPP 默认解到 ~/.javacpp/cache；安卓上 user.home 不一定可写，
         // 而且 /storage/emulated/0 挂载为 noexec，.so 必须解到应用私有目录才能 System.load
         System.setProperty("org.bytedeco.javacpp.cachedir", cacheDir(dir, platform).getAbsolutePath());
         Path[] jars = download(platform, sha);
         Path javacpp = jars[0];
         Path ffmpeg = jars[1];
         FabricLauncherBase.getLauncher().addToClassPath(javacpp);
         FabricLauncherBase.getLauncher().addToClassPath(ffmpeg);
         if (platform.startsWith("android")) {
            forcePathsFirst();
         }

         ready = true;
         LOGGER.info("FFmpeg natives for {} ready", platform);
      } catch (java.io.IOException e) {
         throw e;
      } catch (Throwable t) {
         failure = t;
         throw t;
      }
   }

   private static File dir() {
      return new File(Client.INSTANCE.getMainDir(), "natives");
   }

   /** JavaCPP 解压 .so 的目录。安卓：应用私有目录（/data/...），外部存储不能加载本地库。 */
   private static File cacheDir(File dir, String platform) {
      File fallback = new File(dir, "cache");
      if (!platform.startsWith("android")) {
         return fallback;
      }

      List<String> candidates = new java.util.ArrayList<>();
      candidates.add(System.getProperty("java.io.tmpdir"));
      candidates.add(System.getenv("TMPDIR"));
      // java.home 形如 /data/user/0/com.tungsten.fcl/app_runtime/java/jre25 → 取应用数据根目录
      java.util.regex.Pattern appRoot = java.util.regex.Pattern.compile("^(/data/(?:user/\\d+|data)/[^/]+)");
      for (String p : new String[]{System.getProperty("java.home"), System.getProperty("user.home"), System.getProperty("java.library.path")}) {
         if (p != null) {
            java.util.regex.Matcher m = appRoot.matcher(p);
            if (m.find()) {
               candidates.add(m.group(1) + "/cache");
               candidates.add(m.group(1) + "/files");
            }
         }
      }

      for (String c : candidates) {
         if (c == null || c.isBlank() || !c.startsWith("/data/")) {
            continue;
         }

         File f = new File(c, "edmoonlight-javacpp");
         if ((f.isDirectory() || f.mkdirs()) && f.canWrite()) {
            LOGGER.info("JavaCPP cache dir: {}", f);
            return f;
         }
      }

      LOGGER.warn("No app-private dir found for JavaCPP cache, using {} (may be noexec)", fallback);
      return fallback;
   }

   /** Loader 若在设置系统属性前已初始化，pathsFirst 静态字段不会再读属性，这里直接改字段。 */
   private static void forcePathsFirst() {
      try {
         Class<?> loader = Class.forName("org.bytedeco.javacpp.Loader", true, FFmpegNatives.class.getClassLoader());
         java.lang.reflect.Field f = loader.getDeclaredField("pathsFirst");
         f.setAccessible(true);
         f.setBoolean(null, true);
      } catch (Throwable t) {
         LOGGER.warn("Could not force JavaCPP pathsFirst", t);
      }
   }

   /** 当前平台有没有可下载的本地库。 */
   public static boolean supported() {
      return SHA1.containsKey(platform());
   }

   /** 两个 jar 都已在缓存里（内容在 ensure 时再校验）。 */
   public static boolean cached() {
      String platform = platform();
      File dir = dir();
      return new File(dir, "javacpp-" + JAVACPP + "-" + platform + ".jar").isFile() && new File(dir, "ffmpeg-" + FFMPEG + "-" + platform + ".jar").isFile();
   }

   /** 只下载（启动下载界面用），不加载。 */
   public static synchronized void download() throws Exception {
      String platform = platform();
      String[] sha = SHA1.get(platform);
      if (sha == null) {
         throw new UnsupportedOperationException("FFmpeg natives are not available for " + platform);
      }

      download(platform, sha);
   }

   private static synchronized Path[] download(String platform, String[] sha) throws Exception {
      File dir = dir();
      Path javacpp = fetch(dir, "org/bytedeco/javacpp/" + JAVACPP + "/", "javacpp-" + JAVACPP + "-" + platform + ".jar", sha[0], JAVACPP_PROGRESS);
      Path ffmpeg = fetch(dir, "org/bytedeco/ffmpeg/" + FFMPEG + "/", "ffmpeg-" + FFMPEG + "-" + platform + ".jar", sha[1], FFMPEG_PROGRESS);
      return new Path[]{javacpp, ffmpeg};
   }

   private static Path fetch(File dir, String repoPath, String name, String sha1, wtf.moonlight.util.net.MirrorDownload.Progress progress) throws Exception {
      String custom = System.getProperty("moonlight.mavenMirror");
      List<String> urls = new java.util.ArrayList<>();
      if (custom != null && !custom.isBlank()) {
         urls.add((custom.endsWith("/") ? custom : custom + "/") + repoPath + name);
      }

      for (String repo : REPOS) {
         urls.add(repo + repoPath + name);
      }

      return MirrorDownload.fetch(dir.toPath().resolve(name), "SHA-1", sha1, urls, progress);
   }

   static String platform() {
      String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
      String a = arch.startsWith("aarch64") || arch.startsWith("arm64") || arch.startsWith("armv8") ? "arm64"
         : arch.equals("amd64") || arch.equals("x86_64") || arch.equals("x86-64") || arch.equals("x64") ? "x86_64"
         : arch;
      String os = Platform.isAndroid() ? "android" : Platform.isWindows() ? "windows" : Platform.isMac() ? "macosx" : "linux";
      return os + "-" + a;
   }
}
