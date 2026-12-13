package wtf.moonlight.util.render;

import java.awt.Color;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * 月相风格 HUD 的几何绘制：实心圆、月相（明暗分界为椭圆弧的月牙/凸月区域）、Activity 圆环、圆形头像。
 * 1.21 使用 Draw2D 三角形与渐变顶点，保留原来的羽化边缘算法。
 */
public final class MoonDraw {
   private static final int PHASE_SEGMENTS = 40;

   private MoonDraw() {
   }

  /** Inter 字形：让 cap 高度在 centerY 上垂直居中时 drawString 需要的 y 偏移（y = centerY + 返回值）。 */
   public static float textOffset(float size) {
      float capTop = capTop(size);
      return -(capBottom(size) - capTop) / 2.0F - capTop;
   }

  /** Inter 字形：大写字母顶边 / 基线相对 drawString 的 y 的偏移。 */
   public static float capTop(float size) {
      return -3.01F + 0.131F * size;
   }

   public static float capBottom(float size) {
      return -3.02F + 0.507F * size;
   }

   public static float capTop(FontRenderer font) {
      return capTop(font.getSize());
   }

   public static float capBottom(FontRenderer font) {
      return capBottom(font.getSize());
   }

   private static int color(Color c, float alphaMul) {
      return Math.round(Math.max(0.0F, Math.min(1.0F, c.getAlpha() / 255.0F * alphaMul)) * 255.0F) << 24 | c.getRGB() & 0xFFFFFF;
   }

  /** 实心圆，半径 r 处的羽化带跨在边缘两侧。 */
   public static void disc(float cx, float cy, float r, Color c, float pixel) {
      if (r <= 0.0F || c.getAlpha() <= 0) {
         return;
      }
      float half = pixel / 2.0F;
      float inner = Math.max(0.0F, r - half);
      int seg = Math.max(12, Math.min(48, (int)(r * 4.0F)));
      for (int i = 0; i < seg; i++) {
         double a0 = Math.PI * 2.0 * i / seg;
         double a1 = Math.PI * 2.0 * (i + 1) / seg;
         float x0 = cx + (float)Math.cos(a0) * inner;
         float y0 = cy + (float)Math.sin(a0) * inner;
         float x1 = cx + (float)Math.cos(a1) * inner;
         float y1 = cy + (float)Math.sin(a1) * inner;
         Draw2D.quad(cx, cy, x0, y0, x1, y1, cx, cy, color(c, 1.0F), color(c, 1.0F), color(c, 1.0F), color(c, 1.0F));
         Draw2D.quad(x0, y0, cx + (float)Math.cos(a0) * (r + half), cy + (float)Math.sin(a0) * (r + half),
            cx + (float)Math.cos(a1) * (r + half), cy + (float)Math.sin(a1) * (r + half), x1, y1,
            color(c, 1.0F), color(c, 0.0F), color(c, 0.0F), color(c, 1.0F));
      }
   }

  /**
  * 月相区域：圆内每一行（半弦长 c）取 x ∈ [t0·c, t1·c] 的部分，t ∈ [-1, 1]。
  * t = ±1 是圆周，中间值是明暗分界线（椭圆弧）。例：t0=-1, t1=k 为左侧的月牙/凸月。
  * 左右边界做水平羽化；区域窄于一个羽化宽度时两侧收拢到中线、峰值 alpha 按宽度缩小，月牙尖自然变细。
  */
   public static void phase(float cx, float cy, float r, float t0, float t1, Color c, float pixel) {
      if (t1 <= t0 || r <= 0.0F || c.getAlpha() <= 0) {
         return;
      }
      float f = pixel;
      int n = PHASE_SEGMENTS;
      float[][] xs = new float[n + 1][4];
      float[] ys = new float[n + 1];
      float[] peak = new float[n + 1];
      for (int i = 0; i <= n; i++) {
         double lat = Math.PI * (-0.5 + (double)i / n);
         float chord = (float)Math.cos(lat) * r;
         ys[i] = cy + (float)Math.sin(lat) * r;
         float left = cx + t0 * chord;
         float right = cx + t1 * chord;
         float width = right - left;
         if (width >= f) {
            xs[i] = new float[]{left - f / 2.0F, left + f / 2.0F, right - f / 2.0F, right + f / 2.0F};
            peak[i] = 1.0F;
         } else {
            float mid = (left + right) / 2.0F;
            xs[i] = new float[]{mid - f / 2.0F, mid, mid, mid + f / 2.0F};
            peak[i] = width / f;
         }
      }
      float[] alphas = {0.0F, 1.0F, 1.0F, 0.0F};
      for (int i = 0; i < n; i++) {
         for (int band = 0; band < 3; band++) {
            Draw2D.quad(xs[i][band], ys[i], xs[i + 1][band], ys[i + 1], xs[i + 1][band + 1], ys[i + 1], xs[i][band + 1], ys[i],
               color(c, alphas[band] * peak[i]), color(c, alphas[band] * peak[i + 1]),
               color(c, alphas[band + 1] * peak[i + 1]), color(c, alphas[band + 1] * peak[i]));
         }
      }
   }

  /** Activity 风格圆环：从 12 点方向顺时针扫过 progress，两端圆头。 */
   public static void ring(float cx, float cy, float r, float stroke, float progress, Color c, float pixel) {
      float sweep = 360.0F * Math.max(0.0F, Math.min(1.0F, progress));
      if (sweep <= 0.0F || c.getAlpha() <= 0) {
         return;
      }
      int segments = Math.max(8, (int)Math.ceil(sweep / 6.0F));
      float half = stroke / 2.0F;
      float feather = pixel * 0.75F;
      float[] radii = {r - half - feather, r - half, r + half, r + half + feather};
      float[] alphas = {0.0F, 1.0F, 1.0F, 0.0F};
      for (int i = 0; i < segments; i++) {
         double a0 = Math.toRadians(-90.0 + sweep * i / segments);
         double a1 = Math.toRadians(-90.0 + sweep * (i + 1) / segments);
         for (int band = 0; band < 3; band++) {
            Draw2D.quad(cx + (float)Math.cos(a0) * radii[band], cy + (float)Math.sin(a0) * radii[band],
               cx + (float)Math.cos(a1) * radii[band], cy + (float)Math.sin(a1) * radii[band],
               cx + (float)Math.cos(a1) * radii[band + 1], cy + (float)Math.sin(a1) * radii[band + 1],
               cx + (float)Math.cos(a0) * radii[band + 1], cy + (float)Math.sin(a0) * radii[band + 1],
               color(c, alphas[band]), color(c, alphas[band]), color(c, alphas[band + 1]), color(c, alphas[band + 1]));
         }
      }
      if (sweep < 359.0F) {
         double start = Math.toRadians(-90.0);
         double stop = Math.toRadians(-90.0 + sweep);
         disc(cx + (float)Math.cos(start) * r, cy + (float)Math.sin(start) * r, half, c, pixel);
         disc(cx + (float)Math.cos(stop) * r, cy + (float)Math.sin(stop) * r, half, c, pixel);
      }
   }

  /** 圆形头像（脸 + 帽子层），hurt ∈ [0,1] 时偏红。 */
   public static void face(Player player, float cx, float cy, float r, float hurt, float alpha, float pixel) {
      if (!(player instanceof AbstractClientPlayer clientPlayer)) {
         return;
      }
      int tint = tint(hurt, alpha);
      float x = cx - r;
      float y = cy - r;
      float size = r * 2.0F;
      RenderUtil.drawHead(clientPlayer.getSkin().body().texturePath(), x, y, size, size, r, tint, false);
      if (player.isModelPartShown(PlayerModelPart.HAT)) {
         RenderUtil.drawHead(clientPlayer.getSkin().body().texturePath(), x, y, size, size, r, tint, true);
      }
   }

  /** 圆角方形头像：UV 按位置映射到皮肤 8x8 区域。 */
   public static void roundedFace(Player player, float x, float y, float size, float radius, float hurt, float alpha, float pixel) {
      if (!(player instanceof AbstractClientPlayer clientPlayer)) {
         return;
      }
      int tint = tint(hurt, alpha);
      RenderUtil.drawHead(clientPlayer.getSkin().body().texturePath(), x, y, size, size, radius, tint, false);
      if (player.isModelPartShown(PlayerModelPart.HAT)) {
         RenderUtil.drawHead(clientPlayer.getSkin().body().texturePath(), x, y, size, size, radius, tint, true);
      }
   }

   private static int tint(float hurt, float alpha) {
      float tint = 1.0F - 0.45F * Math.max(0.0F, Math.min(1.0F, hurt));
      return Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F) << 24 | 255 << 16 | Math.round(tint * 255.0F) << 8 | Math.round(tint * 255.0F);
   }
}
