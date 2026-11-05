// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.AirBlock;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.SafeWalkEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "SafeWalk",
   category = Categor.Movement
)
public class SafeWalk extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Safe", "Sneak"}, "Safe", this);
   private final BoolValue heldBlocks = new BoolValue("Held Blocks Check", true, this);
   private final BoolValue pitchCheck = new BoolValue("Pitch Check", true, this);
   private final SliderValue minPitch = new SliderValue("Min Pitch", 55.0F, 50.0F, 90.0F, 1.0F, this, this.pitchCheck::get);
   public final SliderValue maxPitch = new SliderValue("Max Pitch", 75.0F, 50.0F, 90.0F, 1.0F, this, this.pitchCheck::get);

   @EventTarget
   public void onSafeWalk(SafeWalkEvent event) {
      if (this.canSafeWalk() && this.mode.is("Safe")) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.canSafeWalk() && this.mode.is("Sneak") && PlayerUtil.blockRelativeToPlayer(0.0, -1.0, 0.0) instanceof AirBlock) {
         event.setSneaking(true);
      }
   }

   public boolean canSafeWalk() {
      return mc.player.onGround()
         && (this.heldBlocks.get() && InventoryUtil.isBlock(mc.player.getMainHandItem()) || !this.heldBlocks.get())
         && (this.pitchCheck.get() && MathUtil.inBetween(this.minPitch.getMin(), this.maxPitch.getMax(), mc.player.xRot) || !this.pitchCheck.get());
   }
}
