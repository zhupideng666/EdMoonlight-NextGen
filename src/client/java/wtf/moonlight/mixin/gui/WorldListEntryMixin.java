package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

@Mixin(WorldSelectionList.WorldListEntry.class)
public abstract class WorldListEntryMixin {
   @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final
   private net.minecraft.world.level.storage.LevelSummary summary;

  /** menuJoin: the camera stays at the world list while the world loads. */
   @Inject(method = "joinWorld", at = @At("HEAD"))
   private void ed$menuJoin(CallbackInfo ci) {
      Hooks.handler().menuJoin(true, this.summary.getLevelName(), net.minecraft.client.resources.language.I18n.get("menu.singleplayer"));
   }
}
