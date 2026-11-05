package wtf.moonlight.util.render;

import java.awt.Color;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.engine.Draw2D;

/** Rounded shapes; 1.8 drew these with dedicated shaders, now all go through the shape pipeline. */
public class RoundedUtil implements InstanceAccess {
   public static void drawRound(float x, float y, float width, float height, float radius, Color color) {
      drawRound(x, y, width, height, radius, false, color);
   }

   public static void drawGradientHorizontal(float x, float y, float width, float height, float radius, Color left, Color right) {
      drawGradientRound(x, y, width, height, radius, left, left, right, right);
   }

   /**
    * Progress ring as in the 1.8 circle-arc shader: the ring sits inside a (radius + 10) box at (x, y),
    * {@code progress} 0..1 of a full turn, {@code change} flips the direction.
    */
   public static void drawCircle(float x, float y, float radius, float progress, int change, Color color, float smoothness) {
      float wh = radius + 10.0F;
      float cx = x + wh / 2.0F;
      float cy = y + wh / 2.0F;
      float r = radius / 2.0F + 0.5F;
      float sweep = Math.max(0.0F, Math.min(1.0F, progress)) * 360.0F;
      if (change == 0) {
         Draw2D.arc(cx, cy, r, 1.0F, 0.0F, sweep, color.getRGB());
      } else {
         Draw2D.arc(cx, cy, r, 1.0F, 360.0F - sweep, 360.0F, color.getRGB());
      }
   }

   public static void setColor(int color) {
      RenderUtil.color(color);
   }

   public static void resetColor() {
      RenderUtil.resetColor();
   }

   public static void color(double red, double green, double blue, double alpha) {
      RenderUtil.color(red, green, blue, alpha);
   }

   public static void drawGradientVertical(float x, float y, float width, float height, float radius, Color top, Color bottom) {
      drawGradientRound(x, y, width, height, radius, bottom, top, bottom, top);
   }

   public static void drawGradientCornerLR(float x, float y, float width, float height, float radius, Color topLeft, Color bottomRight) {
      Color mixedColor = ColorUtil.interpolateColorC(topLeft, bottomRight, 0.5F);
      drawGradientRound(x, y, width, height, radius, mixedColor, topLeft, bottomRight, mixedColor);
   }

   public static void drawGradientCornerRL(float x, float y, float width, float height, float radius, Color bottomLeft, Color topRight) {
      Color mixedColor = ColorUtil.interpolateColorC(topRight, bottomLeft, 0.5F);
      drawGradientRound(x, y, width, height, radius, bottomLeft, mixedColor, mixedColor, topRight);
   }

   public static void drawGradientRound(
      float x, float y, float width, float height, float radius, Color bottomLeft, Color topLeft, Color bottomRight, Color topRight
   ) {
      Draw2D.roundGradient(x, y, width, height, radius, topLeft.getRGB(), topRight.getRGB(), bottomLeft.getRGB(), bottomRight.getRGB());
   }

   public static void drawRound(float x, float y, float width, float height, float radius, boolean blur, Color color) {
      if (blur) {
         // 1.8 的 blur 参数只是把边缘柔化
         Draw2D.shadow(x, y, width, height, radius, 2.0F, color.getRGB());
      } else {
         Draw2D.round(x, y, width, height, radius, color.getRGB());
      }
   }

   public static void drawRoundOutline(float x, float y, float width, float height, float radius, float outlineThickness, Color color, Color outlineColor) {
      if (color.getAlpha() > 0) {
         Draw2D.round(x, y, width, height, radius, color.getRGB());
      }

      if (outlineThickness > 0.0F && outlineColor.getAlpha() > 0) {
         // 1.8 的描边画在矩形外侧
         Draw2D.roundOutline(x - outlineThickness, y - outlineThickness, width + outlineThickness * 2.0F, height + outlineThickness * 2.0F,
            radius + outlineThickness, outlineThickness, outlineColor.getRGB());
      }
   }

   /** 用 RenderUtil.bindTexture 绑定的贴图画圆角图片（1.8 用当前 GL 绑定的贴图）。 */
   public static void drawRoundTextured(float x, float y, float width, float height, float radius, float alpha) {
      RenderUtil.drawBoundTexture(x, y, width, height, 0.0F, 0.0F, 1.0F, 1.0F, radius, ColorUtil.applyOpacity(-1, alpha));
   }
}
