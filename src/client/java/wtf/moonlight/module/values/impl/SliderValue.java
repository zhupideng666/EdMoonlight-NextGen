package wtf.moonlight.module.values.impl;

import java.util.function.Supplier;
import net.minecraft.util.Mth;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

public class SliderValue extends Value {
   private float value;
   private final float defaultValue;
   private final float min;
   private final float max;
   private final float increment;

   public SliderValue(String name, float value, float min, float max, float increment, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.value = value;
      this.defaultValue = value;
      this.min = min;
      this.max = max;
      this.increment = increment;
   }

   public SliderValue(String name, float value, float min, float max, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.value = value;
      this.defaultValue = value;
      this.min = min;
      this.max = max;
      this.increment = 1.0F;
   }

   public SliderValue(String name, float value, float min, float max, float increment, Module module) {
      super(name, module, () -> true);
      this.value = value;
      this.defaultValue = value;
      this.min = min;
      this.max = max;
      this.increment = increment;
   }

   public SliderValue(String name, float value, float min, float max, Module module) {
      super(name, module, () -> true);
      this.value = value;
      this.defaultValue = value;
      this.min = min;
      this.max = max;
      this.increment = 1.0F;
   }

   public Float getValue() {
      return Mth.clamp(this.value, this.getMin(), this.getMax());
   }

   public void setValue(float value) {
      this.value = Mth.clamp(value, this.getMin(), this.getMax());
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
      return Math.abs(this.getValue() - Mth.clamp(this.defaultValue, this.min, this.max)) < 1.0E-4F;
   }

   @Override
   public void reset() {
      this.setValue(this.defaultValue);
   }
}
