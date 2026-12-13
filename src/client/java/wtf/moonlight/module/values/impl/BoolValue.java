package wtf.moonlight.module.values.impl;

import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

public class BoolValue extends Value {
   private boolean value;
   private final boolean defaultValue;
   public float anim;

   public BoolValue(String name, boolean value, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.value = value;
      this.defaultValue = value;
   }

   public BoolValue(String name, boolean value, Module module) {
      super(name, module, () -> true);
      this.value = value;
      this.defaultValue = value;
   }

   public BoolValue(String name, boolean value) {
      super(name, null, () -> true);
      this.value = value;
      this.defaultValue = value;
   }

   public boolean get() {
      return this.value;
   }

   public void toggle() {
      this.value = !this.value;
   }

   public void set(boolean value) {
      this.value = value;
   }

   @Override
   public boolean isDefault() {
      return this.value == this.defaultValue;
   }

   @Override
   public void reset() {
      this.value = this.defaultValue;
   }
}
