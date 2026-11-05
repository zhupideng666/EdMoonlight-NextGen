// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import com.cubk.EventTarget;
import java.util.Map;
import java.util.Map.Entry;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "NoFluid",
   category = Categor.Movement
)
public class NoFluid extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "Grim"}, "Vanilla", this);
   public boolean shouldCancel;

   @Override
   public void onDisable() {
      this.shouldCancel = false;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.shouldCancel = false;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue());
      if (mc.player != null) {
         if (!event.isPost()) {
            this.shouldCancel = false;
            Map<BlockPos, Block> searchBlock = PlayerUtil.searchBlocks(2);

            for (Entry<BlockPos, Block> block : searchBlock.entrySet()) {
               boolean checkBlock = mc.level.getBlockState(block.getKey()).getBlock() == Blocks.WATER // EdMoonlight: 1.21 has no separate flowing_* blocks
                  || mc.level.getBlockState(block.getKey()).getBlock() == Blocks.LAVA;
               if (checkBlock) {
                  this.shouldCancel = true;
                  if (this.mode.is("Grim") && this.shouldCancel) {
                     mc.getConnection()
                        .getConnection()
                        .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, block.getKey(), Direction.DOWN));
                     mc.getConnection()
                        .getConnection()
                        .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, block.getKey(), Direction.DOWN));
                  }
               }
            }
         }
      }
   }
}
