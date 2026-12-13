package wtf.moonlight.gui.font;

import com.google.common.base.Preconditions;
import it.unimi.dsi.fastutil.floats.Float2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.floats.Float2ObjectMap;
import java.awt.Font;
import java.io.InputStream;
import java.util.List;
import wtf.moonlight.Client;

public enum Fonts {
   interBold("inter/inter_bold"),
   interMedium("inter/inter_medium"),
   interRegular("inter/inter_regular"),
   interSemiBold("inter/inter_semibold"),
   MuseBold("museo-sans/museo_sans_cyrl_900"),
   MuseMedium("museo-sans/museo_sans_cyrl_500"),
   MuseSemiBold("museo-sans/museo_sans_cyrl_300"),
   psRegular("product-sans/regular"),
   psBold("product-sans/bold"),
   nursultan("others/nursultan"),
   Tahoma("others/exhi"),
   skeet("others/skeet"),
   noti("others/noti"),
   noti2("others/noti2"),
   session("others/session"),
   session2("others/session2"),
   neverlose("others/nlicon"),
   sfui("others/sfui"),
  // 思源黑体 CN（原来各 8 MB 打在 jar 里）：缓存 → 设备同款（安卓的 Noto Sans CJK 就是同一套字形）→ 后台下载
   Bold(new FontSources.Spec(
      List.of("Source Han Sans CN Bold", "Noto Sans CJK SC Bold", "Source Han Sans SC Bold"),
      List.of("/system/fonts/NotoSansCJK-Bold.ttc", "/system/fonts/NotoSansSC-Bold.otf", "/system/fonts/SourceHanSansSC-Bold.otf"),
      FontSources.SHS_BOLD, true)),
   Medium(new FontSources.Spec(
      List.of("Source Han Sans CN Medium", "Noto Sans CJK SC Medium", "Source Han Sans SC Medium"),
      List.of("/system/fonts/NotoSansCJK-Medium.ttc", "/system/fonts/NotoSansSC-Medium.otf"),
      FontSources.SHS_MEDIUM, false)),
   Regular(new FontSources.Spec(
      List.of("Source Han Sans CN Regular", "Source Han Sans CN", "Noto Sans CJK SC Regular", "Noto Sans CJK SC", "Source Han Sans SC"),
      List.of("/system/fonts/NotoSansCJK-Regular.ttc", "/system/fonts/NotoSansSC-Regular.otf", "/system/fonts/SourceHanSansSC-Regular.otf"),
      FontSources.SHS_REGULAR, false)),
   Icon("icon"),
   esp("esp"),
  // 思源宋体 SemiBold：没有引用，不再打包；有就用设备上的，没有就用通用中文字体加粗
   Semibold(new FontSources.Spec(
      List.of("Source Han Serif CN SemiBold", "Noto Serif CJK SC SemiBold", "Source Han Serif SC SemiBold"),
      List.of("/system/fonts/NotoSerifCJK-Regular.ttc"),
      null, true)),
   classic(FontSources.BUNDLED_CJK),
  // Classic 的 icont.ttf（FontManager.icontestFont*，通知图标 A/B/C/D）
   classicIcon("classic/icont"),
  // Classic 的 bold.ttf（FontManager.bold22 实际是 bold.ttf 18 号）
   classicBold("classic/bold"),
  // Edge：OneConfig 的 Fonts.BOLD（HarmonyOS Sans SC Black）与 FontManager.font（harmony.ttf）。没有公开下载源，
  // 设备上有（华为/荣耀）就用，没有就用通用中文字体
   harmonyBlack(new FontSources.Spec(
      List.of("HarmonyOS Sans SC Black", "HarmonyOS Sans SC Bold"),
      List.of("/system/fonts/HarmonyOS_Sans_SC_Black.ttf", "/system/fonts/HarmonyOS_Sans_SC_Bold.ttf"),
      null, true)),
   harmony(new FontSources.Spec(
      List.of("HarmonyOS Sans SC", "HarmonyOS Sans SC Regular"),
      List.of("/system/fonts/HarmonyOS_Sans_SC.ttf", "/system/fonts/HarmonyOS_Sans_SC_Regular.ttf", "/system/fonts/HarmonyOSHMSansSC-Regular.ttf"),
      null, false)),
  // Lumen：FontManager.regular* / opensans*（siyuan 思源黑体没有随源码提供，用 harmony 代替）
   lumenRegular("lumen/regular"),
   lumenOpenSans("lumen/opensans"),
  // Modern (NTE) Exhibition.ttf (ArrayList Modern style)
   modernExhibition("modern/exhibition"),
  // Sigma 5 Jello：Helvetica Neue Light / Medium（来自 Sigma-CN resources/font）
   jelloLight("jello/light"),
   jelloMedium("jello/medium"),
  // 苹方（10.8 MB，jar 里压着 8.3 MB）不再打包，和思源黑体一个做法：缓存 → 设备同款 → 后台下载。
  // Mac 上直接用系统苹方（和原来打包的字形同源），Windows / 安卓退到思源黑体 Regular（启动下载已覆盖），
  // 都没有时退到通用中文字体，与其余中文界面字体一致。
   quietName(new FontSources.Spec(
      List.of("PingFang SC", "PingFang SC Regular", "苹方-简", "Noto Sans CJK SC", "Source Han Sans CN"),
      List.of("/System/Library/Fonts/PingFang.ttc", "/System/Library/Fonts/Supplemental/PingFang.ttc",
         "/system/fonts/NotoSansCJK-Regular.ttc", "/system/fonts/NotoSansSC-Regular.otf",
         "/system/fonts/SourceHanSansSC-Regular.otf"),
      FontSources.SHS_REGULAR, false)),
  // 数字字体只有 0.8 MB，图标字体 0.2 MB，继续打包
   quietNumber("quiet/asta"),
   quietIcon("quiet/material"),
  // Edge：OneConfig Fonts.WQY（文泉驿微米黑），ArrayList / TargetHUD 用。Linux 上常有；否则用设备中文字体（雅黑/Noto 观感接近）
   wqy(new FontSources.Spec(
      List.of("WenQuanYi Micro Hei", "文泉驿微米黑"),
      List.of("/usr/share/fonts/truetype/wqy/wqy-microhei.ttc", "/usr/share/fonts/wenquanyi/wqy-microhei/wqy-microhei.ttc"),
      null, false));

  /** 打在 jar 里的 TTF（相对 assets/moonlight/font，不含扩展名）；不打包的字体为 null。 */
   private final String file;
   private final FontSources.Spec spec;
   private final Float2ObjectMap<FontRenderer> fontMap = new Float2ObjectOpenHashMap<>();
  /** 解析好的 TTF（字号 1）。Font.createFont 每次都要读整个 TTF 并写一份临时文件，每个字号都解析一次很浪费。 */
   private Font baseFont;

   private Fonts(String file) {
      this.file = file;
      this.spec = null;
   }

   private Fonts(FontSources.Spec spec) {
      this.file = null;
      this.spec = spec;
   }

  /** 启动时要下载的字体：没有缓存、设备上也没有同款的（只算界面实际用到的 Regular / Bold）。 */
   public static List<FontSources.Remote> missing() {
      List<FontSources.Remote> out = new java.util.ArrayList<>();
      for (Fonts f : new Fonts[]{Regular, Bold}) {
         if (!FontSources.cached(f.spec.remote()) && FontSources.findSystem(f.spec.systemNames(), f.spec.systemFiles()) == null) {
            out.add(f.spec.remote());
         }
      }

      return out;
   }

   public FontRenderer get(float size) {
      return this.get(size, true);
   }

   public FontRenderer get(float size, boolean antiAlias) {
      return this.fontMap.computeIfAbsent(size, font -> {
         try {
            return new FontRenderer(this.base().deriveFont(0, size), antiAlias);
         } catch (Exception var5) {
            throw new RuntimeException("Unable to load font: " + this, var5);
         }
      });
   }

  /** 按任意 TTF 路径创建（同一枚举的文件会复用已解析的字体）。 */
   public FontRenderer create(String file, float size, boolean antiAlias) {
      try {
         Font base = file.equals(this.file) ? this.base() : readBundled(file);
         return new FontRenderer(base.deriveFont(0, size), antiAlias);
      } catch (Exception var9) {
         throw new RuntimeException("Failed to create font", var9);
      }
   }

   private Font base() throws Exception {
      if (this.baseFont != null) {
         return this.baseFont;
      }

      if (this.file != null) {
         this.baseFont = readBundled(this.file);
      } else {
         FontSources.Resolved r = FontSources.resolve(this.name(), this.spec, this::replace);
         this.baseFont = r.font();
      }

      return this.baseFont;
   }

  /** 下载完成（渲染线程）：换成正确字体，旧的字形纹理释放掉，下一帧调用方重新取到新渲染器。 */
   private void replace(Font font) {
      this.baseFont = font;
      for (FontRenderer r : this.fontMap.values()) {
         r.dispose();
      }

      this.fontMap.clear();
      Client.LOGGER.info("Font {} ready: {}", this.name(), font.getFontName());
   }

  /** 当前实际用的字体全名（诊断 / gametest）。 */
   public String fontName() {
      try {
         return this.base().getFontName(java.util.Locale.ROOT);
      } catch (Exception e) {
         return "error: " + e;
      }
   }

   private static Font readBundled(String file) throws Exception {
      try (InputStream in = Preconditions.checkNotNull(
            Client.class.getResourceAsStream("/assets/" + Client.RESOURCE_ID + "/font/" + file + ".ttf"),
            "Font resource is null: " + file
         )) {
         return Font.createFont(0, in);
      }
   }
}
