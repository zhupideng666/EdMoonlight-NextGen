package wtf.moonlight.util.render;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * Gradients. 1.8 used a gradient shader and a "gradient mask" shader that recoloured whatever {@code content} drew;
 * the mask is now a {@link Draw2D.ColorMapper}: content keeps its alpha, its RGB becomes the gradient at that position.
 */
public class GradientUtil implements InstanceAccess {
   public static void drawGradient(float x, float y, float width, float height, float alpha, Color bottomLeft, Color topLeft, Color bottomRight, Color topRight) {
      int a = Math.round(alpha * 255.0F);
      Draw2D.gradient(x, y, width, height, rgba(topLeft, a), rgba(topRight, a), rgba(bottomLeft, a), rgba(bottomRight, a));
   }

   public static void drawGradient(float x, float y, float width, float height, Color bottomLeft, Color topLeft, Color bottomRight, Color topRight) {
      Draw2D.gradient(x, y, width, height, topLeft.getRGB(), topRight.getRGB(), bottomLeft.getRGB(), bottomRight.getRGB());
   }

   public static void drawGradientLR(float x, float y, float width, float height, float alpha, Color left, Color right) {
      drawGradient(x, y, width, height, alpha, left, left, right, right);
   }

   public static void drawGradientTB(float x, float y, float width, float height, float alpha, Color top, Color bottom) {
      drawGradient(x, y, width, height, alpha, bottom, top, bottom, top);
   }

   public static void applyGradientHorizontal(float x, float y, float width, float height, float alpha, Color left, Color right, Runnable content) {
      applyGradient(x, y, width, height, alpha, left, left, right, right, content);
   }

   public static void applyGradientVertical(float x, float y, float width, float height, float alpha, Color top, Color bottom, Runnable content) {
      applyGradient(x, y, width, height, alpha, bottom, top, bottom, top, content);
   }

   public static void applyGradientCornerRL(float x, float y, float width, float height, float alpha, Color bottomLeft, Color topRight, Runnable content) {
      Color mixedColor = ColorUtil.interpolateColorC(topRight, bottomLeft, 0.5F);
      applyGradient(x, y, width, height, alpha, bottomLeft, mixedColor, mixedColor, topRight, content);
   }

   public static void applyGradientCornerLR(float x, float y, float width, float height, float alpha, Color bottomRight, Color topLeft, Runnable content) {
      Color mixedColor = ColorUtil.interpolateColorC(bottomRight, topLeft, 0.5F);
      applyGradient(x, y, width, height, alpha, mixedColor, topLeft, bottomRight, mixedColor, content);
   }

   public static void applyGradient(
      float x, float y, float width, float height, float alpha, Color bottomLeft, Color topLeft, Color bottomRight, Color topRight, Runnable content
   ) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      Matrix3x2f pose = g != null ? new Matrix3x2f(g.pose()) : new Matrix3x2f();
      Vector2f a = pose.transformPosition(x, y, new Vector2f());
      Vector2f b = pose.transformPosition(x + width, y + height, new Vector2f());
      float x0 = Math.min(a.x, b.x);
      float y0 = Math.min(a.y, b.y);
      float w = Math.max(1.0E-4F, Math.abs(b.x - a.x));
      float h = Math.max(1.0E-4F, Math.abs(b.y - a.y));
      int tl = topLeft.getRGB();
      int tr = topRight.getRGB();
      int bl = bottomLeft.getRGB();
      int br = bottomRight.getRGB();
      Draw2D.pushColorMapper((argb, px, py) -> {
         float u = Math.max(0.0F, Math.min(1.0F, (px - x0) / w));
         float v = Math.max(0.0F, Math.min(1.0F, (py - y0) / h));
         int top = ColorUtil.interpolateColor(tl, tr, u);
         int bottom = ColorUtil.interpolateColor(bl, br, u);
         int rgb = ColorUtil.interpolateColor(top, bottom, v) & 0xFFFFFF;
         int contentAlpha = argb >>> 24;
         return Math.round(contentAlpha * alpha) << 24 | rgb;
      });
      try {
         content.run();
      } finally {
         Draw2D.popColorMapper();
      }
   }

   private static int rgba(Color c, int alpha) {
      return alpha << 24 | c.getRGB() & 0xFFFFFF;
   }
}
