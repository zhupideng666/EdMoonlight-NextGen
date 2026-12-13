package wtf.moonlight.gui.modern;

import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;

/**
 * Modern (NTE 1.0-SNAPSHOT) HUD 公用：字体与配色。
 * Modern 的 TrueTypeFont 字号 N = N/2 GUI 像素，y 是字顶（基线 = y + ascent）；
 * NextGen FontRenderer.get(N) 同样是 N/2，但 drawString(y) 的基线在 y + ascent - 3，所以画字时 y + 3。
 * MiSans Medium → 内置 CJK 字体（Fonts.classic），MiSans Semibold → Fonts.Bold。
 */
public final class ModernHud {
   private ModernHud() {
   }

   public static FontRenderer font(float size) {
      return Fonts.classic.get(size);
   }

   public static FontRenderer bold(float size) {
      return Fonts.Bold.get(size);
   }

   public static FontRenderer exhibition(float size) {
      return Fonts.modernExhibition.get(size);
   }

   public static void text(FontRenderer font, String text, float x, float y, int color) {
      font.drawStringWithShadow(text, x, y + 3.0F, color);
   }

  /** Modern HUD.getColor(counter, alpha)：跟主题色。 */
   public static int color(int counter, int alpha) {
      Interface ui = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      int rgb = ui == null ? 0xFFFFFF : ui.color(counter * 20) & 0xFFFFFF;
      return Math.max(0, Math.min(255, alpha)) << 24 | rgb;
   }

   public static int alpha(int color, float factor) {
      int a = Math.round((color >>> 24) * Math.max(0.0F, Math.min(1.0F, factor)));
      return a << 24 | color & 0xFFFFFF;
   }

   public static int withAlpha(int color, int alpha) {
      return Math.max(0, Math.min(255, alpha)) << 24 | color & 0xFFFFFF;
   }
}
