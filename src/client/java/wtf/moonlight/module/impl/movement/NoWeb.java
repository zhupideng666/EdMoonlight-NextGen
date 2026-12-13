// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WebBlock;

import com.cubk.EventTarget;
import java.util.Map;
import java.util.Map.Entry;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "NoWeb",
   category = Categor.Movement
)
public class NoWeb extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "Grim", "Intave", "Modern", "Edge"}, "Vanilla", this);
   public final BoolValue noDown = new BoolValue("No Down", true, this, () -> this.mode.is("Intave"));
   public final BoolValue upAndDown = new BoolValue("Up And Down", true, this, () -> this.mode.is("Intave") && this.noDown.get());

   private final wtf.moonlight.module.values.impl.SliderValue modernSpeed = new wtf.moonlight.module.values.impl.SliderValue("Speed", 0.35F, 0.05F, 1.0F, 0.05F, this, () -> this.mode.is("Modern"));
   private final BoolValue modernVertical = new BoolValue("Vertical", true, this, () -> this.mode.is("Modern"));

  /** Modern (NTE) NoWeb：在网里移动时把速度拉到至少 Speed，按跳跃/潜行上下 ±Speed（移动前执行，网的减速照常生效）。 */
   @EventTarget
   public void onUpdate(wtf.moonlight.events.player.UpdateEvent event) {
      if (!this.mode.is("Modern") || mc.player == null || !this.inWebBox()) {
         return;
      }

      double value = this.modernSpeed.getValue();
      if (wtf.moonlight.util.player.MovementUtil.isMoving()) {
         wtf.moonlight.util.player.MovementUtil.strafe(Math.max(wtf.moonlight.util.player.MovementUtil.getSpeed(), value));
      }

      if (this.modernVertical.get()) {
         if (mc.options.keyJump.isDown()) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, value, mc.player.getDeltaMovement().z);
         } else if (mc.options.keyShift.isDown()) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -value, mc.player.getDeltaMovement().z);
         }
      }
   }

  /**
  * Edge 3.0.0 FastWeb (set at WebBlock.entityInside there; here at the next aiStep head, nothing touches the
  * motion in between): horizontal 0.5 after 2 ground ticks, else 0.35, along the input direction (stop without
  * input); vertical 1.4 holding jump, else -3.6. The web's 0.25 / 0.05 stuck multiplier still applies.
  */
   @EventTarget
   public void onEdgeUpdate(wtf.moonlight.events.player.UpdateEvent event) {
      if (!this.mode.is("Edge") || mc.player == null || !this.inWebBox()) {
         return;
      }
      if (wtf.moonlight.util.player.MovementUtil.isMoving()) {
         wtf.moonlight.util.player.MovementUtil.strafe(mc.player.ed().onGroundTicks >= 2 ? 0.5 : 0.35);
      } else {
         wtf.moonlight.util.player.MovementUtil.stopXZ();
      }
      mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.options.keyJump.isDown() ? 1.4 : -3.6, mc.player.getDeltaMovement().z);
   }

   private boolean inWebBox() {
      net.minecraft.world.phys.AABB box = mc.player.getBoundingBox();
      for (int x = (int)Math.floor(box.minX); x <= (int)Math.floor(box.maxX); x++) {
         for (int y = (int)Math.floor(box.minY); y <= (int)Math.floor(box.maxY); y++) {
            for (int z = (int)Math.floor(box.minZ); z <= (int)Math.floor(box.maxZ); z++) {
               if (mc.level.getBlockState(new BlockPos(x, y, z)).is(net.minecraft.world.level.block.Blocks.COBWEB)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue());
      if (mc.player.isInWeb()) {
         String var2 = this.mode.getValue();
         switch (var2) {
            case "Vanilla":
               mc.player.setInWeb(false);
               break;
            case "Grim":
               Map<BlockPos, Block> searchBlock = PlayerUtil.searchBlocks(2);

               for (Entry<BlockPos, Block> blockx : searchBlock.entrySet()) {
                  if (mc.level.getBlockState(blockx.getKey()).getBlock() instanceof WebBlock) {
                     mc.getConnection()
                        .getConnection()
                        .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, blockx.getKey(), Direction.DOWN));
                     mc.getConnection()
                        .getConnection()
                        .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, blockx.getKey(), Direction.DOWN));
                  }
               }

               mc.player.setInWeb(false);
               break;
            case "Intave":
               Map<BlockPos, Block> searchBlock2 = PlayerUtil.searchBlocks(2);

               for (Entry<BlockPos, Block> block : searchBlock2.entrySet()) {
                  if (mc.level.getBlockState(block.getKey()).getBlock() instanceof WebBlock && this.noDown.get()) {
                     if (this.upAndDown.get()) {
                        if (mc.options.keyShift.isDown()) {
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -0.2, mc.player.getDeltaMovement().z);
                        } else if (mc.options.keyJump.isDown()) {
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.tickCount % 2 == 0 ? 0.2 : -0.01, mc.player.getDeltaMovement().z);
                        } else {
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -0.01, mc.player.getDeltaMovement().z);
                        }
                     } else {
                        mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -0.01, mc.player.getDeltaMovement().z);
                     }
                  }
               }
         }
      }
   }
}
