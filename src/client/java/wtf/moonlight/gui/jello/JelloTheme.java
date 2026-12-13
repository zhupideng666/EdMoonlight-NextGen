package wtf.moonlight.gui.jello;

import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.visual.ClickGUI;

/**
 * Sigma 5 Jello 的色板与字体（照 Sigma-CN 的 ClientColors.resolve 浅 / 深对照表）。
 *
 * <p>尺寸换算：Sigma 的 HUD 坐标按 100% DPI 的物理像素；NextGen 在 GUI 缩放 2 下 1 GUI 单位 = 2 像素，
 * 所以 Sigma 的几何尺寸 × 0.5 = GUI 单位，字号原样用（FontRenderer 字号 20 = 10 GUI 单位 = 20 像素）。
 */
public final class JelloTheme {
   /** Sigma ClientColors.LIGHT_GREYISH_BLUE：HUD 白字、柔影。 */
   public static final int HUD_WHITE = 0xFFFEFEFE;
   /** 耐久条 / 血条底（Sigma 画成半透明暗色）。 */
   public static final int BAR_BG = 0xFF000000;
   /** ClientColors.DARK_SLATE_GREY：耐久条（正常）。 */
   public static final int BAR_OK = 0xFF6DCE27;
   /** ClientColors.PALE_YELLOW：耐久条（低于 20%）、低血量。 */
   public static final int BAR_LOW = 0xFFFF5555;

   private JelloTheme() {
   }

   public static boolean dark() {
      ClickGUI gui = Client.INSTANCE == null || Client.INSTANCE.getModuleManager() == null
         ? null : Client.INSTANCE.getModuleManager().getModule(ClickGUI.class);
      return gui != null && gui.jelloDark.get();
   }

   /** 正文字：浅 #010101 / 深 #F1F2F5。 */
   public static int text() {
      return dark() ? 0xFFF1F2F5 : 0xFF010101;
   }

   /** 面板：浅 #FEFEFE / 深 #14161A。 */
   public static int panel() {
      return dark() ? 0xFF14161A : 0xFFFEFEFE;
   }

   /** 强调（模块开启、滑条）：浅 Jello 绿 #6DCE27 / 深 #2A2E36 上用浅灰字。深色下强调色改用青绿，保证可见。 */
   public static int accent() {
      return dark() ? 0xFF2FB6A8 : 0xFF6DCE27;
   }

   public static int accentDark() {
      return dark() ? 0xFF22897F : 0xFF549F1E;
   }

   /** 次要文字：浅 #999999 / 深 #B0B6C0。 */
   public static int subText() {
      return dark() ? 0xFFB0B6C0 : 0xFF999999;
   }

   /** 分隔线、未选中控件底：浅 #E6E7EA / 深 #23262C。 */
   public static int line() {
      return dark() ? 0xFF23262C : 0xFFE6E7EA;
   }

   /** 分类标题条：浅 #F1F2F5 / 深 #1A1F26。 */
   public static int header() {
      return dark() ? 0xFF1A1F26 : 0xFFF1F2F5;
   }

   public static int alpha(int color, float alpha) {
      int a = Math.round(((color >>> 24) & 0xFF) * Math.max(0.0F, Math.min(1.0F, alpha)));
      return a << 24 | color & 0xFFFFFF;
   }

   public static int withAlpha(int color, float alpha) {
      return Math.round(255 * Math.max(0.0F, Math.min(1.0F, alpha))) << 24 | color & 0xFFFFFF;
   }

   public static int mix(int a, int b, float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      int aa = a >>> 24 & 0xFF, ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
      int ba = b >>> 24 & 0xFF, br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
      return Math.round(aa + (ba - aa) * t) << 24 | Math.round(ar + (br - ar) * t) << 16
         | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
   }

   public static FontRenderer light(float size) {
      return Fonts.jelloLight.get(size);
   }

   public static FontRenderer medium(float size) {
      return Fonts.jelloMedium.get(size);
   }
}
