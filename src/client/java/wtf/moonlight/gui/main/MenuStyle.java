// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main;

import wtf.moonlight.util.render.MoonDraw;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import static wtf.moonlight.util.MathUtil.clamp01;
import static wtf.moonlight.util.render.ColorUtil.withAlpha;
import static wtf.moonlight.util.render.ColorUtil.interpolateColorC;

/**
 * 世界外界面的控件外观，延续主菜单"轨道上的小点 + 文字"的语言，没有框：
 * <ul>
 * <li>选项（"名称: 值"的按钮）是一行：左边一颗小点 + 名称，右边是值，底下一条细线；悬停时点染成主题色、细线变亮。</li>
 * <li>滑块是同样的一行，底下那条细线就是滑轨：已选部分用主题色填亮，旋钮是一颗小圆点。</li>
 * <li>其他按钮（完成、取消、按键……）是居中的"点 + 文字"，底下同样一条细线。</li>
 * <li>输入框是 Inter 字 + 一条底线，获得焦点时底线变成主题色、左边亮起一颗点；光标是一条细竖线，平滑闪烁。</li>
 * </ul>
 * 只在 {@link MenuSky#active()}（没有加载世界）时由原版控件调用。
 */
public final class MenuStyle {
   private static final float BUTTON_TEXT = 15.0F;
  /** 刚画过的按钮的悬停值：滑块的旋钮紧接着按钮本身画（Button.drawButton → mouseDragged → sliderKnob） */
   private static float lastHover;

   private MenuStyle() {
   }

  // ───────────── 度量：世界外界面唯一的一套尺寸（2026-12-01） ─────────────
  // 主菜单、单人、多人、设置、账号、小号管理都用这里的字号和间距，进制界面不再换大小。
  // 全部乘 scale()：GUI 高 480 为 1，矮窗口收到 0.8，高窗口最多 1.15（1080p + GUI Scale 2 约 1.09）。

  /** 页标题 */
   public static final float T_TITLE = 20.0F;
  /** 条目标题（两行条目的第一行） */
   public static final float T_ROW = 17.0F;
  /** 条目说明（两行条目的第二行）、页脚 */
   public static final float T_META = 12.0F;
  /** 编号 / 分组标题 */
   public static final float T_INDEX = 10.0F;
  /** 右对齐的值（"名称 … 值"里的值） */
   public static final float T_VALUE = 14.0F;
  /** 页脚（客户端名、用户名） */
   public static final float T_FOOTER = 16.0F;

  /** 两行条目：标题 cap 中线 cy − 5.5，说明 cy + 8（乘 scale） */
   public static final float ROW_TITLE_DY = -5.5F;
   public static final float ROW_META_DY = 8.0F;
  /** 两行条目的行距 */
   public static final float SPACING_TWO = 46.0F;
  /** 一行条目的行距（设置项、按键、语言） */
   public static final float SPACING_ONE = 22.0F;
  /** 编号列宽：文字从「点的右边 + 这一格」开始 */
   public static final float INDEX_W = 26.0F;
  /** 页标题 / 右上控件的中线 */
   public static final float HEADER_CY = 30.0F;
  /** 列表可用的竖直范围 */
   public static final float LIST_TOP = 44.0F;
   public static final float LIST_BOTTOM_PAD = 40.0F;

  /** 界面的整体缩放（见上） */
   public static float scale() {
      return Math.max(0.8F, Math.min(1.15F, Minecraft.getInstance().getWindow().getGuiScaledHeight() / 480.0F));
   }

   public static float titleSize() {
      return T_TITLE * scale();
   }

   public static float rowSize() {
      return T_ROW * scale();
   }

   public static float metaSize() {
      return T_META * scale();
   }

   public static float indexSize() {
      return T_INDEX * scale();
   }

   public static float valueSize() {
      return T_VALUE * scale();
   }

  /** 页脚客户端名的字号（启动衔接的落点也用这个数） */
   public static float footerSize() {
      return T_FOOTER * scale();
   }

  /** 两行条目的行距（未做溢出收缩；要用 {@link #fitSpacing} 才好排进矮窗口） */
   public static float spacingTwo() {
      return SPACING_TWO * scale();
   }

  /** 一行条目的行距 */
   public static float spacingOne() {
      return SPACING_ONE * scale();
   }

  /**
  * 条目多、窗口矮时把行距收到能放下：desired 是想要的间距，返回 min(desired, 可用高 / 条数)，
  * 但不小于 desired 的 0.62（再挤就看不清了，宁可让列表滚动）。主菜单的条目列和子界面的列表共用。
  */
   public static float fitSpacing(float desired, int count, float available) {
      if (count <= 0 || available <= 0.0F) {
         return desired;
      }

      return Math.max(desired * 0.62F, Math.min(desired, available / count));
   }

  /** 一行条目（设置项、按键）的点击高度：不超过行距，行距收紧时相邻两行的点击区不重叠 */
   public static float rowH() {
      return Math.min(20.0F, spacingOne() * 0.92F);
   }

  /** 页标题 / 右上控件的中线 */
   public static float headerCy() {
      return HEADER_CY;
   }

  /** 右上角控件（高 16）的顶边：与页标题共基线 */
   public static float cornerY() {
      return HEADER_CY - 8.0F * scale();
   }

  /** 底部动作行的顶边（行高 18，中线 height − 18） */
   public static float barY(float height) {
      return height - 27.0F * scale();
   }

  /** 页脚（词标、用户名）的 cap 中线：与底部动作同一基线 */
   public static float footerCy(float height) {
      return height - 18.0F * scale();
   }

   private static Color white(float a) {
      return new Color(1.0F, 1.0F, 1.0F, Math.max(0.0F, Math.min(1.0F, a)));
   }

   private static Color ink(float a) {
      return new Color(0.04F, 0.05F, 0.12F, Math.max(0.0F, Math.min(1.0F, a)));
   }

   public static Color accent() {
      return new Color(wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Interface.class).color(0) | 0xFF000000, true);
   }

  /** 选项的"名称: 值"在第一个冒号（半角或全角）处分开；没有冒号返回 -1。 */
   private static int splitOption(String text) {
      int i = text.indexOf(": ");
      int j = text.indexOf('：');
      if (i < 0) {
         return j;
      }

      return j < 0 ? i : Math.min(i, j);
   }

  /** 按钮的画法：普通（居中的点 + 文字）、轨道上的一行（设置页）、底部操作（点 + 文字） */
   public static final int STYLE_NORMAL = 0;
   public static final int STYLE_ROW = 1;
   public static final int STYLE_BAR = 2;
  /**
  * 底部操作行的字号：一行放不下时由页面逐级调小（{@link #layoutActions} / 各页面排完一行后写回）。
  * STYLE_BAR 按它画。
  */
   public static float barSize = 15.0F;
  /** 轨道上的一行的不透明度（展开时淡入），滑块旋钮也用它 */
   private static float rowAlpha = 1.0F;
   private static int lastStyle;

  /**
  * 按样式画按钮。STYLE_ROW：轨道上的一行，点由轨道画；选项是"名称 … 值"，滑块的滑轨在行底，
  * 其他按钮（进入子页面）是左对齐的文字，"..." 换成 "›"。STYLE_BAR：底部的"点 + 文字"操作。
  */
   public static void button(float x, float y, float w, float h, float hover, boolean enabled, String text, boolean slider, int style, float alpha) {
      lastHover = hover;
      lastStyle = style;
      rowAlpha = alpha;
      if (style == STYLE_NORMAL) {
         button(x, y, w, h, hover, enabled, text, slider);
         rowAlpha = alpha;
         lastStyle = style;
         return;
      }

      GlStateManager.disableAlpha();
      float cy = y + h / 2.0F;
      if (style == STYLE_BAR) {
  // 1.8 OrbitAction.primary: Done, Join Server, Play Selected World
         boolean primary = text.equals(net.minecraft.client.resources.language.I18n.get("gui.done"))
            || text.equals(net.minecraft.client.resources.language.I18n.get("selectServer.select"))
            || text.equals(net.minecraft.client.resources.language.I18n.get("selectWorld.select"));
         float lit = enabled ? Math.max(hover, primary ? 0.6F : 0.0F) : 0.0F;
         dot(x + 3.0F, cy, 1.6F + 1.0F * hover, mixColor(new Color(150, 150, 160), accent(), lit), (enabled ? 0.55F + 0.45F * lit : 0.25F) * alpha);
         GL11.glEnable(GL11.GL_TEXTURE_2D);
         float a = enabled ? 0.5F + 0.5F * Math.max(hover, primary ? 0.4F : 0.0F) : 0.22F;
         text(trim(text, barSize, true, w - 14.0F), x + 12.0F, cy, barSize, true, a * alpha);
         GlStateManager.enableAlpha();
         return;
      }

  // 轨道上的一行：x 是行的左缘（轨道点就在左缘里面），文字从 LEFT 开始
      float left = x + 14.0F;
      float right = x + w - 2.0F;
      float size = valueSize();
      float a = enabled ? 0.62F + 0.38F * hover : 0.28F;
      if (slider) {
         cy = y + h / 2.0F - 2.0F;
      }

      int split = splitOption(text);
      if (split >= 0) {
         String label = text.substring(0, split);
         String value = text.substring(split + (text.charAt(split) == ':' ? 2 : 1)).trim();
         float vw = textWidth(value, size, true);
         text(trim(label, size, false, Math.max(20.0F, right - left - vw - 10.0F)), left, cy, size, false, a * 0.85F * alpha);
         text(value, right - vw, cy, size, true, (enabled ? 0.85F + 0.15F * hover : 0.3F) * alpha);
      } else {
  // 进入子页面的按钮："视频设置..." → "视频设置 ›"
         String label = text;
         boolean more = label.endsWith("...") || label.endsWith("\u2026");
         if (more) {
            label = label.substring(0, label.length() - (label.endsWith("...") ? 3 : 1)).trim();
         }

         float lw = text(trim(label, size, true, right - left - 12.0F), left, cy, size, true, a * alpha);
         if (more) {
            text("\u203a", left + lw + 6.0F, cy, size, true, (0.35F + 0.4F * hover) * alpha);
         }
      }

      GlStateManager.enableAlpha();
   }

  /** 按钮：hover 为 0..1 的悬停动画值；slider 为真时底线是滑轨（旋钮由 {@link #sliderKnob} 紧接着画）。 */
   public static void button(float x, float y, float w, float h, float hover, boolean enabled, String text, boolean slider) {
      lastStyle = STYLE_NORMAL;
      rowAlpha = 1.0F;
      lastHover = hover;
      Color accent = accent();
      float lineY = y + h - 1.0F;
  // 底线：滑块的滑轨由 sliderKnob 自己画全长，这里只给普通按钮画
      if (!slider) {
         RenderUtil.drawRect(x + 2.0F, lineY, w - 4.0F, 0.5F, white(enabled ? 0.1F : 0.05F));
         if (hover > 0.01F) {
  // 悬停：主题色的细线从中间向两边铺开
            float half = (w - 4.0F) / 2.0F * hover;
            RenderUtil.drawRect(x + w / 2.0F - half, lineY, half * 2.0F, 0.5F, withAlpha(accent, 0.8F * hover));
         }
      }

      float alpha = enabled ? 0.62F + 0.38F * hover : 0.25F;
      float cy = y + (slider ? h / 2.0F - 1.0F : h / 2.0F);
      int split = splitOption(text);
      float size = h < 18.0F ? valueSize() - 1.0F : valueSize();
      boolean primary = !slider && split < 0 && text.equals(net.minecraft.client.resources.language.I18n.get("gui.done"));
      Color dotColor = mixColor(new Color(150, 150, 160), accent, Math.max(hover, primary ? 0.6F : 0.0F));
      float dotA = enabled ? 0.55F + 0.45F * Math.max(hover, primary ? 0.6F : 0.0F) : 0.2F;
      GlStateManager.disableAlpha();
      if (split >= 0) {
  // 选项：左边点 + 名称，右边值
         String label = text.substring(0, split);
         String value = text.substring(split + (text.charAt(split) == ':' ? 2 : 1)).trim();
         float vw = textWidth(value, size, true);
         float lx = x + 12.0F;
         float maxLabel = w - 12.0F - 6.0F - vw - 8.0F;
         dot(x + 5.0F, cy, 1.5F + 0.7F * hover, dotColor, dotA);
         GL11.glEnable(GL11.GL_TEXTURE_2D);
  // 悬停只改颜色、点和底线，文字不挪位置
         text(trim(label, size, false, Math.max(20.0F, maxLabel)), lx, cy, size, false, alpha * 0.85F);
         text(value, x + w - 6.0F - vw, cy, size, true, enabled ? 0.85F + 0.15F * hover : 0.3F);
      } else {
  // 其他按钮：居中的点 + 文字
         String label = trim(text, size, true, w - 22.0F);
         float tw = textWidth(label, size, true);
         float tx = x + w / 2.0F - (tw + 9.0F) / 2.0F + 9.0F;
         dot(tx - 9.0F + 1.5F, cy, 1.5F + 0.7F * hover, dotColor, dotA);
         GL11.glEnable(GL11.GL_TEXTURE_2D);
         text(label, tx, cy, size, true, alpha);
      }

      GlStateManager.enableAlpha();
   }

  /** 兼容旧调用：按普通按钮画。 */
   public static void button(float x, float y, float w, float h, float hover, boolean enabled, String text) {
      button(x, y, w, h, hover, enabled, text, false);
   }

  /** 按钮类名里带 Slider 的就是滑块（原版、OptiFine、协议版本、声音设置里的都是）。 */
   public static boolean isSlider(Object button) {
      for (Class<?> c = button.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
  // 声音设置里的滑块是内部类 GuiScreenOptionsSounds$Button
         if (c.getSimpleName().contains("Slider") || c.getName().startsWith("net.minecraft.client.gui.GuiScreenOptionsSounds$")) {
            return true;
         }
      }

      return false;
   }

  /** 滑块：底线是滑轨，已选部分用主题色填亮，旋钮是一颗小圆点（悬停时变大）。value 为 0..1。 */
   public static void sliderKnob(float x, float y, float w, float h, float value) {
      float hover = lastHover;
      float alpha = rowAlpha;
      Color accent = accent();
  // 轨道上的一行：滑轨从文字左缘起（左边是轨道点），贴着行底
      boolean row = lastStyle == STYLE_ROW;
      float lineY = row ? y + h - 3.0F : y + h - 1.0F;
      float x0 = row ? x + 14.0F : x + 4.0F;
      float x1 = row ? x + w - 2.0F : x + w - 4.0F;
      float kx = x0 + (x1 - x0) * Math.max(0.0F, Math.min(1.0F, value));
      RenderUtil.drawRect(x0, lineY, x1 - x0, 0.5F, white(0.12F * alpha));
      RenderUtil.drawRect(x0, lineY - 0.25F, kx - x0, 1.0F, withAlpha(accent, (0.55F + 0.35F * hover) * alpha));
      dot(kx, lineY, 2.2F + 0.8F * hover, Color.WHITE, 0.95F * alpha);
      GL11.glEnable(GL11.GL_TEXTURE_2D);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /**
  * 输入框：没有框，只有一条底线；获得焦点时底线变成主题色并从中间铺开，左边亮起一颗点。
  * 文字、光标、选区由 EditBox 自己用 Inter 画（EditBox.drawModern）。
  */
   public static void textField(float x, float y, float w, float h, boolean focused, float focusAnim, float alpha) {
      Color accent = accent();
      float lineY = y + h - 1.0F;
      RenderUtil.drawRect(x, lineY, w, 0.5F, white(0.22F * alpha));
      if (focusAnim > 0.01F) {
         float half = w / 2.0F * focusAnim;
         RenderUtil.drawRect(x + w / 2.0F - half, lineY - 0.25F, half * 2.0F, 1.0F, withAlpha(accent, 0.9F * focusAnim * alpha));
      }

      if (fieldDot) {
         dot(x - 6.0F, y + h / 2.0F, 1.4F + 0.6F * focusAnim, mixColor(new Color(150, 150, 160), accent, focusAnim), (0.35F + 0.6F * focusAnim) * alpha);
         GL11.glEnable(GL11.GL_TEXTURE_2D);
      }
   }

   public static void textField(float x, float y, float w, float h, boolean focused) {
      textField(x, y, w, h, focused, focused ? 1.0F : 0.0F, 1.0F);
   }

  /** 输入框里的字号 */
   public static final float FIELD_TEXT = 14.0F;

   private static Color mixColor(Color a, Color b, float t) {
      return new Color(
         (int)(a.getRed() + (b.getRed() - a.getRed()) * t), (int)(a.getGreen() + (b.getGreen() - a.getGreen()) * t), (int)(a.getBlue() + (b.getBlue() - a.getBlue()) * t)
      );
   }

  /** 列表里选中的那一行：一层淡亮 + 左侧一颗小点，没有边框。 */
   public static void selection(float x, float y, float w, float h) {
      float show = 1.0F;
      RoundedUtil.drawRound(x, y, w, h, 5.0F, white(0.06F * show));
      MenuSky.drawMoon(x - 6.0F, y + h / 2.0F, 1.8F, new float[]{0.0F, 0.0F, 1.0F}, 1.0F, Color.WHITE, 0.9F * show, false, null);
   }

  /** 细长胶囊滚动条。 */
   public static void scrollbar(float x, float top, float bottom, float thumbY, float thumbH) {
      RoundedUtil.drawRound(x, thumbY, 2.0F, thumbH, 1.0F, white(0.35F));
   }

  // ───────────── 轨道展开：中心点 → 连线和点 → 文字 ─────────────
  // 主菜单和轨道界面共用，s 为展开进度（0..1，线性；各段自己缓动）：
  //  0  – 0.28  中间那颗点出现并扩大（先胀到 1.7 倍再回落）
  //  0.16 – 0.7  轨道细线从这颗点向上下两端延伸，前沿经过哪颗点，那颗点就弹出来
  //  0.62 – 1  所有文字一起从各自的点旁边滑出（与最后两颗点略有重叠，衔接更紧）

  /** 中心点的大小倍数（0 = 还没出现） */
   public static float unfoldCenterScale(float s) {
      if (s <= 0.0F) {
         return 0.0F;
      } else if (s < 0.14F) {
         float t = s / 0.14F;
         return 1.7F * (1.0F - (1.0F - t) * (1.0F - t));
      } else {
         float t = clamp01((s - 0.14F) / 0.14F);
         return 1.7F - 0.7F * (t * t * (3.0F - 2.0F * t));
      }
   }

  /** 连线前沿走过的比例（0..1，相对从中心点到最远一端的距离） */
   public static float unfoldFront(float s) {
      float t = clamp01((s - 0.16F) / 0.54F);
      return t < 0.5F ? 2.0F * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 2.0) / 2.0F;
   }

  /** 其余的点：dist 为它离中心点的距离（同一比例）；前沿到了就弹出来 */
   public static float unfoldReach(float front, float dist) {
      return clamp01((front - dist) / 0.07F);
   }

  /** 点弹出时的大小倍数：略微胀大再回到 1 */
   public static float unfoldPop(float r) {
      float c = 1.70158F;
      float t = r - 1.0F;
      return r <= 0.0F ? 0.0F : 1.0F + (c + 1.0F) * t * t * t + c * t * t;
   }

  /** 文字的出现程度：连线和点都到齐之后，所有文字一起出现 */
   public static float unfoldLabel(float s) {
      return clamp01((s - 0.62F) / 0.38F);
   }

  /**
  * 轨道细线（弧度，0 = 正右，正值向下）：整条轨道是 [fullStart, fullEnd]，当前只画出 [start, end] 这一段。
  * 顶点落在一张固定的细网格上（约每 1.5 GUI 像素一个），只有两个端点跟着 start / end 连续移动，
  * 所以延伸出来时是一根线平滑地滑出去，不会因为分段数变化而一节一节地跳。
  * 整条轨道的两端有长渐隐；还在延伸的线头只有几个像素的短渐隐，看得清线头在走。
  */
   public static void drawOrbitArc(float cx, float cy, float r, float fullStart, float fullEnd, float start, float end, float alpha) {
      if (end - start <= 1.0E-4F || alpha <= 0.0F) {
         return;
      }

      float stepA = 1.5F / Math.max(1.0F, r);
      float span = fullEnd - fullStart;
      float tip = 6.0F / Math.max(1.0F, r);
      boolean growingLo = start > fullStart + 1.0E-4F;
      boolean growingHi = end < fullEnd - 1.0E-4F;
      wtf.moonlight.util.render.legacy.GlStateManager.enableBlend();
      wtf.moonlight.util.render.legacy.GlStateManager.disableTexture2D();
      wtf.moonlight.util.render.legacy.GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
  // 细线 alpha 只有 0.07，低于 alpha 测试默认的 0.1 阈值：进过一次世界后 alpha 测试是开着的，不关就整条被丢掉
      wtf.moonlight.util.render.legacy.GlStateManager.disableAlpha();
      GL11.glDisable(GL11.GL_ALPHA_TEST);
      wtf.moonlight.util.render.legacy.GlStateManager.disableLighting();
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GL11.glLineWidth(1.0F);
      GL11.glBegin(GL11.GL_LINE_STRIP);
      orbitVertex(cx, cy, r, start, fullStart, span, start, end, tip, growingLo, growingHi, alpha);
  // 网格上落在 (start, end) 之间的点
      for (float a = (float)Math.ceil((start - fullStart) / stepA) * stepA + fullStart; a < end; a += stepA) {
         if (a > start) {
            orbitVertex(cx, cy, r, a, fullStart, span, start, end, tip, growingLo, growingHi, alpha);
         }
      }

      orbitVertex(cx, cy, r, end, fullStart, span, start, end, tip, growingLo, growingHi, alpha);
      GL11.glEnd();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      wtf.moonlight.util.render.legacy.GlStateManager.enableTexture2D();
      wtf.moonlight.util.render.legacy.GlStateManager.enableAlpha();
      wtf.moonlight.util.render.legacy.GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static void orbitVertex(
      float cx, float cy, float r, float a, float fullStart, float span, float start, float end, float tip, boolean growingLo, boolean growingHi, float alpha
   ) {
      float g = (a - fullStart) / span;
      float fade = Math.min(1.0F, Math.min(g, 1.0F - g) * 6.0F);
      if (growingLo) {
         fade = Math.min(fade, (a - start) / tip);
      }

      if (growingHi) {
         fade = Math.min(fade, (end - a) / tip);
      }

      GL11.glColor4f(1.0F, 1.0F, 1.0F, 0.07F * clamp01(fade) * alpha);
      GL11.glVertex2f(cx + (float)Math.cos(a) * r, cy + (float)Math.sin(a) * r);
   }

  // ───────────── 轨道界面（单人 / 多人）的文字和操作 ─────────────

  /** 文字（Inter），cap 中线在 cy；alpha 太低时不画（字体渲染器把 alpha=0 当不透明）。返回宽度。 */
   public static float text(String s, float x, float cy, float size, boolean medium, float alpha) {
      FontRenderer font = (medium ? Fonts.interMedium : Fonts.interRegular).get(size);
  // 不到 1% 时不画（再低颜色的 alpha 字节会变成 0，被字体渲染器当成不透明）
      if (alpha >= 0.01F) {
         font.drawString(s, x, cy + MoonDraw.textOffset(size), white(alpha).getRGB());
      }

      return font.getStringWidth(s);
   }

   public static float textWidth(String s, float size, boolean medium) {
      return (medium ? Fonts.interMedium : Fonts.interRegular).get(size).getStringWidth(s);
   }

  /** 截到 maxW 以内，超出部分用省略号代替。 */
   public static String trim(String s, float size, boolean medium, float maxW) {
      if (textWidth(s, size, medium) <= maxW) {
         return s;
      }

      while (s.length() > 1 && textWidth(s + "…", size, medium) > maxW) {
         s = s.substring(0, s.length() - 1);
      }

      return s + "…";
   }

  /** 状态小圆点（服务器延迟、搜索中）：同主菜单轨道上的点。 */
   public static void dot(float x, float y, float r, Color c, float alpha) {
      MenuSky.drawMoon(x, y, r, new float[]{0.0F, 0.0F, 1.0F}, 1.0F, c, alpha, false, null);
   }

  /**
  * 预热世界外界面用到的字体：每个字号第一次用到时要解析字体文件、光栅化一整页字形并上传贴图，
  * 冷启动时这一下要两三百毫秒。不预热的话，这一下正好落在条目淡入的第一帧，看起来就是条目"卡"了一下才突然出现。
  * 界面的 initGui 里调用（镜头转场的计时从下一帧才开始），把条目里的文字（世界名、服务器名……）一起传进来，
  * 中文等不在常用页里的字也提前生成。
  */
   public static void preload(String... texts) {
      for (int i = 0; i < PRELOAD_FONT_COUNT; i++) {
         FontRenderer f = preloadFont(i);
         f.preload(PRELOAD_BASE);
         for (String t : texts) {
            f.preload(t);
         }
      }
   }

   public static final String PRELOAD_BASE = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 .,:;!?()[]/-+_'\"…·*";
  /** 世界外界面用到的全部 Inter 字号（MenuPrewarm 在主菜单空闲时逐个预热）。 */
   public static final int PRELOAD_FONT_COUNT = 11;

   public static FontRenderer preloadFont(int i) {
      return switch (i) {
         case 0 -> Fonts.interMedium.get(17.0F);
         case 1 -> Fonts.interMedium.get(16.0F);
         case 2 -> Fonts.interMedium.get(15.0F);
         case 3 -> Fonts.interMedium.get(14.0F);
         case 4 -> Fonts.interMedium.get(13.0F);
         case 5 -> Fonts.interMedium.get(12.0F);
         case 6 -> Fonts.interMedium.get(11.0F);
         case 7 -> Fonts.interRegular.get(12.0F);
         case 8 -> Fonts.interRegular.get(11.0F);
         case 9 -> Fonts.interSemiBold.get(20.0F);
         default -> Fonts.interSemiBold.get(14.0F);
      };
   }

  /**
  * 世界外界面里原版画的文字（Screen.drawCenteredString / drawString）换成 Inter：
  * 页面顶部居中的标题挪到左上角，用标题字；其余文字原位换成 Inter（原版 8px 高的一行，中线对齐）。
  * 原版灰色（0x808080 / 0xA0A0A0）映射成半透明白，其他颜色保留色相。返回 true 表示已画（调用方不再画原版字）。
  */
   public static boolean screenText(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.gui.Font vanilla, String text, float x, float y, int color, boolean centered) {
      Minecraft mc = Minecraft.getInstance();
      if (!MenuSky.active() || vanilla != mc.font || text == null || mc.gui.screen() != screen) {
         return false;
      }

      int rgb = color & 0xFFFFFF;
      float a = (color >>> 24) == 0 ? 1.0F : (color >>> 24) / 255.0F;
      Color c;
      float alpha;
      if (rgb == 0xFFFFFF) {
         c = Color.WHITE;
         alpha = 0.9F * a;
      } else if (rgb == 0x808080 || rgb == 0xA0A0A0 || rgb == 0x707070 || rgb == 0xE0E0E0 || rgb == 0xAAAAAA) {
         c = Color.WHITE;
         alpha = (rgb == 0xE0E0E0 ? 0.8F : 0.48F) * a;
      } else {
         c = new Color(rgb);
         alpha = 0.9F * a;
      }

      GlStateManager.disableAlpha();
      if (centered && y <= 26.0F && Math.abs(x - screen.width / 2.0F) < 2.0F) {
  // 页面标题：左上角，与单人 / 多人 / 设置首页的标题同一位置同一种字
         float size = titleSize();
         FontRenderer font = Fonts.interSemiBold.get(size);
         font.drawString(text, 16.0F, HEADER_CY + MoonDraw.textOffset(size), withAlpha(c, alpha).getRGB());
      } else if (!centered && y >= screen.height - 14.0F) {
  // 角落里的小字（OptiFine 的版本号等）：缩小变淡，贴着屏幕底边，不与底部操作挤在一起
         FontRenderer font = Fonts.interRegular.get(11.0F);
         float w = font.getStringWidth(text);
         float tx = x > screen.width / 2.0F ? screen.width - 6.0F - w : 6.0F;
         font.drawString(text, tx, screen.height - 6.0F + MoonDraw.textOffset(11.0F), withAlpha(c, alpha * 0.45F).getRGB());
      } else {
         float size = 14.0F;
         FontRenderer font = Fonts.interMedium.get(size);
         float w = font.getStringWidth(text);
         float tx = centered ? x - w / 2.0F : x;
         font.drawString(text, tx, y + 4.0F + MoonDraw.textOffset(size), withAlpha(c, alpha).getRGB());
      }

      GlStateManager.enableAlpha();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      return true;
   }

  /** 以 cx 为中心的一行文字（Inter）。 */
   public static void centered(String s, float cx, float cy, float size, boolean medium, float alpha) {
      text(s, cx - textWidth(s, size, medium) / 2.0F, cy, size, medium, alpha);
   }

  /** 为真时输入框不画左边那颗点（轨道上的表单：轨道上已经有点了） */
   public static boolean fieldDot = true;

  /**
  * 轨道上的一个输入框（登录表单）：字段名在轨道点的右边、与点同一行，输入框在下面一行。
  * 画之前把输入框移到这里、按可用宽度调整宽度；未出现时移到屏幕外，点不到。
  */
   public static void orbitField(wtf.moonlight.util.render.legacy.LegacyTextField field, String label, float x, float cy, float maxW, float emph, float alpha, float maxField) {
      if (alpha <= 0.0F) {
         field.xPosition = -10000;
         return;
      }

      text(label, x, cy, 11.0F, false, (0.42F + 0.4F * emph) * alpha);
      field.xPosition = (int)x;
      field.yPosition = (int)(cy + 6.0F);
      field.width = (int)Math.max(80.0F, Math.min(maxField, maxW - 4.0F));
      wtf.moonlight.util.render.legacy.LegacyTextField.drawAlpha = alpha;
      fieldDot = false;
      field.drawTextBox();
      fieldDot = true;
      wtf.moonlight.util.render.legacy.LegacyTextField.drawAlpha = 1.0F;
   }

  /**
  * 世界外界面左侧那一列的左缘（GUI 坐标）：主菜单的菜单项、子界面的列表、标题和"返回"都从这里开始，
  * 月亮在右侧。
  */
   public static float columnX(float width) {
      return Math.max(24.0F, width * 0.1F);
   }

  /** 当前窗口下那一列的左缘。 */
   public static float columnX() {
      return columnX(Minecraft.getInstance().getWindow().getGuiScaledWidth());
   }

  /** 表单界面的标题 + 标题下的一行状态（可带原版颜色码），左缘对齐那一列。 */
   public static void formHeader(String title, String status) {
      float x = columnX();
      title(title, x, HEADER_CY);
      if (status != null && !status.isEmpty()) {
         text(status, x, HEADER_CY + 16.0F * scale(), metaSize(), false, 0.5F);
      }
   }

  /**
  * 界面标题：与主菜单页脚的客户端名同一种字。传 16 的旧调用（左上角）改到那一列的左缘，
  * 前面一小段主题色短线（同菜单项悬停）。
  */
   public static void title(String title, float x, float cy) {
      if (x == 16.0F) {
         x = columnX();
         cy = Math.max(cy, HEADER_CY);
      }
      Color a = accent();
      float size = titleSize();
      wtf.moonlight.util.render.engine.Draw2D.rect(x - 14.0F, cy - 0.5F, 9.0F, 1.0F, new Color(a.getRed(), a.getGreen(), a.getBlue(), 220).getRGB());
      FontRenderer font = Fonts.interSemiBold.get(size);
      font.drawString(title, x, cy + MoonDraw.textOffset(size), white(0.92F).getRGB());
   }

  /**
  * 底部一行操作（不是按钮）：一颗小点 + 文字，和主菜单菜单项一样；悬停时点染成主题色、文字提亮并右移一点，
  * 不可用时整体变暗。primary 的点常亮。
  */
   public static final class OrbitAction extends wtf.moonlight.util.render.legacy.LegacyButton {
      public boolean primary;
      private float anim;
      private long last;
      float size = 14.0F;

      public OrbitAction(int id, String text) {
         super(id, 0.0F, 0.0F, 60.0F, 16.0F, text);
      }

      @Override
      public void drawButton(Minecraft mc, int mouseX, int mouseY) {
         if (!MenuSky.active()) {
            super.drawButton(mc, mouseX, mouseY);
            return;
         }

         if (!this.visible) {
            return;
         }

         this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
         long now = System.nanoTime();
         float dt = this.last == 0L ? 1.0F : Math.min(0.1F, (now - this.last) / 1.0E9F);
         this.last = now;
         this.anim += ((this.hovered && this.enabled ? 1.0F : 0.0F) - this.anim) * (1.0F - (float)Math.exp(-14.0F * dt));
         float h = this.anim;
         float cy = this.yPosition + this.height / 2.0F;
         Color accent = new Color(wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Interface.class).color(0) | 0xFF000000, true);
         float lit = this.enabled ? Math.max(h, this.primary ? 0.6F : 0.0F) : 0.0F;
         Color dot = interpolateColorC(new Color(150, 150, 160, 255), accent, lit);
         MenuSky.drawMoon(this.xPosition + 3.0F, cy, 1.6F + 1.0F * h, new float[]{0.0F, 0.0F, 1.0F}, 1.0F, dot, this.enabled ? 0.55F + 0.45F * lit : 0.25F, false, null);
         GL11.glEnable(GL11.GL_TEXTURE_2D);
         float a = this.enabled ? 0.5F + 0.5F * Math.max(h, this.primary ? 0.4F : 0.0F) : 0.22F;
         text(this.displayString, this.xPosition + 12.0F, cy, this.size, true, a);
      }

      float naturalWidth(float size) {
         return 12.0F + textWidth(this.displayString, size, true) + 4.0F;
      }
   }

  /**
  * 底部操作行的基础字号（一行放不下时 {@link #layoutActions} 会逐级调小，结果写回 {@link #barSize}）
  */
   public static float barBaseSize() {
      return 15.0F * scale();
   }

  /**
  * 底部操作行：back 放在左下角（月亮下方），其余从右往左排（数组里第一个最靠右）。
  * 一行放不下时逐级降字号。
  */
   public static void layoutActions(OrbitAction back, OrbitAction[] right, int width, int height) {
      float y = barY(height);
      float gap = 18.0F;
      float base = barBaseSize();
      float size = base;
  // 按钮字比列表行小一档，比标题行小两档；一行放不下时逐级降字号
      for (float s : new float[]{base, base - 1.0F, base - 2.0F, base - 3.0F, base - 4.0F}) {
         size = s;
         float total = back.naturalWidth(s) + 24.0F;
         for (OrbitAction b : right) {
            total += b.naturalWidth(s) + gap;
         }

         if (total <= width - 32.0F) {
            break;
         }
      }

      barSize = size;

      back.size = size;
      back.setWidth(back.naturalWidth(size));
      back.setHeight(18.0F);
      back.xPosition = columnX(width) - 3.0F;
      back.yPosition = y;
      float rx = width - 16.0F;
      for (OrbitAction b : right) {
         b.size = size;
         b.setWidth(b.naturalWidth(size));
         b.setHeight(18.0F);
         rx -= b.getButtonWidth();
         b.xPosition = rx;
         b.yPosition = y;
         rx -= gap;
      }
   }

  /** 以 GUI 坐标开启裁剪。 */
   public static void scissor(float x, float y, float w, float h) {
      Minecraft mc = Minecraft.getInstance();
      int s = new ScaledResolution(mc).getScaleFactor();
      GL11.glEnable(GL11.GL_SCISSOR_TEST);
      GL11.glScissor((int)(x * s), (int)(mc.getWindow().getHeight() - (y + h) * s), Math.max(0, (int)(w * s)), Math.max(0, (int)(h * s)));
   }

   public static void endScissor() {
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
   }

}
