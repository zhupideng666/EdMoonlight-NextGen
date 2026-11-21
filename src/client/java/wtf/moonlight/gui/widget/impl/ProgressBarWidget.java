package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.dropdown.HudEditor;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.combat.AutoGapple;
import wtf.moonlight.module.impl.display.ProgressBarHud;
import wtf.moonlight.module.impl.misc.Timer;
import wtf.moonlight.module.impl.movement.Blink;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.ProgressBarRenderer;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * 进度条（AutoGapple / Timer / Blink），样式由 Display → Progress Bar → Style 选择。
 * 除 EdMoonlight 外都照原版源码逐项还原（尺寸、字体、配色、圆角着色器、动画），只把单条推广成多行堆叠：
 * <ul>
 * <li>EdMoonlight：一张卡片，每行一个 "fill-the-pill"（整行胶囊就是轨道，主题色渐变填充、右边缘直切），文字压在上面。</li>
 * <li>Southside：AutoGapple.onRender —— (17,17,17,215) 的 101×21 标题框 + 101×6 细槽（圆角 2），5px 渐变条，
 *     HarmonyOS Sans SC Black（OneConfig Fonts.BOLD）NanoVG 10 号标题、6 号 (207,207,207) 数值；无阴影/模糊。</li>
 * <li>Southside Flat：BalancedTimer.onBloom2D —— (0,0,0,129) 直角框，宽 = 文字宽 + 10、高 20，harmony 12 号白字 (5,5)；
 *     BezierUtil(4) 缓动，从上方 30px 滑进裁剪区。</li>
 * <li>Xylitol：CivBreak.onRender2D —— 140 宽、6 高、圆角 3 的 HUD.color(8) 条，无轨道；宽度/上移 18px/alpha 各自
 *     animateSmooth(8/4/2 ÷ FPS)；arial16 阴影百分比在条下方 20px。</li>
 * <li>Xylitol Counter：ScaffoldCounter.drawDefault —— (0,0,0,80) 圆角 2、高 20 的框，arial20 阴影白字，
 *     EaseBackIn(450, 1, 1.5) 弹出（关闭时直接消失）；PostProcessing 的 bloom/blur 用同形状。</li>
 * </ul>
 * Southside 的字是 NanoVG 画的：字号 = (ascender - descender) 的像素高，换成本字体渲染器的 size 要乘 upm/(asc-desc)，
 * 垂直对齐按 fontstash 的 ascender/descender 算基线，再用 FontRenderer.baselineDrop 换回 drawString 的 y。
 */
public class ProgressBarWidget extends Widget {
   // 宽度/进度收敛速度（1/s），约 130ms 走完 90%
   private static final float SPEED = 18.0F;
   private static final float CAP_OFFSET_14 = textOffset(14.0F);
   private static final float CAP_OFFSET_13 = textOffset(13.0F);
   // HarmonyOS Sans SC（Black 与 Regular 度量相同）：upm 1000，hhea 928 / -244
   private static final float NVG_EM = 1000.0F / (928.0F + 244.0F);
   private static final float NVG_ASC = 928.0F / (928.0F + 244.0F);
   private static final float NVG_MID = (928.0F - 244.0F) / 2.0F / (928.0F + 244.0F);
   private static final Color SOUTHSIDE_BG = new Color(17, 17, 17, 215);
   private static final Color SOUTHSIDE_VALUE = new Color(207, 207, 207);
   private static final Color FLAT_BG = new Color(0, 0, 0, 129);
   private static final Color XYLITOL_BG = new Color(0, 0, 0, 80);
   private final List<ProgressBarRenderer> rows = new ArrayList<>();
   /** HUD 编辑器里没有任何进度条在显示时，用这一行预览当前样式 */
   private final ProgressBarRenderer demo = new ProgressBarRenderer("Progress", 0.62F);
   /** 各行在原版样式里的动画状态 */
   private final Map<ProgressBarRenderer, Anim> anims = new IdentityHashMap<>();
   private long lastFrame;
   private float cardW = ProgressBarRenderer.WIDTH;
   private float cardH;
   /** 卡片整体可见度：所有行里展开程度最大的那一行 */
   private float visibility;
   private float pixel = 0.5F;
   private String style = "EdMoonlight";

   /** 一行在原版样式里的动画状态（原版各自的缓动，不走 appear）。 */
   private static final class Anim {
      boolean on;
      // Southside：AutoGapple 的 ContinualAnimation（40ms）
      float southFill;
      // Southside Flat：BalancedTimer 的 BezierUtil(4)
      final Bezier slide = new Bezier(-30.0F);
      final Bezier width = new Bezier(0.0F);
      // Xylitol：CivBreak 的 widthAnim / moveinAnim / alphaAnim（animateSmooth）
      float xWidth;
      float xMove;
      float xAlpha;
      // Xylitol Counter：EaseBackIn 起点
      long popStart;
   }

   /** Southside 的 BezierUtil：250ms（speed 4），控制点 0 / 0.01 / 0 / 1。 */
   private static final class Bezier {
      private float prev;
      private float target;
      private long start;

      Bezier(float value) {
         this.prev = value;
         this.target = value;
      }

      void update(float target, long now) {
         if (this.target != target) {
            this.prev = this.get(now);
            this.target = target;
            this.start = now;
         }
      }

      float get(long now) {
         float t = 1.0F - Math.min((now - this.start) / 1000.0F * 4.0F, 1.0F);
         float ttt = t * t * t;
         float ease = 1.0F - (3.0F * 0.01F * ttt - 6.0F * 0.01F * t * t + 3.0F * 0.01F * t + ttt);
         return this.prev + (this.target - this.prev) * ease;
      }
   }

   public ProgressBarWidget() {
      super("Progress Bar");
      this.x = 0.42F;
      this.y = 0.72F;
      this.width = ProgressBarRenderer.WIDTH;
      this.height = ProgressBarRenderer.ROW_HEIGHT + ProgressBarRenderer.PAD * 2.0F;
   }

   private ProgressBarHud hud() {
      return INSTANCE.getModuleManager().getModule(ProgressBarHud.class);
   }

   /** 让 cap 高度在给定中线上垂直居中时 drawString 需要的 y 偏移（Inter 实测度量，见 NameTags）。 */
   private static float textOffset(float size) {
      float capTop = -3.01F + 0.131F * size;
      float baseline = -3.02F + 0.507F * size;
      return -(baseline - capTop) / 2.0F - capTop;
   }

   @Override
   protected void updateSize() {
      this.update();
   }

   @Override
   public void render() {
      if (wtf.moonlight.script.HudStyles.drawWidget("progressbar", this, c -> wtf.moonlight.script.HudStyleData.progressbar(c, this.rows))) {
         return;
      }

      if (this.visibility <= 0.001F) {
         this.cardW = this.style.equals("EdMoonlight") ? this.hud().width.getValue() : this.cardW;
         this.cardH = 0.0F;
         this.width = this.cardW;
         this.height = ProgressBarRenderer.ROW_HEIGHT + ProgressBarRenderer.PAD * 2.0F;
         return;
      }

      switch (this.style) {
         case "Southside":
            this.drawSouthside();
            break;
         case "Southside Flat":
            this.drawFlat();
            break;
         case "Xylitol":
            this.drawXylitol();
            break;
         case "Xylitol Counter":
            this.drawCounter(false);
            break;
         default:
            this.drawEdMoonlight();
      }
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("progressbar") || this.visibility <= 0.001F || this.cardH <= 0.5F || !this.hud().background.get()) {
         return;
      }

      // 模糊遮罩必须不透明（低 alpha 会被 alpha test 丢掉）
      boolean blur = event.getShaderType() == Shader2DEvent.ShaderType.BLUR;
      if (this.style.equals("EdMoonlight")) {
         Color bg = new Color(this.setting.bgColor(), true);
         fillRound(this.renderX, this.renderY, this.cardW, this.cardH, this.cardRadius(), this.pixel, blur ? Color.WHITE : ColorUtil.applyOpacity(bg, this.visibility), null, Float.MAX_VALUE);
      } else if (this.style.equals("Xylitol Counter")) {
         this.drawCounter(true);
      }
      // Southside 两种、Xylitol 条原版都不参与阴影/模糊
   }

   @Override
   public boolean shouldRender() {
      if (!this.hud().isEnabled()) {
         return false;
      }

      if (INSTANCE.getModuleManager().getModule(AutoGapple.class).isEnabled()
         || INSTANCE.getModuleManager().getModule(Timer.class).isEnabled()
         || INSTANCE.getModuleManager().getModule(Blink.class).isEnabled()
         || HudEditor.isEditing()) {
         return true;
      }

      // 模块刚关闭时继续渲染，让残留的行播完收起动画
      long now = System.currentTimeMillis();
      for (ProgressBarRenderer renderer : ProgressBarRenderer.getRenderers()) {
         if (renderer.appear > 0.001F || renderer.isActive(now) || this.lingering(renderer, now)) {
            return true;
         }
      }

      return false;
   }

   // ---------------------------------------------------------------- 文字与颜色

   /**
    * 数值文字。Auto = 样式原版的格式：EdMoonlight 用模块自带的（如 AutoGapple 的 n/32）否则整数 %；
    * Southside / Xylitol 两个条原版就是一位小数 %；两个文字框沿用模块自带的文字，没有时一位小数 %。
    */
   private String valueText(ProgressBarRenderer row) {
      float p = row.progress * 100.0F;
      switch (this.hud().value.getValue()) {
         case "None":
            return "";
         case "Percent":
            return Math.round(p) + "%";
         case "Decimal":
            return String.format(Locale.ROOT, "%.1f%%", p);
         default:
            switch (this.style) {
               case "EdMoonlight":
                  return row.valueText != null ? row.valueText : Math.round(p) + "%";
               case "Southside":
               case "Xylitol":
                  return String.format(Locale.ROOT, "%.1f%%", p);
               default:
                  return row.valueText != null ? row.valueText : String.format(Locale.ROOT, "%.1f%%", p);
            }
      }
   }

   /** 文字框样式的整行文字："标题: 数值"（对应原版 "Timer Balance: 1.2s" / "Blocks: 64"）。 */
   private String label(ProgressBarRenderer row) {
      String value = this.valueText(row);
      return value.isEmpty() ? row.title : row.title + ": " + value;
   }

   /** 量宽度用：数字按 0 量，数字跳动时卡片宽度不抖。 */
   private static String zeros(String s) {
      return s.replaceAll("[0-9]", "0");
   }

   /**
    * 填充色（左、右两端）。Original = 样式原版配色：Southside 是 AutoGapple.color(0)/color(90)
    * （(128,128,255)↔(128,255,255) colorSwitch 2000ms），Xylitol 是 HUD.color(8)（主色亮度呼吸），EdMoonlight 是主题渐变。
    */
   private Color[] fillColors(float fill) {
      switch (this.hud().color.getValue()) {
         case "Static": {
            Color c = this.setting.getMainColor();
            return new Color[]{c, c};
         }
         case "Health": {
            Color c = healthColor(fill);
            return new Color[]{c, c};
         }
         case "Original":
            if (this.style.equals("Southside")) {
               return new Color[]{southsideColor(0), southsideColor(90)};
            }

            if (this.style.equals("Xylitol")) {
               Color c = xylitolColor(8, this.setting.getMainColor());
               return new Color[]{c, c};
            }
         default:
            return new Color[]{new Color(this.setting.color(0)), new Color(this.setting.color(90))};
      }
   }

   /** Southside ColorUtil.colorSwitch((128,128,255), (128,255,255), 2000, counter, 75, 2)。 */
   private static Color southsideColor(int index) {
      Color first = new Color(128, 128, 255);
      Color second = new Color(128, 255, 255);
      float time = 2000.0F;
      long now = (long)(2.0 * System.currentTimeMillis() + index * 75L);
      float phase = now % (long)time;
      boolean inverse = now % ((long)time * 2L) < (long)time;
      Color from = inverse ? first : second;
      Color to = inverse ? second : first;
      return new Color(
         Math.round(from.getRed() + (to.getRed() - from.getRed()) / time * phase),
         Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) / time * phase),
         Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) / time * phase)
      );
   }

   /** Xylitol HUD.color(tick) = ColorUtil.fade(5, tick * 20, mainColor, 1)：主色亮度在 0.5~1 之间来回。 */
   private static Color xylitolColor(int tick, Color main) {
      float[] hsb = Color.RGBtoHSB(main.getRed(), main.getGreen(), main.getBlue(), null);
      int angle = (int)((System.currentTimeMillis() / 5L + tick * 20L) % 360L);
      angle = (angle > 180 ? 360 - angle : angle) + 180;
      return new Color(Color.HSBtoRGB(hsb[0], hsb[1], angle / 360.0F));
   }

   private static Color healthColor(float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      Color a = t < 0.5F ? new Color(255, 37, 0) : Color.YELLOW;
      Color b = t < 0.5F ? Color.YELLOW : new Color(0, 220, 80);
      float k = t < 0.5F ? t * 2.0F : (t - 0.5F) * 2.0F;
      return new Color((int)(a.getRed() + (b.getRed() - a.getRed()) * k), (int)(a.getGreen() + (b.getGreen() - a.getGreen()) * k), (int)(a.getBlue() + (b.getBlue() - a.getBlue()) * k));
   }

   private static Color withAlpha(Color c, float alpha) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, Math.round(alpha))));
   }

   private boolean background() {
      return this.hud().background.get();
   }

   /** 卡片圆角：与行圆角同心；卡片收得比两倍圆角还矮时退化成胶囊。 */
   private float cardRadius() {
      return Math.min(ProgressBarRenderer.RADIUS, this.cardH / 2.0F);
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   /** 带 alpha 的文字；字体渲染器把 alpha=0 当不透明，太淡时不画。 */
   private static void text(FontRenderer font, String s, float x, float y, int rgb, float alpha) {
      if (alpha > 0.05F && !s.isEmpty()) {
         font.drawString(s, x, y, ColorUtil.swapAlpha(rgb, 255.0F * clamp01(alpha)));
      }
   }

   /** NanoVG（fontstash）在给定基线位置画字时，本渲染器 drawString 要用的 y。 */
   private static float atBaseline(FontRenderer font, float baseline) {
      return baseline - font.baselineDrop();
   }

   // ---------------------------------------------------------------- 动画

   private Anim anim(ProgressBarRenderer row) {
      return this.anims.computeIfAbsent(row, r -> new Anim());
   }

   /** 行是否处于“开”（原版里条件成立、正在画）。编辑器预览行常开。 */
   private boolean on(ProgressBarRenderer row, long now) {
      return row == this.demo || row.isActive(now);
   }

   /** appear 已归零但原版收起动画还没播完的行（Xylitol 条慢慢滑下淡出、Flat 框滑回上方）。 */
   private boolean lingering(ProgressBarRenderer row, long now) {
      Anim a = this.anims.get(row);
      if (a == null) {
         return false;
      }

      String s = this.hud().style.getValue();
      if (s.equals("Xylitol")) {
         return a.xMove > 0.05F || a.xWidth > 0.05F;
      }

      return s.equals("Southside Flat") && a.slide.get(now) > -29.95F;
   }

   /** Xylitol AnimationUtil.animateSmooth：每帧按差值 × speed 逼近，最小步长 0.1。 */
   private static float animateSmooth(float current, float target, float speed) {
      if (current == target) {
         return current;
      }

      speed = Math.max(0.0F, Math.min(1.0F, speed));
      float factor = Math.max(0.1F, Math.abs(target - current) * speed);
      return target > current ? Math.min(target, current + factor) : Math.max(target, current - factor);
   }

   private void tickAnim(ProgressBarRenderer row, long now, float dt) {
      Anim a = this.anim(row);
      boolean on = this.on(row, now);
      if (on && !a.on) {
         a.popStart = now;
         if (row.appear <= 0.05F) {
            a.southFill = 0.0F;
         }
      }

      a.on = on;
      // ContinualAnimation 每帧重启 40ms 的 SmoothStep，实际是快速指数逼近（60fps 时约 27/s）
      float k = 1.0F - (float)Math.exp(-27.0F * dt);
      a.southFill = Math.abs(row.progress - a.southFill) < 0.001F ? row.progress : a.southFill + (row.progress - a.southFill) * k;
      if (this.style.equals("Southside Flat")) {
         a.slide.update(on ? 0.0F : -30.0F, now);
         a.width.update(Fonts.harmony.get(12.0F * NVG_EM * 2.0F).getStringWidth(this.label(row)) + 10.0F, now);
      }

      if (this.style.equals("Xylitol")) {
         float fps = Math.max(1, mc.getFps());
         a.xWidth = animateSmooth(a.xWidth, on ? clamp01(row.progress) * 140.0F : 0.0F, 8.0F / fps);
         a.xMove = animateSmooth(a.xMove, on ? 18.0F : 0.0F, 4.0F / fps);
         a.xAlpha = animateSmooth(a.xAlpha, on ? 255.0F : 0.0F, 2.0F / fps);
      }
   }

   /** 一行在堆叠里占的高度比例（0..1），也决定它和上一行的间距。 */
   private float slotFactor(ProgressBarRenderer row, long now) {
      Anim a = this.anim(row);
      switch (this.style) {
         case "Southside":
            // 原版条件成立就整块出现，不成立直接不画
            return a.on ? 1.0F : 0.0F;
         case "Southside Flat":
            return clamp01((a.slide.get(now) + 30.0F) / 30.0F);
         case "Xylitol":
            return clamp01(a.xMove / 18.0F);
         case "Xylitol Counter":
            return a.on ? 1.0F : 0.0F;
         default:
            return row.appear;
      }
   }

   private float rowGap() {
      switch (this.style) {
         case "Southside":
         case "Xylitol":
            return 5.0F;
         case "Southside Flat":
         case "Xylitol Counter":
            return 3.0F;
         default:
            return ProgressBarRenderer.ROW_GAP;
      }
   }

   /** 各样式一行完全展开时的 {宽, 高}。 */
   private float[] rowSize(ProgressBarRenderer row) {
      switch (this.style) {
         case "Southside":
            // 原版 101 宽；标题更长时加宽，保持左右各留 8
            return new float[]{Math.max(101.0F, Fonts.harmonyBlack.get(10.0F * NVG_EM * 2.0F).getStringWidth(row.title) + 16.0F), 21.0F};
         case "Southside Flat":
            return new float[]{Fonts.harmony.get(12.0F * NVG_EM * 2.0F).getStringWidth(zeros(this.label(row))) + 10.0F, 20.0F};
         case "Xylitol": {
            FontRenderer font = Fonts.xylitol.get(16.0F);
            return new float[]{140.0F, 20.0F + font.getHeight()};
         }
         case "Xylitol Counter":
            return new float[]{this.counterBox(row)[0], 20.0F};
         default: {
            float w = Fonts.interSemiBold.get(14.0F).getStringWidth(row.title) + 12.0F + Fonts.interBold.get(13.0F).getStringWidth(zeros(this.valueText(row)));
            return new float[]{w, ProgressBarRenderer.ROW_HEIGHT};
         }
      }
   }

   /**
    * ScaffoldCounter 框：x = 中心 - 13 - textW/2，宽 = 35 + textW/2（整数除法），文字居中在 中心 - 8；
    * 文字比原版 "Blocks: 64" 长时右边会伸出框外，这里把框右边补到文字右侧再留 5。返回 {宽, 文字中心距框左}。
    */
   private float[] counterBox(ProgressBarRenderer row) {
      int textW = Fonts.xylitol.get(20.0F).getStringWidth(zeros(this.label(row)));
      // 文字中心距框左 = 13 + textW/2 - 8；文字右边 = 中心 + textW/2
      float center = 5.0F + textW / 2;
      return new float[]{Math.max(35.0F + textW / 2, center + textW / 2.0F + 5.0F), center};
   }

   /** Measure before positioning; all passes use the same layout and elapsed-time animations. */
   private void update() {
      this.style = this.hud().style.getValue();
      long nanos = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (nanos - this.lastFrame) / 1.0E9F);
      this.lastFrame = nanos;
      float k = 1.0F - (float)Math.exp(-SPEED * dt);
      long now = System.currentTimeMillis();
      this.rows.clear();
      for (ProgressBarRenderer renderer : ProgressBarRenderer.getRenderers()) {
         renderer.tick(now, k);
         this.tickAnim(renderer, now, dt);
         if (renderer.appear > 0.001F || this.lingering(renderer, now)) {
            this.rows.add(renderer);
         }
      }

      if (this.rows.isEmpty() && HudEditor.isEditing()) {
         this.tickAnim(this.demo, now, dt);
         this.rows.add(this.demo);
      }

      this.rows.sort(Comparator.comparingLong(r -> r.seq));
      float scale = this.getScale();
      int factor = this.sr != null ? this.sr.getScaleFactor() : 2;
      this.pixel = 1.0F / Math.max(0.5F, factor * scale);
      boolean edMoonlight = this.style.equals("EdMoonlight");
      float maxRow = 0.0F;
      float content = 0.0F;
      float vis = 0.0F;
      for (int i = 0; i < this.rows.size(); i++) {
         ProgressBarRenderer row = this.rows.get(i);
         float[] size = this.rowSize(row);
         float f = this.slotFactor(row, now);
         maxRow = Math.max(maxRow, size[0]);
         content += size[1] * f + (i > 0 ? this.rowGap() * f : 0.0F);
         vis = Math.max(vis, edMoonlight ? row.appear : Math.max(f, row.appear));
      }

      this.visibility = vis;
      if (edMoonlight) {
         float targetW = Math.max(this.hud().width.getValue(), maxRow + ProgressBarRenderer.TEXT_INSET * 2.0F + ProgressBarRenderer.PAD * 2.0F);
         this.cardW = this.cardH <= 0.5F || Math.abs(targetW - this.cardW) < 0.05F ? targetW : this.cardW + (targetW - this.cardW) * k;
         // 卡片底边紧贴各行：高度直接由行的展开程度算出，不再单独做一套高度动画
         this.cardH = content + ProgressBarRenderer.PAD * 2.0F * vis;
      } else {
         this.cardW = Math.max(1.0F, maxRow);
         this.cardH = content;
      }

      this.width = this.cardW;
      this.height = Math.max(this.cardH, 1.0F);
   }

   // ---------------------------------------------------------------- EdMoonlight

   private void drawEdMoonlight() {
      float x = this.renderX;
      float y = this.renderY;
      if (this.background()) {
         // applyOpacity 是在原 alpha 上相乘：背景色自身的透明度保留，整体再乘可见度
         fillRound(x, y, this.cardW, this.cardH, this.cardRadius(), this.pixel, ColorUtil.applyOpacity(new Color(this.setting.bgColor(), true), this.visibility), null, Float.MAX_VALUE);
      }

      float pad = ProgressBarRenderer.PAD * this.visibility;
      float rowX = x + ProgressBarRenderer.PAD;
      float rowW = this.cardW - ProgressBarRenderer.PAD * 2.0F;
      FontRenderer titleFont = Fonts.interSemiBold.get(14.0F);
      FontRenderer valueFont = Fonts.interBold.get(13.0F);
      float rowY = y + pad;
      for (int i = 0; i < this.rows.size(); i++) {
         ProgressBarRenderer row = this.rows.get(i);
         float f = row.appear;
         if (i > 0) {
            rowY += ProgressBarRenderer.ROW_GAP * f;
         }

         float h = ProgressBarRenderer.ROW_HEIGHT * f;
         if (h >= 1.0F) {
            float r = h / 2.0F;
            // 轨道 + 填充：同一个胶囊轮廓，填充裁到进度位置（直切右边缘，左端始终是圆头）
            fillRound(rowX, rowY, rowW, h, r, this.pixel, new Color(255, 255, 255, (int)(16 * f)), null, Float.MAX_VALUE);
            float fillW = clamp01(row.fill) * rowW;
            if (fillW > 0.05F) {
               // 填充很短时只剩圆头左侧一小片，按长度淡入，避免在 0 附近一闪一闪地出现/消失
               float fillAlpha = 0.6F * f * Math.min(1.0F, fillW / 3.0F);
               Color[] c = this.fillColors(row.fill);
               fillRound(rowX, rowY, rowW, h, r, this.pixel, ColorUtil.applyOpacity(c[0], fillAlpha), ColorUtil.applyOpacity(c[1], fillAlpha), rowX + fillW);
            }

            // 文字在胶囊基本成形后才淡入、收起时先淡出
            float textAlpha = clamp01((f - 0.55F) / 0.4F);
            float cy = rowY + h / 2.0F;
            String value = this.valueText(row);
            text(titleFont, row.title, rowX + ProgressBarRenderer.TEXT_INSET, cy + CAP_OFFSET_14, -1, textAlpha);
            text(valueFont, value, rowX + rowW - ProgressBarRenderer.TEXT_INSET - valueFont.getStringWidth(value), cy + CAP_OFFSET_13, -1, textAlpha * 0.86F);
         }

         rowY += h;
      }
   }

   // ---------------------------------------------------------------- Southside

   /**
    * AutoGapple.onRender（x = 屏幕中心，y = 底边 - 75，W = 100）：
    * drawRound(x-51, y-13, 101, 21, 2) 与 drawRound(x-51, y-1, 101, 6, 2) 都是 (17,17,17,215)；
    * drawGradientHorizontal(x-50, y+1, 98×进度, 5, 2, color(0), color(90))；
    * NanoVG 文字 LEFT|MIDDLE："Time" 10 号在 (x-12, y-6)，数值 6 号 (207,207,207) 在 (x-9, y+4.5)。
    * 这里以框左上角为原点；标题更长时框加宽，文字仍按原版相对中心的位置摆。
    */
   private void drawSouthside() {
      FontRenderer titleFont = Fonts.harmonyBlack.get(10.0F * NVG_EM * 2.0F);
      FontRenderer valueFont = Fonts.harmonyBlack.get(6.0F * NVG_EM * 2.0F);
      float timeW = titleFont.getStringWidth("Time");
      float refW = valueFont.getStringWidth("00.0%");
      float w = this.cardW;
      float x = this.renderX;
      float cx = x + w / 2.0F;
      float rowY = this.renderY;
      for (int i = 0; i < this.rows.size(); i++) {
         ProgressBarRenderer row = this.rows.get(i);
         Anim a = this.anim(row);
         if (!a.on) {
            continue;
         }

         if (i > 0) {
            rowY += this.rowGap();
         }

         if (this.background()) {
            RoundedUtil.drawRound(x, rowY, w, 21.0F, 2.0F, SOUTHSIDE_BG);
            RoundedUtil.drawRound(x, rowY + 12.0F, w, 6.0F, 2.0F, SOUTHSIDE_BG);
         }

         float barW = (w - 3.0F) * clamp01(a.southFill);
         if (barW > 0.5F) {
            Color[] c = this.fillColors(a.southFill);
            RoundedUtil.drawGradientHorizontal(x + 1.0F, rowY + 14.0F, barW, 5.0F, 2.0F, c[0], c[1]);
         }

         float titleW = titleFont.getStringWidth(row.title);
         titleFont.drawString(row.title, cx - 11.5F - (titleW - timeW) / 2.0F, atBaseline(titleFont, rowY + 7.0F + NVG_MID * 10.0F), -1);
         String value = this.valueText(row);
         if (!value.isEmpty()) {
            float extra = Math.max(0.0F, valueFont.getStringWidth(zeros(value)) - refW) / 2.0F;
            valueFont.drawString(value, cx - 8.5F - extra, atBaseline(valueFont, rowY + 16.5F + NVG_MID * 6.0F), SOUTHSIDE_VALUE.getRGB());
         }

         rowY += 21.0F;
      }
   }

   /**
    * BalancedTimer.onBloom2D：裁剪区 (x, y, xAnimation, 20)；框 drawRect(x, y + yAnimation, xAnimation, 20, (0,0,0,129))，
    * harmony 12 号白字在 (x+5, y+yAnimation+5)（NanoVG LEFT|TOP）；yAnimation 在 0（显示）/ -30（隐藏）之间、
    * xAnimation 追文字宽 + 10，都是 BezierUtil(4)。
    */
   private void drawFlat() {
      long now = System.currentTimeMillis();
      FontRenderer font = Fonts.harmony.get(12.0F * NVG_EM * 2.0F);
      float x = this.renderX;
      float rowY = this.renderY;
      for (int i = 0; i < this.rows.size(); i++) {
         ProgressBarRenderer row = this.rows.get(i);
         Anim a = this.anim(row);
         float f = this.slotFactor(row, now);
         if (i > 0) {
            rowY += this.rowGap() * f;
         }

         float w = a.width.get(now);
         if (f > 0.001F && w > 0.5F) {
            float boxY = rowY + a.slide.get(now);
            this.scissor(x, rowY, w, 20.0F);
            if (this.background()) {
               RenderUtil.drawRect(x, boxY, w, 20.0F, FLAT_BG);
            }

            font.drawString(this.label(row), x + 5.0F, atBaseline(font, boxY + 5.0F + NVG_ASC * 12.0F), -1);
            RenderUtil.stopGlScissor();
         }

         rowY += 20.0F * f;
      }
   }

   /** 以本控件的局部 GUI 坐标开裁剪（考虑 Scale 缩放）。 */
   private void scissor(float x, float y, float w, float h) {
      float s = this.getScale();
      int f = this.sr != null ? this.sr.getScaleFactor() : 2;
      float sx = this.renderX + (x - this.renderX) * s;
      float sy = this.renderY + (y - this.renderY) * s;
      int px = (int)Math.floor(sx * f);
      int top = (int)Math.floor(sy * f);
      int pw = (int)Math.ceil(w * s * f);
      int ph = (int)Math.ceil(h * s * f);
      RenderUtil.startGlScissorPhysical(px, mc.getWindow().getHeight() - top - ph, pw, ph);
   }

   // ---------------------------------------------------------------- Xylitol

   /**
    * CivBreak.onRender2D（L = 屏幕中心 - 72，B = 底边 - 70）：drawRound(L, B - moveinAnim, widthAnim, 6, 3, reAlpha(HUD.color(8), alphaAnim))，
    * widthAnim → 进度 × 140、moveinAnim → 18、alphaAnim → 255，各自 animateSmooth(8 / 4 / 2 ÷ FPS)，关掉时都回 0；
    * 进行中才画 arial16 阴影百分比，居中于 L + 104 - width("100.0%")、y = B + 2（= 条最终位置下方 20）。
    */
   private void drawXylitol() {
      long now = System.currentTimeMillis();
      FontRenderer font = Fonts.xylitol.get(16.0F);
      float x = this.renderX;
      float textX = x + 104.0F - font.getStringWidth("100.0%");
      float rowY = this.renderY;
      for (int i = 0; i < this.rows.size(); i++) {
         ProgressBarRenderer row = this.rows.get(i);
         Anim a = this.anim(row);
         float f = this.slotFactor(row, now);
         if (i > 0) {
            rowY += this.rowGap() * f;
         }

         if (a.xWidth > 0.05F && a.xAlpha >= 1.0F) {
            RoundedUtil.drawRound(x, rowY + 18.0F - a.xMove, a.xWidth, 6.0F, 3.0F, withAlpha(this.fillColors(row.fill)[0], a.xAlpha));
         }

         String value = this.valueText(row);
         if (a.on && !value.isEmpty()) {
            font.drawStringWithShadow(value, textX - font.getStringWidth(value) / 2, rowY + 20.0F, -1);
         }

         rowY += (20.0F + font.getHeight()) * f;
      }
   }

   /**
    * ScaffoldCounter.drawDefault（cx = 屏幕中心，H = 底边 - 90，tw = arial20 宽）：
    * scaleStart(框中心, H + 4, introAnimation)；drawRound(cx - 13 - tw/2, H - 6, 35 + tw/2, 20, 2, (0,0,0,80))；
    * drawCenteredStringWithShadow(文字, cx - 8, H, -1)。introAnimation = EaseBackIn(450, 1, 1.5)，Scaffold 关掉时直接不画。
    */
   private void drawCounter(boolean mask) {
      long now = System.currentTimeMillis();
      FontRenderer font = Fonts.xylitol.get(20.0F);
      float rowY = this.renderY;
      for (int i = 0; i < this.rows.size(); i++) {
         ProgressBarRenderer row = this.rows.get(i);
         Anim a = this.anim(row);
         if (!a.on) {
            continue;
         }

         if (i > 0) {
            rowY += this.rowGap();
         }

         float[] box = this.counterBox(row);
         float w = box[0];
         float bx = this.renderX + (this.cardW - w) / 2.0F;
         double u = Math.min(1.0, (now - a.popStart) / 450.0) - 1.0;
         float s = (float)Math.max(0.0, 1.0 + 2.5 * u * u * u + 1.5 * u * u);
         if (s > 0.001F) {
            float px = bx + w / 2.0F;
            float py = rowY + 10.0F;
            RenderUtil.scaleStart(px, py, s);
            if (this.background()) {
               RoundedUtil.drawRound(bx, rowY, w, 20.0F, 2.0F, mask ? Color.BLACK : XYLITOL_BG);
            }

            if (!mask) {
               String str = this.label(row);
               font.drawStringWithShadow(str, bx + box[1] - font.getStringWidth(str) / 2, rowY + 6.0F, -1);
            }
            RenderUtil.scaleEnd();
         }

         rowY += 20.0F;
      }
   }

   /**
    * 圆角矩形（几何绘制）：内部三角扇实心，外圈一条 feather 宽的三角带 alpha 渐隐到 0 做抗锯齿。
    * right 不为 null 时按 x 在整块宽度内做水平渐变；cut 为裁切的右边界（超出的轮廓点压到 cut 上，
    * 得到左侧圆头、右侧直切的填充，渐变仍按整条宽度计算，不随进度拉伸）。
    */
   public static void fillRound(float x, float y, float w, float h, float radius, float feather, Color left, Color right, float cut) {
      if (w <= 0.0F || h <= 0.0F || left.getAlpha() <= 0 && (right == null || right.getAlpha() <= 0)) {
         return;
      }

      float r = Math.max(0.0F, Math.min(radius, Math.min(w, h) / 2.0F));
      // 轮廓往里收半个羽化宽度，羽化带跨在几何边缘两侧，视觉尺寸与给定尺寸一致
      float half = feather / 2.0F;
      int seg = Math.max(4, Math.min(16, (int)Math.ceil(r * 1.5F)));
      int n = seg * 4 + 4;
      float[] px = new float[n];
      float[] py = new float[n];
      float[] nx = new float[n];
      float[] ny = new float[n];
      // 四个圆角的圆心与起始角（屏幕坐标 y 向下，顺时针：左上 → 右上 → 右下 → 左下）
      float[][] corners = {{x + r, y + r, 180.0F}, {x + w - r, y + r, 270.0F}, {x + w - r, y + h - r, 0.0F}, {x + r, y + h - r, 90.0F}};
      int idx = 0;
      for (float[] c : corners) {
         for (int i = 0; i <= seg; i++) {
            double a = Math.toRadians(c[2] + 90.0F * i / seg);
            float cos = (float)Math.cos(a);
            float sin = (float)Math.sin(a);
            px[idx] = c[0] + cos * (r - half);
            py[idx] = c[1] + sin * (r - half);
            nx[idx] = cos;
            ny[idx] = sin;
            // r 为 0 时退化为直角：沿对角线方向往里收
            if (r - half < 0.0F) {
               px[idx] = c[0] + cos * 0.0F - Math.signum(cos) * half;
               py[idx] = c[1] + sin * 0.0F - Math.signum(sin) * half;
            }

            idx++;
         }
      }

      // 裁切：超出 cut 的点压到 cut - half，法线改为朝右（直切边缘也有羽化，但不会越过 cut 太多）
      float limit = cut - half;
      float minX = Float.MAX_VALUE;
      float maxX = -Float.MAX_VALUE;
      for (int i = 0; i < n; i++) {
         if (px[i] > limit) {
            px[i] = limit;
            nx[i] = 1.0F;
            ny[i] = 0.0F;
         }

         minX = Math.min(minX, px[i]);
         maxX = Math.max(maxX, px[i]);
      }

      if (maxX - minX < 0.05F) {
         return;
      }

      float spanX = x;
      float spanW = Math.max(0.001F, w);
      Color to = right != null ? right : left;
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.disableCull();
      GlStateManager.disableAlpha();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.shadeModel(GL11.GL_SMOOTH);
      GL11.glBegin(GL11.GL_TRIANGLE_FAN);
      float cx = (minX + maxX) / 2.0F;
      color(left, to, (cx - spanX) / spanW, 1.0F);
      GL11.glVertex2f(cx, y + h / 2.0F);
      for (int i = 0; i <= n; i++) {
         int j = i % n;
         color(left, to, (px[j] - spanX) / spanW, 1.0F);
         GL11.glVertex2f(px[j], py[j]);
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
      for (int i = 0; i <= n; i++) {
         int j = i % n;
         float t = (px[j] - spanX) / spanW;
         color(left, to, t, 1.0F);
         GL11.glVertex2f(px[j], py[j]);
         color(left, to, t, 0.0F);
         GL11.glVertex2f(px[j] + nx[j] * feather, py[j] + ny[j] * feather);
      }

      GL11.glEnd();
      GlStateManager.shadeModel(GL11.GL_FLAT);
      GlStateManager.enableAlpha();
      GlStateManager.enableCull();
      GlStateManager.enableTexture2D();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.resetColor();
   }

   private static void color(Color a, Color b, float t, float alphaMul) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      GL11.glColor4f(
         (a.getRed() + (b.getRed() - a.getRed()) * t) / 255.0F,
         (a.getGreen() + (b.getGreen() - a.getGreen()) * t) / 255.0F,
         (a.getBlue() + (b.getBlue() - a.getBlue()) * t) / 255.0F,
         (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t) / 255.0F * alphaMul
      );
   }
}
