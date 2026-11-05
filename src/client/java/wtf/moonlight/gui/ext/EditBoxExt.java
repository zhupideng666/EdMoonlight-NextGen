package wtf.moonlight.gui.ext;

import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Private EditBox state for the out-of-world text field (implemented by {@code mixin.gui.EditBoxMixin}). */
public interface EditBoxExt {
   int ed$cursorPos();

   int ed$highlightPos();

   @Nullable Component ed$hint();

   boolean ed$editable();

   static EditBoxExt of(net.minecraft.client.gui.components.EditBox box) {
      return (EditBoxExt)box;
   }
}
