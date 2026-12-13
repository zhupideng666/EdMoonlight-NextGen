package wtf.moonlight.module.values.impl;

import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

public class StringValue extends Value {
   private String text;
   private final String defaultText;
   private boolean onlyNumber;

   public StringValue(String name, String text, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.text = text;
      this.defaultText = text;
      this.onlyNumber = false;
   }

   public StringValue(String name, String text, Module module) {
      super(name, module, () -> true);
      this.text = text;
      this.defaultText = text;
   }

   public StringValue(String name, String text, boolean onlyNumber, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.text = text;
      this.defaultText = text;
      this.onlyNumber = onlyNumber;
   }

   public StringValue(String name, String text, boolean onlyNumber, Module module) {
      super(name, module, () -> true);
      this.text = text;
      this.defaultText = text;
      this.onlyNumber = onlyNumber;
   }

   public String getValue() {
      return this.text;
   }

   public String getText() {
      return this.text;
   }

   public boolean isOnlyNumber() {
      return this.onlyNumber;
   }

   public void setText(String text) {
      this.text = text;
   }

   public void setOnlyNumber(boolean onlyNumber) {
      this.onlyNumber = onlyNumber;
   }

   @Override
   public boolean isDefault() {
      return java.util.Objects.equals(this.text, this.defaultText);
   }

   @Override
   public void reset() {
      this.text = this.defaultText;
   }
}
