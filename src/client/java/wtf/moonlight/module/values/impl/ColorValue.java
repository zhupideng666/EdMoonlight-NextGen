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

   public ColorValue(String name, Color color, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.setValue(color);
   }

   public ColorValue(String name, Color color, Module module) {
      super(name, module, () -> true);
      this.setValue(color);
   }

   public Color getValue() {
      return ColorUtil.applyOpacity(Color.getHSBColor(this.hue, this.saturation, this.brightness), this.alpha);
   }

   public Color get() {
      return ColorUtil.applyOpacity(Color.getHSBColor(this.hue, this.saturation, this.brightness), this.alpha);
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
}
