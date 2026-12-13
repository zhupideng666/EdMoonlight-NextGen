package wtf.moonlight.gui.font;

import java.awt.Font;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.Client;
import wtf.moonlight.util.net.MirrorDownload;

/**
 * 大的中文字体不再打进 jar：先找下载缓存，再找设备里已有的同款字体，都没有就后台下载，下载期间用设备自带的中文字体顶上。
 *
 * <p>缓存在 &lt;数据目录&gt;/fonts。镜像可以用 -Dmoonlight.fontMirror=https://host/path/ 加在最前面（文件名同 {@link Remote#file}）。</p>
 */
public final class FontSources {
   private static final Logger LOGGER = LogManager.getLogger("EdMoonlight/Fonts");
  /** 保底的中文字体（Classic 的 MiSans-Edit），所有平台都有。 */
   static final String BUNDLED_CJK = "classic/font";

  /** 从 npm 包 source-han-sans-cn@1.0.0 下载（Adobe 官方 SubsetOTF CN，SIL OFL）。哈希 = npm integrity。 */
   public record Remote(String file, String label, long size, String sha512) {
      List<String> urls() {
         List<String> urls = new ArrayList<>();
         String custom = System.getProperty("moonlight.fontMirror");
         if (custom != null && !custom.isBlank()) {
            urls.add((custom.endsWith("/") ? custom : custom + "/") + this.file);
         }

         for (String base : new String[]{
            "https://testingcf.jsdelivr.net/npm/source-han-sans-cn@1.0.0/",
            "https://fastly.jsdelivr.net/npm/source-han-sans-cn@1.0.0/",
            "https://unpkg.com/source-han-sans-cn@1.0.0/",
            "https://cdn.jsdelivr.net/npm/source-han-sans-cn@1.0.0/"
         }) {
            urls.add(base + this.file);
         }

         return urls;
      }
   }

  /**
  * 不随 jar 打包的字体。
  *
  * @param systemNames 设备上同款字体的名字（AWT 全名，不区分大小写）
  * @param systemFiles 设备上同款字体文件的绝对路径（安卓 / Linux，AWT 不一定认得系统字体）
  * @param remote 可以下载的来源，没有就只用设备字体
  * @param bold 退回到通用中文字体时是否加粗
  */
   public record Spec(List<String> systemNames, List<String> systemFiles, Remote remote, boolean bold) {
   }

   public static final Remote SHS_REGULAR = new Remote(
      "SourceHanSansCN-Regular.otf", "Source Han Sans Regular", 8800680L,
      "7183e82cadb075c0f9557a85112b13d9ec18f0f0a9ef8befce8eb7e2ca535c4080493df270ed3b79a806408678c54165e9e418abda952b12c97e025324a7459d"
   );
   public static final Remote SHS_MEDIUM = new Remote(
      "SourceHanSansCN-Medium.otf", "Source Han Sans Medium", 8812324L,
      "69040068d822f49117a26dd8cd6af182c08164804755f3f6ac12247792b9e33a9f5bbb064b753fd2e903f404947dbcd66299511ef1ec5037700f9f0999510728"
   );
   public static final Remote SHS_BOLD = new Remote(
      "SourceHanSansCN-Bold.otf", "Source Han Sans Bold", 9036076L,
      "c5857ca924a5ca440af875605fe70e69ebc009a3994b4d9358a828bdf0088f77ab56116deefa54ce8abd4dce7288d4d353e83dff8f727c54cea0bbc2c1b6c928"
   );

  // 公共 CDN 单连接限速约 140 KB/s，几个字体并行下
   private static final ExecutorService DOWNLOADS = Executors.newFixedThreadPool(3, r -> {
      Thread t = new Thread(r, "EdMoonlight font download");
      t.setDaemon(true);
      t.setPriority(Thread.MIN_PRIORITY);
      return t;
   });
  /** 每个下载只跑一次；启动下载界面和第一次使用共用同一个结果。 */
   private static final Map<Remote, CompletableFuture<Font>> PENDING = new ConcurrentHashMap<>();
   private static volatile Font cjkRegular;
   private static volatile Font cjkBold;

   private FontSources() {
   }

  /**
  * 立即能用的字体（缓存 / 设备同款 / 通用中文字体）。如果只能先用通用中文字体顶着，返回值的 provisional 为 true，
  * 并在后台下载，下载好后在渲染线程调用 onReady。
  */
   static Resolved resolve(String key, Spec spec, Consumer<Font> onReady) {
      if (spec.remote() != null) {
         Font cached = loadFile(cacheFile(spec.remote()).toFile(), null);
         if (cached != null) {
            return new Resolved(cached, false);
         }
      }

      Font system = findSystem(spec.systemNames(), spec.systemFiles());
      if (system != null) {
         LOGGER.info("Font {}: using device font {}", key, system.getFontName());
         return new Resolved(system, false);
      }

      Font fallback = cjkFallbackBase(spec.bold());
      if (spec.remote() != null) {
         download(spec.remote()).thenAccept(font -> {
            if (font != null) {
               net.minecraft.client.Minecraft.getInstance().execute(() -> onReady.accept(font));
            } else {
               LOGGER.warn("Font {} could not be downloaded; keeping device CJK font {}", key, fallback.getFontName());
            }
         });
      }

      return new Resolved(fallback, spec.remote() != null);
   }

   private static final Map<Remote, MirrorDownload.Progress> PROGRESS = new ConcurrentHashMap<>();

   public static MirrorDownload.Progress progress(Remote remote) {
      return PROGRESS.computeIfAbsent(remote, r -> new MirrorDownload.Progress(r.size()));
   }

  /** 已经下好（缓存里有这个文件；内容在加载时再校验）。 */
   public static boolean cached(Remote remote) {
      return Files.isRegularFile(cacheFile(remote));
   }

  /** 下载并解析；同一个字体只下一次。失败时结果为 null，之后再调用会重新下载。 */
   public static CompletableFuture<Font> download(Remote remote) {
      return PENDING.compute(remote, (r, old) -> old != null && !(old.isDone() && old.getNow(null) == null) ? old
         : CompletableFuture.supplyAsync(() -> {
            try {
               return loadFile(MirrorDownload.fetch(cacheFile(r), "SHA-512", r.sha512(), r.urls(), progress(r)).toFile(), null);
            } catch (Exception e) {
               LOGGER.warn("Font download of {} failed", r.file(), e);
               return null;
            }
         }, DOWNLOADS));
   }

   record Resolved(Font font, boolean provisional) {
   }

   static Path cacheFile(Remote remote) {
      return new File(Client.INSTANCE.getMainDir(), "fonts").toPath().resolve(remote.file());
   }

  /** 字号 1 的设备中文字体，给 FontRenderer 当缺字回退，也给下载中的字体当替身。 */
   public static Font cjkFallbackBase(boolean bold) {
      Font f = bold ? cjkBold : cjkRegular;
      if (f != null) {
         return f;
      }

      f = findSystem(
         bold
            ? List.of("Microsoft YaHei Bold", "微软雅黑 Bold", "PingFang SC Semibold", "Noto Sans CJK SC Bold", "Source Han Sans SC Bold")
            : List.of("Microsoft YaHei", "微软雅黑", "PingFang SC", "PingFang SC Regular", "Noto Sans CJK SC", "Noto Sans CJK SC Regular", "Source Han Sans SC"),
         List.of(
            "/system/fonts/NotoSansCJK-Regular.ttc",
            "/system/fonts/NotoSansSC-Regular.otf",
            "/system/fonts/SourceHanSansSC-Regular.otf",
            "/system/fonts/MiSansVF.ttf",
            "/system/fonts/HarmonyOS_Sans_SC.ttf",
            "/system/fonts/HarmonyOSHMSansSC-Regular.ttf",
            "/system/fonts/DroidSansFallback.ttf",
            "/system/fonts/DroidSansFallbackFull.ttf",
            "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
            "/usr/share/fonts/noto-cjk/NotoSansCJK-Regular.ttc",
            "/usr/share/fonts/truetype/wqy/wqy-microhei.ttc",
            "/usr/share/fonts/wenquanyi/wqy-microhei/wqy-microhei.ttc"
         )
      );
      if (f == null) {
         try (InputStream in = Client.class.getResourceAsStream("/assets/" + Client.RESOURCE_ID + "/font/" + BUNDLED_CJK + ".ttf")) {
            f = Font.createFont(Font.TRUETYPE_FONT, in);
         } catch (Exception e) {
            LOGGER.error("Bundled CJK font missing", e);
            f = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
         }
      }

      if (bold && !f.getFontName().toLowerCase(Locale.ROOT).contains("bold")) {
         f = f.deriveFont(Font.BOLD);
      }

      if (bold) {
         cjkBold = f;
      } else {
         cjkRegular = f;
      }

      return f;
   }

   static Font findSystem(List<String> names, List<String> files) {
  // 先按字体全名精确匹配（避免按家族名拿到别的字重），再按家族名
      for (int pass = 0; pass < 2; pass++) {
         for (String name : names) {
            try {
               Font f = new Font(name, Font.PLAIN, 1);
  // 没有这个字体时 AWT 给的是 Dialog，名字对不上
               boolean match = pass == 0
                  ? f.getFontName(Locale.ROOT).equalsIgnoreCase(name) || f.getFontName().equalsIgnoreCase(name)
                  : f.getFamily(Locale.ROOT).equalsIgnoreCase(name) || f.getFamily().equalsIgnoreCase(name);
               if (match && f.canDisplay('中')) {
                  return f;
               }
            } catch (Throwable ignored) {
            }
         }
      }

      for (String path : files) {
         File file = new File(path);
         if (file.isFile()) {
            Font f = loadFile(file, "SC");
            if (f != null && f.canDisplay('中')) {
               return f;
            }
         }
      }

      return null;
   }

  /** 读 TTF/OTF/TTC；TTC 里优先选名字含 prefer 的那个（Noto CJK 的 SC）。 */
   private static Font loadFile(File file, String prefer) {
      if (!file.isFile()) {
         return null;
      }

      try {
         Font[] fonts = Font.createFonts(file);
         if (fonts.length == 0) {
            return null;
         }

         if (prefer != null && fonts.length > 1) {
            for (Font f : fonts) {
               if (f.getFontName(Locale.ROOT).contains(" " + prefer) && f.canDisplay('中')) {
                  return f;
               }
            }
         }

         return fonts[0];
      } catch (Throwable t) {
         LOGGER.warn("Unreadable font file {}: {}", file, t.toString());
         return null;
      }
   }
}
