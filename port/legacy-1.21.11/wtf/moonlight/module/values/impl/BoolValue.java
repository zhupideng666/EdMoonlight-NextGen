package wtf.moonlight.module.values.impl;

import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

public class BoolValue extends Value {
   private boolean value;
   public float anim;

   public BoolValue(String name, boolean value, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.value = value;
   }

   public BoolValue(String name, boolean value, Module module) {
      super(name, module, () -> true);
      this.value = value;
   }

   public BoolValue(String name, boolean value) {
      super(name, null, () -> true);
      this.value = value;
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
}
