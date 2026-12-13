package wtf.moonlight.util.render;

import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.MathUtil;

public class ColorUtil {
   public static int applyOpacity(int color, float opacity) {
      Color old = new Color(color);
      return applyOpacity(old, opacity).getRGB();
   }

   public static Color applyOpacity(Color color, float opacity) {
      opacity = Math.min(1.0F, Math.max(0.0F, opacity));
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), (int)(color.getAlpha() * opacity));
   }

  /** 换掉 alpha：rgb 的低 24 位 + alpha（0..1，夹紧）。 */
   public static int withAlpha(int rgb, float alpha) {
      return Math.round(255.0F * MathUtil.clamp01(alpha)) << 24 | rgb & 0xFFFFFF;
   }

   public static Color withAlpha(Color color, float alpha) {
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.round(255.0F * MathUtil.clamp01(alpha)));
   }

  /** 现有 alpha 乘以 factor（0..1，夹紧）。 */
   public static int scaleAlpha(int argb, float factor) {
      return Math.round((argb >>> 24) * MathUtil.clamp01(factor)) << 24 | argb & 0xFFFFFF;
   }

  /** RGB 线性混合（t 夹紧到 0..1），结果不透明。 */
   public static Color mixRgb(Color from, Color to, float t) {
      t = MathUtil.clamp01(t);
      return new Color(
         Math.round(from.getRed() + (to.getRed() - from.getRed()) * t),
         Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * t),
         Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * t)
      );
   }

  /** RGB 线性混合（t 夹紧到 0..1），结果不透明。 */
   public static int mixRgb(int from, int to, float t) {
      t = MathUtil.clamp01(t);
      int r = Math.round((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * t);
      int g = Math.round((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * t);
      int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
      return 0xFF000000 | r << 16 | g << 8 | b;
   }

  /** ARGB 四个通道都线性混合（t 夹紧到 0..1）。 */
   public static int mixArgb(int from, int to, float t) {
      t = MathUtil.clamp01(t);
      int a = Math.round((from >>> 24) + ((to >>> 24) - (from >>> 24)) * t);
      int r = Math.round((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * t);
      int g = Math.round((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * t);
      int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
      return a << 24 | r << 16 | g << 8 | b;
   }

   public static Color applyOpacity3(int color, float opacity) {
      Color old = new Color(color);
      return applyOpacity(old, opacity);
   }

   public static Color reAlpha(Color color, int alpha) {
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
   }

   public static int getRainbow(int counter) {
      return Color.HSBtoRGB(getRainbowHSB(counter)[0], getRainbowHSB(counter)[1], getRainbowHSB(counter)[2]);
   }

   public static float[] getRainbowHSB(int counter) {
      int width = 20;
      double rainbowState = Math.ceil(System.currentTimeMillis() - counter * 20L) / 8.0;
      rainbowState %= 360.0;
      float hue = (float)(rainbowState / 360.0);
      float saturation = Client.INSTANCE.getModuleManager().getModule(Interface.class).mainColor.getSaturation();
      float brightness = Client.INSTANCE.getModuleManager().getModule(Interface.class).mainColor.getBrightness();
      return new float[]{hue, saturation, brightness};
   }

   public static int astolfoRainbow(int delay, int offset, int index) {
      double rainbowDelay = Math.ceil(System.currentTimeMillis() + (long)delay * index) / offset;
      double var5;
      return Color.getHSBColor((float)((var5 = rainbowDelay % 360.0) / 360.0) < 0.5 ? -((float)(var5 / 360.0)) : (float)(var5 / 360.0), 0.5F, 1.0F).getRGB();
   }

   public static int fadeBetween(int startColor, int endColor, float progress) {
      if (progress > 1.0F) {
         progress = 1.0F - progress % 1.0F;
      }

      return fadeTo(startColor, endColor, progress);
   }

   public static int fadeTo(int startColor, int endColor, float progress) {
      float invert = 1.0F - progress;
      int r = (int)((startColor >> 16 & 0xFF) * invert + (endColor >> 16 & 0xFF) * progress);
      int g = (int)((startColor >> 8 & 0xFF) * invert + (endColor >> 8 & 0xFF) * progress);
      int b = (int)((startColor & 0xFF) * invert + (endColor & 0xFF) * progress);
      int a = (int)((startColor >> 24 & 0xFF) * invert + (endColor >> 24 & 0xFF) * progress);
      return (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
   }

   public static int reAlpha(int color, float alpha) {
      Color c = new Color(color);
      float r = 0.003921569F * c.getRed();
      float g = 0.003921569F * c.getGreen();
      float b = 0.003921569F * c.getBlue();
      return new Color(r, g, b, alpha).getRGB();
   }

   public static Color getRainbow() {
      return new Color(Color.HSBtoRGB((float)(Minecraft.getInstance().player.tickCount / 50.0 + Math.sin(0.032)) % 1.0F, 0.5F, 1.0F));
   }

   public static int getRainbow(int speed, int offset) {
      return Color.HSBtoRGB((float)((System.currentTimeMillis() + offset * 10L) % speed) / speed, 0.55F, 0.9F);
   }

   public static int interpolateInt(int oldValue, int newValue, double interpolationValue) {
      return interpolate(oldValue, newValue, (float)interpolationValue).intValue();
   }

   public static Double interpolate(double oldValue, double newValue, double interpolationValue) {
      return oldValue + (newValue - oldValue) * interpolationValue;
   }

   public static int interpolateColor(int color1, int color2, float amount) {
      amount = Math.min(1.0F, Math.max(0.0F, amount));
      Color cColor1 = new Color(color1);
      Color cColor2 = new Color(color2);
      return interpolateColorC(cColor1, cColor2, amount).getRGB();
   }

   public static Color interpolateColorC(Color color1, Color color2, float amount) {
      amount = Math.min(1.0F, Math.max(0.0F, amount));
      return new Color(
         interpolateInt(color1.getRed(), color2.getRed(), amount),
         interpolateInt(color1.getGreen(), color2.getGreen(), amount),
         interpolateInt(color1.getBlue(), color2.getBlue(), amount),
         interpolateInt(color1.getAlpha(), color2.getAlpha(), amount)
      );
   }

   public static int interpolateColor2(Color color1, Color color2, float fraction) {
      int red = (int)(color1.getRed() + (color2.getRed() - color1.getRed()) * fraction);
      int green = (int)(color1.getGreen() + (color2.getGreen() - color1.getGreen()) * fraction);
      int blue = (int)(color1.getBlue() + (color2.getBlue() - color1.getBlue()) * fraction);
      int alpha = (int)(color1.getAlpha() + (color2.getAlpha() - color1.getAlpha()) * fraction);

      try {
         return new Color(red, green, blue, alpha).getRGB();
      } catch (Exception var8) {
         return -1;
      }
   }

   public static int getColorFromPercentage(float percentage) {
      return Color.HSBtoRGB(Math.min(1.0F, Math.max(0.0F, percentage)) / 3.0F, 0.9F, 0.9F);
   }

   public static int darker(int color) {
      return darker(color, 0.6F);
   }

   public static int darker(int color, float factor) {
      int r = (int)((color >> 16 & 0xFF) * factor);
      int g = (int)((color >> 8 & 0xFF) * factor);
      int b = (int)((color & 0xFF) * factor);
      int a = color >> 24 & 0xFF;
      return (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF | (a & 0xFF) << 24;
   }

   public static int getRedFromColor(int color) {
      return color >> 16 & 0xFF;
   }

   public static int getGreenFromColor(int color) {
      return color >> 8 & 0xFF;
   }

   public static int getBlueFromColor(int color) {
      return color & 0xFF;
   }

   public static int getAlphaFromColor(int color) {
      return color >> 24 & 0xFF;
   }

   public static int getOverallColorFrom(int color1, int color2, float percentTo2) {
      int finalRed = (int)MathUtil.lerp((float)(color1 >> 16 & 0xFF), (float)(color2 >> 16 & 0xFF), percentTo2);
      int finalGreen = (int)MathUtil.lerp((float)(color1 >> 8 & 0xFF), (float)(color2 >> 8 & 0xFF), percentTo2);
      int finalBlue = (int)MathUtil.lerp((float)(color1 & 0xFF), (float)(color2 & 0xFF), percentTo2);
      int finalAlpha = (int)MathUtil.lerp((float)(color1 >> 24 & 0xFF), (float)(color2 >> 24 & 0xFF), percentTo2);
      return new Color(finalRed, finalGreen, finalBlue, finalAlpha).getRGB();
   }

   public static Color brighter(Color color, float FACTOR) {
      int r = color.getRed();
      int g = color.getGreen();
      int b = color.getBlue();
      int alpha = color.getAlpha();
      int i = (int)(1.0 / (1.0 - FACTOR));
      if (r == 0 && g == 0 && b == 0) {
         return new Color(i, i, i, alpha);
      } else {
         if (r > 0 && r < i) {
            r = i;
         }

         if (g > 0 && g < i) {
            g = i;
         }

         if (b > 0 && b < i) {
            b = i;
         }

         return new Color(Math.min((int)(r / FACTOR), 255), Math.min((int)(g / FACTOR), 255), Math.min((int)(b / FACTOR), 255), alpha);
      }
   }

   public static int getColor(int red, int green, int blue, int alpha) {
      int color = 0;
      color |= alpha << 24;
      color |= red << 16;
      color |= green << 8;
      return color | blue;
   }

   public static int swapAlpha(int color, float alpha) {
      int f = color >> 16 & 0xFF;
      int f1 = color >> 8 & 0xFF;
      int f2 = color & 0xFF;
      return getColor(f, f1, f2, (int)alpha);
   }

   public static int getHealthColor(LivingEntity player) {
      float f = player.getHealth();
      float f1 = player.getMaxHealth();
      float f2 = Math.max(0.0F, Math.min(f, f1) / f1);
      return Color.HSBtoRGB(f2 / 3.0F, 0.75F, 1.0F) | 0xFF000000;
   }

   public static Color getGradientOffset(Color color1, Color color2, double offset) {
      if (offset > 1.0) {
         double inverse_percent = offset % 1.0;
         int redPart = (int)offset;
         offset = redPart % 2 == 0 ? inverse_percent : 1.0 - inverse_percent;
      }

      double inverse_percent = 1.0 - offset;
      int redPart = (int)(color1.getRed() * inverse_percent + color2.getRed() * offset);
      int greenPart = (int)(color1.getGreen() * inverse_percent + color2.getGreen() * offset);
      int bluePart = (int)(color1.getBlue() * inverse_percent + color2.getBlue() * offset);
      return new Color(redPart, greenPart, bluePart);
   }
}
