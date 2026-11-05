package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.EditBoxExt;

@Mixin(EditBox.class)
public abstract class EditBoxMixin implements EditBoxExt {
   @Shadow
   private int cursorPos;
   @Shadow
   private int highlightPos;
   @Shadow
   private @Nullable Component hint;
   @Shadow
   private boolean isEditable;

   @Override
   public int ed$cursorPos() {
      return this.cursorPos;
   }

   @Override
   public int ed$highlightPos() {
      return this.highlightPos;
   }

   @Override
   public @Nullable Component ed$hint() {
      return this.hint;
   }

   @Override
   public boolean ed$editable() {
      return this.isEditable;
   }
}
