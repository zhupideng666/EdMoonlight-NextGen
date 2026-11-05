package wtf.moonlight.mixin.gui;

import java.util.List;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.world.level.storage.LevelSummary;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.WorldListExt;

/** ed$poll = the head of vanilla extractWidgetRenderState (the orbit page does not draw the list widget). */
@Mixin(WorldSelectionList.class)
public abstract class WorldSelectionListMixin implements WorldListExt {
   @Shadow
   private @Nullable List<LevelSummary> currentlyDisplayedLevels;

   @Shadow
   private @Nullable List<LevelSummary> pollLevelsIgnoreErrors() {
      throw new AssertionError();
   }

   @Shadow
   private void handleNewLevels(@Nullable List<LevelSummary> levels) {
      throw new AssertionError();
   }

   @Override
   public void ed$poll() {
      List<LevelSummary> newLevels = this.pollLevelsIgnoreErrors();
      if (newLevels != this.currentlyDisplayedLevels) {
         this.handleNewLevels(newLevels);
      }
   }
}
