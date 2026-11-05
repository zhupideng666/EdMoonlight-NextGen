// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;



import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.combat.AutoGapple;
import wtf.moonlight.module.impl.combat.BackTrack;
import wtf.moonlight.module.impl.misc.Timer;
import wtf.moonlight.module.impl.movement.Blink;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.ProgressBarRenderer;

/**
 * 进度条卡片（AutoGapple / BackTrack / Timer / Blink）。每行一个 "fill-the-pill"：
 * 整行胶囊就是轨道，主题色渐变从左往右填满（右边缘直切，像 iOS 音量条），标题和数值直接压在上面。
 * 卡片圆角与行圆角同心。
 *
 * 形状不走 RoundedUtil 的 SDF shader：它把半宽多减了 1px、边缘过渡只有 1 个物理像素，
 * 16px 高的胶囊会被压扁、端头不是半圆。这里直接画几何（三角扇 + 外圈约 1 物理像素的 alpha 羽化），
 * 圆角是真正的圆弧，进度填充也用同一个轮廓裁到进度位置，左端始终保持圆头。
 *
 * 展开/收起：行高（胶囊高度）随 appear 从 0 长到 16、圆角始终 = 高度一半，文字在快展开完时才淡入、
 * 收起时先淡出；卡片底边始终贴着最后一行，最后一行收起时卡片一起淡出。
 */
public class ProgressBarWidget extends Widget {
   private static final float MIN_W = ProgressBarRenderer.WIDTH;
   // 宽度/进度收敛速度（1/s），约 130ms 走完 90%
   private static final float SPEED = 18.0F;
   private static final float CAP_OFFSET_14 = textOffset(14.0F);
   private static final float CAP_OFFSET_13 = textOffset(13.0F);
   private final List<ProgressBarRenderer> rows = new ArrayList<>();
   private long lastFrame;
   private float cardW = MIN_W;
   private float cardH;
   /** 卡片整体可见度：所有行里展开程度最大的那一行 */
   private float visibility;
   private float pixel = 0.5F;

   public ProgressBarWidget() {
      super("Progress Bar");
      this.x = 0.42F;
      this.y = 0.72F;
      this.width = MIN_W;
      this.height = ProgressBarRenderer.ROW_HEIGHT + ProgressBarRenderer.PAD * 2.0F;
   }

   /** 让 cap 高度在给定中线上垂直居中时 drawString 需要的 y 偏移（Inter 实测度量，见 NameTags）。 */
   private static float textOffset(float size) {
      float capTop = -3.01F + 0.131F * size;
      float baseline = -3.02F + 0.507F * size;
      return -(baseline - capTop) / 2.0F - capTop;
   }

   @Override
   public void render() {
      this.update();
      if (this.visibility <= 0.001F) {
         this.cardW = MIN_W;
         this.cardH = 0.0F;
         this.width = MIN_W;
         this.height = ProgressBarRenderer.ROW_HEIGHT + ProgressBarRenderer.PAD * 2.0F;
         if (wtf.moonlight.gui.click.dropdown.HudEditor.isEditing()) {
            fillRound(this.renderX, this.renderY, this.width, this.height, this.height / 2.0F, this.pixel, new Color(this.setting.bgColor(), true), null, Float.MAX_VALUE);
            Fonts.interMedium.get(13.0F).drawCenteredString("Progress Bar", this.renderX + this.width / 2.0F, this.renderY + this.height / 2.0F + CAP_OFFSET_13, -1);
         }

         return;
      }

      this.draw();
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (this.visibility <= 0.001F || this.cardH <= 0.5F) {
         return;
      }

      // 模糊遮罩必须不透明（低 alpha 会被 alpha test 丢掉）；阴影跟随背景色和整体可见度
      Color color = event.getShaderType() == Shader2DEvent.ShaderType.BLUR
         ? Color.WHITE
         : ColorUtil.applyOpacity(new Color(this.setting.bgColor(), true), this.visibility);
      fillRound(this.renderX, this.renderY, this.cardW, this.cardH, this.cardRadius(), this.pixel, color, null, Float.MAX_VALUE);
   }

   @Override
   public boolean shouldRender() {
      if (INSTANCE.getModuleManager().getModule(AutoGapple.class).isEnabled()
         || INSTANCE.getModuleManager().getModule(Timer.class).isEnabled()
         || INSTANCE.getModuleManager().getModule(Blink.class).isEnabled()
         || INSTANCE.getModuleManager().getModule(BackTrack.class).isEnabled()) {
         return true;
      }

      // 模块刚关闭时继续渲染，让残留的行播完收起动画
      for (ProgressBarRenderer renderer : ProgressBarRenderer.getRenderers()) {
         if (renderer.appear > 0.001F || renderer.isActive(System.currentTimeMillis())) {
            return true;
         }
      }

      return false;
   }

   private static String valueText(ProgressBarRenderer row) {
      return row.valueText != null ? row.valueText : Math.round(row.progress * 100.0F) + "%";
   }

   /** 卡片圆角：与行圆角同心；卡片收得比两倍圆角还矮时退化成胶囊。 */
   private float cardRadius() {
      return Math.min(ProgressBarRenderer.RADIUS, this.cardH / 2.0F);
   }

   /** 推进所有行的动画并算出卡片尺寸。只在正常渲染时调用一次，遮罩复用结果。 */
   private void update() {
      long nanos = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (nanos - this.lastFrame) / 1.0E9F);
      this.lastFrame = nanos;
      float k = 1.0F - (float)Math.exp(-SPEED * dt);
      long now = System.currentTimeMillis();
      this.rows.clear();
      for (ProgressBarRenderer renderer : ProgressBarRenderer.getRenderers()) {
         renderer.tick(now, k);
         if (renderer.appear > 0.001F) {
            this.rows.add(renderer);
         }
      }

      this.rows.sort(Comparator.comparingLong(r -> r.seq));
      float scale = this.getScale();
      int factor = this.sr != null ? this.sr.getScaleFactor() : 2;
      this.pixel = 1.0F / Math.max(0.5F, factor * scale);
      FontRenderer titleFont = Fonts.interSemiBold.get(14.0F);
      FontRenderer valueFont = Fonts.interBold.get(13.0F);
      float maxRow = 0.0F;
      float content = 0.0F;
      float vis = 0.0F;
      for (int i = 0; i < this.rows.size(); i++) {
         ProgressBarRenderer row = this.rows.get(i);
         // 数值宽度按 0 量：数字跳动时卡片宽度不抖
         float rowW = titleFont.getStringWidth(row.title) + 12.0F + valueFont.getStringWidth(valueText(row).replaceAll("[0-9]", "0"));
         maxRow = Math.max(maxRow, rowW);
         content += ProgressBarRenderer.ROW_HEIGHT * row.appear + (i > 0 ? ProgressBarRenderer.ROW_GAP * row.appear : 0.0F);
         vis = Math.max(vis, row.appear);
      }

      this.visibility = vis;
      float targetW = Math.max(MIN_W, maxRow + ProgressBarRenderer.TEXT_INSET * 2.0F + ProgressBarRenderer.PAD * 2.0F);
      this.cardW = this.cardH <= 0.5F || Math.abs(targetW - this.cardW) < 0.05F ? targetW : this.cardW + (targetW - this.cardW) * k;
      // 卡片底边紧贴各行：高度直接由行的展开程度算出，不再单独做一套高度动画
      this.cardH = content + ProgressBarRenderer.PAD * 2.0F * vis;
      this.width = this.cardW;
      this.height = Math.max(this.cardH, 1.0F);
   }

   private void draw() {
      float x = this.renderX;
      float y = this.renderY;
      // applyOpacity 是在原 alpha 上相乘：背景色自身的透明度保留，整体再乘可见度
      fillRound(x, y, this.cardW, this.cardH, this.cardRadius(), this.pixel, ColorUtil.applyOpacity(new Color(this.setting.bgColor(), true), this.visibility), null, Float.MAX_VALUE);
      float pad = ProgressBarRenderer.PAD * this.visibility;
      float rowX = x + ProgressBarRenderer.PAD;
      float rowW = this.cardW - ProgressBarRenderer.PAD * 2.0F;
      FontRenderer titleFont = Fonts.interSemiBold.get(14.0F);
      FontRenderer valueFont = Fonts.interBold.get(13.0F);
      Color left = new Color(this.setting.color(0));
      Color right = new Color(this.setting.color(90));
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
            float fillW = Math.max(0.0F, Math.min(1.0F, row.fill)) * rowW;
            if (fillW > 0.05F) {
               // 填充很短时只剩圆头左侧一小片，按长度淡入，避免在 0 附近一闪一闪地出现/消失
               float fillAlpha = 0.6F * f * Math.min(1.0F, fillW / 3.0F);
               fillRound(
                  rowX, rowY, rowW, h, r, this.pixel, ColorUtil.applyOpacity(left, fillAlpha), ColorUtil.applyOpacity(right, fillAlpha), rowX + fillW
               );
            }

            // 文字在胶囊基本成形后才淡入、收起时先淡出；字体渲染器把 alpha=0 当不透明，太淡时不画
            float textAlpha = Math.max(0.0F, Math.min(1.0F, (f - 0.55F) / 0.4F));
            if (textAlpha > 0.05F) {
               float cy = rowY + h / 2.0F;
               String value = valueText(row);
               titleFont.drawString(row.title, rowX + ProgressBarRenderer.TEXT_INSET, cy + CAP_OFFSET_14, ColorUtil.swapAlpha(-1, 255.0F * textAlpha));
               valueFont.drawString(
                  value,
                  rowX + rowW - ProgressBarRenderer.TEXT_INSET - valueFont.getStringWidth(value),
                  cy + CAP_OFFSET_13,
                  ColorUtil.swapAlpha(-1, 220.0F * textAlpha)
               );
            }
         }

         rowY += h;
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
