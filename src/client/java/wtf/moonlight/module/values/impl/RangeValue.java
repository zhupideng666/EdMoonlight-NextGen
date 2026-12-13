package wtf.moonlight.module.values.impl;

import java.util.function.Supplier;
import net.minecraft.util.Mth;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.util.MathUtil;

public class RangeValue extends Value {
   private float low;
   private float high;
   private final float defaultLow;
   private final float defaultHigh;
   private final float min;
   private final float max;
   private final float increment;

   public RangeValue(String name, float low, float high, float min, float max, float increment, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.min = min;
      this.max = max;
      this.increment = increment;
      this.setRange(low, high);
      this.defaultLow = this.low;
      this.defaultHigh = this.high;
   }

   public RangeValue(String name, float low, float high, float min, float max, Module module, Supplier<Boolean> visible) {
      this(name, low, high, min, max, 1.0F, module, visible);
   }

   public RangeValue(String name, float low, float high, float min, float max, float increment, Module module) {
      this(name, low, high, min, max, increment, module, () -> true);
   }

   public RangeValue(String name, float low, float high, float min, float max, Module module) {
      this(name, low, high, min, max, 1.0F, module, () -> true);
   }

  /** 每次调用返回 [low, high] 内的随机值；low>=high 时返回 low。 */
   public Float getValue() {
      float lo = this.getLow();
      float hi = this.getHigh();
      return lo >= hi ? lo : (float)MathUtil.getRandom((double)lo, (double)hi);
   }

   public float getLow() {
      return Mth.clamp(this.low, this.min, this.max);
   }

   public float getHigh() {
      return Mth.clamp(this.high, this.min, this.max);
   }

   public void setLow(float value) {
      this.low = Mth.clamp(value, this.min, this.getHigh());
   }

   public void setHigh(float value) {
      this.high = Mth.clamp(value, this.getLow(), this.max);
   }

   public void setRange(float low, float high) {
      float lo = Mth.clamp(Math.min(low, high), this.min, this.max);
      float hi = Mth.clamp(Math.max(low, high), this.min, this.max);
      this.low = lo;
      this.high = hi;
   }

   public float getMin() {
      return this.min;
   }

   public float getMax() {
      return this.max;
   }

   public float getIncrement() {
      return this.increment;
   }

   @Override
   public boolean isDefault() {
      return Math.abs(this.getLow() - this.defaultLow) < 1.0E-4F && Math.abs(this.getHigh() - this.defaultHigh) < 1.0E-4F;
   }

   @Override
   public void reset() {
      this.setRange(this.defaultLow, this.defaultHigh);
   }
}
