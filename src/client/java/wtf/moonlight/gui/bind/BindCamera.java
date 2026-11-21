package wtf.moonlight.gui.bind;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * Perspective camera over the keyboard. World space is in key units: x right, y up (key height), z toward the
 * player; the keyboard lies in the y = 0 plane. Results of {@link #project} are left in {@link #sx}/{@link #sy}.
 */
final class BindCamera {
   /** Local GUI pixels per key unit on {@link #pushPlane} planes. */
   static final float LOCAL = 40.0F;
   private static final float DISTANCE = 46.0F;

   float centerX;
   float centerY;
   float focal;
   private float cosYaw = 1;
   private float sinYaw;
   private float cosPitch = 1;
   private float sinPitch;

   float sx;
   float sy;
   float depth;

   void set(float centerX, float centerY, float focal, float yawDeg, float pitchDeg) {
      this.centerX = centerX;
      this.centerY = centerY;
      this.focal = focal;
      double yaw = Math.toRadians(yawDeg);
      double pitch = Math.toRadians(pitchDeg);
      this.cosYaw = (float) Math.cos(yaw);
      this.sinYaw = (float) Math.sin(yaw);
      this.cosPitch = (float) Math.cos(pitch);
      this.sinPitch = (float) Math.sin(pitch);
   }

   static float distance() {
      return DISTANCE;
   }

   void project(float x, float y, float z) {
      float x1 = x * this.cosYaw - z * this.sinYaw;
      float z1 = x * this.sinYaw + z * this.cosYaw;
      float yc = y * this.cosPitch - z1 * this.sinPitch;
      float zc = DISTANCE - z1 * this.cosPitch - y * this.sinPitch;
      this.depth = zc;
      float k = this.focal / Math.max(1.0F, zc);
      this.sx = this.centerX + x1 * k;
      this.sy = this.centerY - yc * k;
   }

   /** Screen point → world point on the y = 0 plane, as {x, z}. */
   float[] unproject(float screenX, float screenY) {
      float v = (screenY - this.centerY) / this.focal;
      float z1 = v * DISTANCE / (this.sinPitch + v * this.cosPitch);
      float zc = DISTANCE - z1 * this.cosPitch;
      float x1 = (screenX - this.centerX) / this.focal * zc;
      return new float[]{x1 * this.cosYaw + z1 * this.sinYaw, -x1 * this.sinYaw + z1 * this.cosYaw};
   }

   /**
    * Maps local GUI coordinates (0..w*LOCAL, 0..d*LOCAL) onto the horizontal rectangle (x, z)-(x+w, z+d) at height y,
    * so ordinary Draw2D shapes and text land on that face. Affine, so only exact for small faces; pop with {@link #pop()}.
    */
   boolean pushPlane(float x, float y, float z, float w, float d) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g == null) {
         return false;
      }
      this.project(x, y, z);
      float ox = this.sx;
      float oy = this.sy;
      this.project(x + w, y, z);
      float ux = (this.sx - ox) / (w * LOCAL);
      float uy = (this.sy - oy) / (w * LOCAL);
      this.project(x, y, z + d);
      float vx = (this.sx - ox) / (d * LOCAL);
      float vy = (this.sy - oy) / (d * LOCAL);
      g.pose().pushMatrix();
      g.pose().mul(new Matrix3x2f(ux, uy, vx, vy, ox, oy));
      return true;
   }

   /**
    * Like {@link #pushPlane} for any flat face: local (0..lw, 0..lh) maps to origin + u * (lx / lw) + v * (ly / lh).
    */
   boolean pushFace(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz, float lw, float lh) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g == null) {
         return false;
      }
      this.project(ox, oy, oz);
      float sx0 = this.sx;
      float sy0 = this.sy;
      this.project(ox + ux, oy + uy, oz + uz);
      float ax = (this.sx - sx0) / lw;
      float ay = (this.sy - sy0) / lw;
      this.project(ox + vx, oy + vy, oz + vz);
      float bx = (this.sx - sx0) / lh;
      float by = (this.sy - sy0) / lh;
      g.pose().pushMatrix();
      g.pose().mul(new Matrix3x2f(ax, ay, bx, by, sx0, sy0));
      return true;
   }

   void pop() {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g != null) {
         g.pose().popMatrix();
      }
   }
}
