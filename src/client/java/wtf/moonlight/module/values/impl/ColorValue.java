package wtf.moonlight.module.values.impl;

import java.awt.Color;
import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.util.render.ColorUtil;

public class ColorValue extends Value {
   private float hue = 0.0F;
   private float saturation = 1.0F;
   private float brightness = 1.0F;
   private float alpha = 1.0F;
   private boolean rainbow = false;
  /** 声明时的颜色（HSBA），右键还原用。 */
   private final float[] defaults;

   public ColorValue(String name, Color color, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.setValue(color);
      this.defaults = new float[]{this.hue, this.saturation, this.brightness, this.alpha};
   }

   public ColorValue(String name, Color color, Module module) {
      super(name, module, () -> true);
      this.setValue(color);
      this.defaults = new float[]{this.hue, this.saturation, this.brightness, this.alpha};
   }

  // Color is immutable: HUD code reads theme colours many times per frame, rebuild only when a component changed
   private Color cached;
   private float cachedHue = Float.NaN, cachedSaturation, cachedBrightness, cachedAlpha;

   public Color getValue() {
      Color c = this.cached;
      if (c == null || this.cachedHue != this.hue || this.cachedSaturation != this.saturation
         || this.cachedBrightness != this.brightness || this.cachedAlpha != this.alpha) {
         c = ColorUtil.applyOpacity(Color.getHSBColor(this.hue, this.saturation, this.brightness), this.alpha);
         this.cachedHue = this.hue;
         this.cachedSaturation = this.saturation;
         this.cachedBrightness = this.brightness;
         this.cachedAlpha = this.alpha;
         this.cached = c;
      }
      return c;
   }

   public Color get() {
      return this.getValue();
   }

   public void setValue(Color color) {
      float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
      this.hue = hsb[0];
      this.saturation = hsb[1];
      this.brightness = hsb[2];
      this.alpha = color.getAlpha() / 255.0F;
   }

   public float getHue() {
      return this.hue;
   }

   public float getSaturation() {
      return this.saturation;
   }

   public float getBrightness() {
      return this.brightness;
   }

   public float getAlpha() {
      return this.alpha;
   }

   public boolean isRainbow() {
      return this.rainbow;
   }

   public void setHue(float hue) {
      this.hue = hue;
   }

   public void setSaturation(float saturation) {
      this.saturation = saturation;
   }

   public void setBrightness(float brightness) {
      this.brightness = brightness;
   }

   public void setAlpha(float alpha) {
      this.alpha = alpha;
   }

   public void setRainbow(boolean rainbow) {
      this.rainbow = rainbow;
   }

   @Override
   public boolean isDefault() {
      return !this.rainbow
         && Math.abs(this.hue - this.defaults[0]) < 1.0E-3F
         && Math.abs(this.saturation - this.defaults[1]) < 1.0E-3F
         && Math.abs(this.brightness - this.defaults[2]) < 1.0E-3F
         && Math.abs(this.alpha - this.defaults[3]) < 1.0E-3F;
   }

   @Override
   public void reset() {
      this.hue = this.defaults[0];
      this.saturation = this.defaults[1];
      this.brightness = this.defaults[2];
      this.alpha = this.defaults[3];
      this.rainbow = false;
   }
}
