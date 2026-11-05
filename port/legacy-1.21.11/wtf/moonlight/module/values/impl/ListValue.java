package wtf.moonlight.module.values.impl;

import java.util.Arrays;
import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

public class ListValue extends Value {
   private int index;
   public String[] modes;

   public ListValue(String name, String[] modes, String current, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.modes = modes;
      this.index = Arrays.asList(modes).indexOf(current);
   }

   public ListValue(String name, String[] modes, String current, Module module) {
      super(name, module, () -> true);
      this.modes = modes;
      this.index = Arrays.asList(modes).indexOf(current);
   }

   public boolean is(String mode) {
      return this.getValue().equals(mode);
   }

   public String getValue() {
      try {
         return this.index >= 0 && this.index < this.modes.length ? this.modes[this.index] : this.modes[0];
      } catch (ArrayIndexOutOfBoundsException var2) {
         return "ERROR";
      }
   }

   public void setValue(String mode) {
      this.index = Arrays.asList(this.modes).indexOf(mode);
   }

   public void setValue(int mode) {
      this.index = mode;
   }

   public int getIndex() {
      return this.index;
   }

   public String[] getModes() {
      return this.modes;
   }

   public void setIndex(int index) {
      this.index = index;
   }
}
