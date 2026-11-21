package wtf.moonlight.module.impl.fun;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.Projection;

/** Small 2D helpers shared by the Fun modules: world-anchored sizes and one batched quad list per frame. */
final class FunDraw {
   private float[] xy = new float[256];
   private int[] colors = new int[128];
   private int quads;

   /** Screen point of a world position {x, y, gui pixels per block}, or null when off screen / behind the camera. */
   static float @Nullable [] anchor(double x, double y, double z) {
      float[] p = Projection.project2D(x, y, z);
      if (p == null || p[2] <= 0.0F || p[2] >= 1.0F) {
         return null;
      }

      Vector3fc up = Minecraft.getInstance().gameRenderer.mainCamera().upVector();
      double d = 0.25;
      float[] q = Projection.project2D(x + up.x() * d, y + up.y() * d, z + up.z() * d);
      if (q == null) {
         return null;
      }

      return new float[]{p[0], p[1], (float)(Math.hypot(q[0] - p[0], q[1] - p[1]) / d), p[2]};
   }

   void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
      if (this.quads * 8 + 8 > this.xy.length) {
         this.xy = Arrays.copyOf(this.xy, this.xy.length * 2);
         this.colors = Arrays.copyOf(this.colors, this.colors.length * 2);
      }

      int o = this.quads * 8;
      this.xy[o] = x0;
      this.xy[o + 1] = y0;
      this.xy[o + 2] = x1;
      this.xy[o + 3] = y1;
      this.xy[o + 4] = x2;
      this.xy[o + 5] = y2;
      this.xy[o + 6] = x3;
      this.xy[o + 7] = y3;
      int c = this.quads * 4;
      this.colors[c] = color;
      this.colors[c + 1] = color;
      this.colors[c + 2] = color;
      this.colors[c + 3] = color;
      this.quads++;
   }

   /** Rotated rectangle centred on (cx, cy). */
   void rect(float cx, float cy, float halfW, float halfH, float angle, int color) {
      float c = (float)Math.cos(angle);
      float s = (float)Math.sin(angle);
      float ax = c * halfW;
      float ay = s * halfW;
      float bx = -s * halfH;
      float by = c * halfH;
      this.quad(cx - ax - bx, cy - ay - by, cx + ax - bx, cy + ay - by, cx + ax + bx, cy + ay + by, cx - ax + bx, cy - ay + by, color);
   }

   void line(float x0, float y0, float x1, float y1, float width, int color) {
      float dx = x1 - x0;
      float dy = y1 - y0;
      float len = (float)Math.sqrt(dx * dx + dy * dy);
      if (len < 1.0E-4F) {
         return;
      }

      float nx = -dy / len * width * 0.5F;
      float ny = dx / len * width * 0.5F;
      this.quad(x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, color);
   }

   /**
    * Star-shaped polygon (each spike a convex kite from the centre).
    *
    * @param radii outer radius of each spike; inner radius is {@code inner} times the mean of its neighbours
    */
   void star(float cx, float cy, float[] radii, float inner, float angle, int color) {
      int n = radii.length;
      double step = Math.PI * 2.0 / n;
      for (int i = 0; i < n; i++) {
         double a = angle + i * step;
         float r = radii[i];
         float rPrev = (radii[(i + n - 1) % n] + r) * 0.5F * inner;
         float rNext = (radii[(i + 1) % n] + r) * 0.5F * inner;
         double aPrev = a - step * 0.5;
         double aNext = a + step * 0.5;
         this.quad(cx, cy,
            cx + (float)Math.cos(aPrev) * rPrev, cy + (float)Math.sin(aPrev) * rPrev,
            cx + (float)Math.cos(a) * r, cy + (float)Math.sin(a) * r,
            cx + (float)Math.cos(aNext) * rNext, cy + (float)Math.sin(aNext) * rNext,
            color);
      }
   }

   /** Submits everything queued so far as one GUI element (keeps the frame linear in the number of pieces). */
   void flush() {
      if (this.quads > 0) {
         Draw2D.quads(null, this.xy, new float[this.quads * 8], this.colors, this.quads);
      }

      this.quads = 0;
   }

   static int alpha(int rgb, float alpha) {
      int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * ((rgb >>> 24) & 0xFF));
      return a << 24 | rgb & 0xFFFFFF;
   }
}
