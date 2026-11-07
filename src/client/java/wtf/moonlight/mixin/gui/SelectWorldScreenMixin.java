package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.SelectWorldScreenExt;

@Mixin(SelectWorldScreen.class)
public abstract class SelectWorldScreenMixin implements SelectWorldScreenExt {
   @Shadow
   private @Nullable WorldSelectionList list;
   @Shadow
   private @Nullable Button playWorldButton;

   @Override
   public @Nullable WorldSelectionList ed$list() {
      return this.list;
   }

   @Override
   public @Nullable Button ed$selectButton() {
      return this.playWorldButton;
   }
}
