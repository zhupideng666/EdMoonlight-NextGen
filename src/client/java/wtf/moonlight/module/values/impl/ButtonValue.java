package wtf.moonlight.module.values.impl;

import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

/**
 * A clickable action row in the ClickGUI (not saved in configs). {@code name} is the button text,
 * {@code caption} the text on the left of the row, read every frame so it can show live state.
 */
public class ButtonValue extends Value {
   private final Supplier<String> caption;
   private final Runnable action;

   public ButtonValue(String name, Module module, Supplier<Boolean> visible, Supplier<String> caption, Runnable action) {
      super(name, module, visible);
      this.caption = caption;
      this.action = action;
   }

   public String getCaption() {
      String text = this.caption == null ? null : this.caption.get();
      return text == null ? "" : text;
   }

   public void press() {
      this.action.run();
   }
}
