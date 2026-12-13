package wtf.moonlight.gui.click.dropdown;



import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.visual.ClickGUI;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * Dropdown 模式共用的尺寸、颜色、字体与小工具。
 * 所有尺寸都是 Dropdown 自己的虚拟单位（1 单位 = GUI 缩放 2 时的 1 个 GUI 像素），见 {@link DropdownGUI#getPixelScale()}。
 */
public final class DropdownStyle {
  // 面板
   public static final float PANEL_W = 118.0F;
   public static final float PANEL_GAP = 8.0F;
   public static final float MARGIN = 12.0F;
   public static final float HEADER_H = 22.0F;
   public static final float RADIUS = 6.0F;
   public static final float BODY_PAD = 4.0F;
   public static final float ROW_INSET = 4.0F;
   public static final float ROW_GAP = 1.0F;
   public static final float SEARCH_W = 150.0F;
   public static final float SEARCH_H = 18.0F;
  // 模块行
   public static final float ROW_H = 18.0F;
   public static final float ROW_PAD = 7.0F;
  // 设置区
   public static final float SET_INSET = 3.0F;
   public static final float SET_PAD = 6.0F;
   public static final float SET_V_PAD = 3.0F;
   public static final float SET_ROW_H = 15.0F;

   public static final Color TEXT = new Color(235, 235, 240);
   public static final Color TEXT_DIM = new Color(150, 150, 158);
   public static final Color TEXT_FAINT = new Color(105, 105, 112);

  /** 当前帧鼠标所在面板的可见区域；不在最上层面板里的组件拿到的是空区域，不显示悬停反馈。 */
   private static float clipX;
   private static float clipY;
   private static float clipW;
   private static float clipH;

  /** 开关动画用的整体透明度，乘到 Dropdown 里的每次绘制上（只在 DropdownGUI 绘制期间不为 1）。 */
   private static float alpha = 1.0F;

   private DropdownStyle() {
   }

   public static void setAlpha(float value) {
      alpha = Math.max(0.0F, Math.min(1.0F, value));
   }

   public static float alpha() {
      return alpha;
   }

   public static Color fade(Color c) {
      return alpha >= 0.999F ? c : new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.round(c.getAlpha() * alpha));
   }

  /** int 颜色乘透明度；alpha 字节为 0 的按不透明处理（与 FontRenderer 的约定一致）。 */
   public static int fade(int argb) {
      if (alpha >= 0.999F) {
         return argb;
      }

      int a = argb >>> 24;
      if (a == 0) {
         a = 255;
      }

      return Math.max(1, Math.round(a * alpha)) << 24 | argb & 0xFFFFFF;
   }

   public static void round(float x, float y, float w, float h, float r, Color color) {
      if (alpha > 0.01F) {
         RoundedUtil.drawRound(x, y, w, h, r, fade(color));
      }
   }

   public static void gradientRound(float x, float y, float w, float h, float r, Color bl, Color tl, Color br, Color tr) {
      if (alpha > 0.01F) {
         RoundedUtil.drawGradientRound(x, y, w, h, r, fade(bl), fade(tl), fade(br), fade(tr));
      }
   }

   public static void rect(float x, float y, float w, float h, int color) {
      if (alpha > 0.01F) {
         RenderUtil.drawRect(x, y, w, h, fade(color));
      }
   }

   public static void gradientRect(double x, double y, double w, double h, boolean sideways, int start, int end) {
      if (alpha > 0.01F) {
  // 渐变从几乎透明开始：alpha 测试开着时（取决于之前画过什么）低于 0.1 的那段会被整块丢掉，渐暗变成一条硬边
         GlStateManager.disableAlpha();
         GL11.glDisable(GL11.GL_ALPHA_TEST);
         RenderUtil.drawGradientRect(x, y, w, h, sideways, fade(start), fade(end));
         GlStateManager.enableAlpha();
      }
   }

   public static ClickGUI setting() {
      return Client.INSTANCE.getModuleManager().getModule(ClickGUI.class);
   }

   private static final DropdownFont HEADER = new DropdownFont(Fonts.interSemiBold, 16.0F);
   private static final DropdownFont MODULE = new DropdownFont(Fonts.interMedium, 15.0F);
   private static final DropdownFont LABEL = new DropdownFont(Fonts.interRegular, 14.0F);
   private static final DropdownFont SMALL = new DropdownFont(Fonts.interRegular, 13.0F);

   public static DropdownFont header() {
      return HEADER;
   }

   public static DropdownFont module() {
      return MODULE;
   }

   public static DropdownFont label() {
      return LABEL;
   }

   public static DropdownFont small() {
      return SMALL;
   }

  /** 让 Inter 字形的大写字母在 cy 处垂直居中时 drawString 需要的 y（实测：capTop = -3.01 + 0.131s，baseline = -3.02 + 0.507s）。 */
   public static float textY(DropdownFont font, float centerY) {
      return centerY + 3.015F - 0.319F * font.getSize();
   }

   public static String trim(DropdownFont font, String text, float maxWidth) {
      if (font.getStringWidth(text) <= maxWidth) {
         return text;
      }

      String cut = text;
      while (cut.length() > 1 && font.getStringWidth(cut + "..") > maxWidth) {
         cut = cut.substring(0, cut.length() - 1);
      }

      return cut + "..";
   }

  /** 主题色；过暗时提亮，保证在深色面板上作为文字也能看清。 */
   public static Color accent() {
      Color c = setting().color.getValue();
      float[] hsb = Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null);
      if (hsb[2] >= 0.72F) {
         return new Color(c.getRed(), c.getGreen(), c.getBlue());
      }

      return Color.getHSBColor(hsb[0], hsb[1], 0.72F);
   }

  /** 面板底色：近黑色里带一点主题色，透明度由 Panel Alpha 控制。 */
   public static Color panel() {
      Color a = accent();
      int alpha = (int)setting().dropdownAlpha.getValue().floatValue();
      return new Color(mix(17, a.getRed(), 0.07F), mix(17, a.getGreen(), 0.07F), mix(21, a.getBlue(), 0.07F), alpha);
   }

  /** 选中芯片上的文字颜色：主题色很亮时用深色字。 */
   public static Color onAccent() {
      Color a = accent();
      double lum = 0.2126 * a.getRed() + 0.7152 * a.getGreen() + 0.0722 * a.getBlue();
      return lum > 175.0 ? new Color(20, 20, 24) : Color.WHITE;
   }

   public static Color white(int alpha) {
      return new Color(255, 255, 255, Math.max(0, Math.min(255, alpha)));
   }

   public static Color black(int alpha) {
      return new Color(0, 0, 0, Math.max(0, Math.min(255, alpha)));
   }

   public static Color lerp(Color from, Color to, float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      return new Color(
         mix(from.getRed(), to.getRed(), t), mix(from.getGreen(), to.getGreen(), t), mix(from.getBlue(), to.getBlue(), t), mix(from.getAlpha(), to.getAlpha(), t)
      );
   }

   private static int mix(int from, int to, float t) {
      return Math.round(from + (to - from) * t);
   }

   public static void setHoverClip(float x, float y, float w, float h) {
      clipX = x;
      clipY = y;
      clipW = w;
      clipH = h;
   }

   public static void clearHoverClip() {
      clipW = 0.0F;
      clipH = 0.0F;
   }

  /** 鼠标在矩形内且位于最上层面板的可见区域内。 */
   public static boolean hovered(float x, float y, float w, float h, int mouseX, int mouseY) {
      return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h
         && mouseX >= clipX && mouseX <= clipX + clipW && mouseY >= clipY && mouseY <= clipY + clipH;
   }

  /** 数值显示：按步长决定小数位，避免出现 0.30000001 这类浮点尾巴。 */
   public static String format(float value, float increment) {
      int decimals = 0;
      float step = Math.abs(increment);
      while (decimals < 3 && step > 0.0F && Math.abs(step - Math.round(step)) > 1.0E-4F) {
         step *= 10.0F;
         decimals++;
      }

      if (decimals == 0) {
         return String.valueOf(Math.round(value));
      }

      return String.format(java.util.Locale.ROOT, "%." + decimals + "f", value);
   }

  /** 展开指示箭头（›，圆头圆角描边）：rotation=0 指向右（收起），1 指向下（展开），中间值为旋转过渡。size 为箭头高度。 */
   public static void drawChevron(float cx, float cy, float size, float rotation, Color color) {
      ChevronIcon.draw(
         cx, cy, size, Math.max(0.0F, Math.min(1.0F, rotation)), color, alpha,
         DropdownGUI.textScale() * 2.0F, DropdownGUI.currentPixelScale(), DropdownGUI.currentOffsetY()
      );
   }

  // 开关与小胶囊：模块页三栏与 HUD 编辑页共用，保证两页控件一模一样
   public static final float SWITCH_W = 18.0F;
   public static final float SWITCH_H = 10.0F;
   public static final float CHIP_H = 11.0F;

  /** 主题色开关；t 为开启程度 0..1。 */
   public static void drawSwitch(float x, float y, float t, boolean hover) {
      Color off = white(hover ? 52 : 36);
      round(x, y, SWITCH_W, SWITCH_H, SWITCH_H / 2.0F, lerp(off, accent(), t));
      float knob = SWITCH_H - 2.0F;
      float knobX = x + 1.0F + (SWITCH_W - knob - 2.0F) * t;
      round(knobX, y + 1.0F, knob, knob, knob / 2.0F, lerp(new Color(196, 198, 206), Color.WHITE, t));
   }

   public static float chipWidth(String text) {
      return small().getStringWidth(text) + 8.0F;
   }

  /**
  * 小胶囊按钮（快捷键 / 操作）。active = 主题色呼吸（等待输入）；danger = 红色（删除等）。从 rightX 往左画，返回宽度。
  */
   public static float drawChip(float rightX, float cy, String text, boolean active, boolean danger, boolean hover) {
      DropdownFont font = small();
      float w = chipWidth(text);
      float x = rightX - w;
      float y = cy - CHIP_H / 2.0F;
      Color bg;
      Color fg;
      if (active) {
         float pulse = 0.5F + 0.5F * (float)Math.sin(System.currentTimeMillis() / 160.0);
         Color a = accent();
         bg = new Color(a.getRed(), a.getGreen(), a.getBlue(), 60 + Math.round(50 * pulse));
         fg = TEXT;
      } else if (danger) {
         bg = new Color(255, 69, 58, hover ? 90 : 34);
         fg = hover ? Color.WHITE : new Color(255, 120, 110);
      } else {
         bg = white(hover ? 26 : 14);
         fg = hover ? TEXT : TEXT_DIM;
      }

      round(x, y, w, CHIP_H, CHIP_H / 2.0F, bg);
      font.drawString(text, x + (w - font.getStringWidth(text)) / 2.0F, textY(font, cy), fg.getRGB());
      return w;
   }

  /** 选中行的标记：浅色底 + 左侧主题色短条（中栏模块、右键菜单等共用）。 */
   public static void drawSelection(float x, float y, float w, float h, float strength) {
      round(x, y, w, h, 5.0F, white(Math.round(16 * strength)));
      round(x + 1.5F, y + h * 0.3F, 2.0F, h * 0.4F, 1.0F, fade(accent(), strength));
   }

   private static Color fade(Color c, float k) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, Math.round(c.getAlpha() * k))));
   }

  /** 搜索图标（放大镜）。 */
   public static void drawMagnifier(float cx, float cy, float size, Color color) {
      drawMagnifier(cx, cy, size, color, DropdownGUI.currentPixelScale());
   }

  /** px：当前坐标系 1 单位对应的物理像素数（决定线宽）。 */
   public static void drawMagnifier(float cx, float cy, float size, Color color, float px) {
      float r = size * 0.36F;
      float ox = cx - size * 0.1F;
      float oy = cy - size * 0.1F;
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.disableTexture2D();
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GL11.glLineWidth(Math.max(1.0F, 1.2F * px));
      GlStateManager.color(color.getRed() / 255.0F, color.getGreen() / 255.0F, color.getBlue() / 255.0F, color.getAlpha() / 255.0F * alpha);
      GL11.glBegin(GL11.GL_LINE_LOOP);
      for (int i = 0; i < 20; i++) {
         double a = Math.PI * 2.0 * i / 20.0;
         GL11.glVertex2d(ox + Math.cos(a) * r, oy + Math.sin(a) * r);
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_LINES);
      GL11.glVertex2f(ox + r * 0.72F, oy + r * 0.72F);
      GL11.glVertex2f(cx + size * 0.42F, cy + size * 0.42F);
      GL11.glEnd();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
      GL11.glLineWidth(1.0F);
      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }
}
