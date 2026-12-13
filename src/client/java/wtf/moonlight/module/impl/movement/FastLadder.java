package wtf.moonlight.module.impl.movement;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.util.player.BlockUtil;

// 等价实现
@ModuleInfo(
   name = "FastLadder",
   category = Categor.Movement
)
public class FastLadder extends Module {
   private final List<BlockPos> blockLadder = new ArrayList<>();
  // read by LivingEntity.onClimbable()
   public static boolean cancel = false;
   private boolean normalClimb = false;

   public static boolean suppressesClimbing() {
      if (!cancel || wtf.moonlight.Client.INSTANCE.getModuleManager() == null) {
         return false;
      }
      FastLadder module = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(FastLadder.class);
      return module != null && module.isEnabled();
   }

   private void reset() {
      this.blockLadder.clear();
      this.normalClimb = false;
      cancel = false;
   }

   @Override
   public void onDisable() {
      this.reset();
      super.onDisable();
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null || mc.level == null || mc.getConnection() == null) {
         this.reset();
         return;
      }

      if (!mc.player.onClimbable()) {
         this.normalClimb = false;
         cancel = false;
         this.blockLadder.clear();
      }

      if (!mc.player.onClimbable() && !cancel) {
         return;
      }

      if (this.normalClimb && mc.player.onClimbable()) {
         return;
      }

      if (mc.player.onClimbable() && mc.options.keyJump.isDown()) {
         this.blockLadder.clear();
         cancel = false;
         this.normalClimb = true;
         return;
      }

      for (Entry<BlockPos, Block> entry : this.searchBlocks(4).entrySet()) {
         BlockPos block = entry.getKey();
         Block value = entry.getValue();
         if (value instanceof LadderBlock && !this.blockLadder.contains(block)) {
            this.blockLadder.add(block);
         }
      }

      if (!this.blockLadder.isEmpty()) {
         for (BlockPos block : this.blockLadder) {
            mc.getConnection()
               .getConnection()
               .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, block, Direction.DOWN));
         }

         if (mc.player.onClimbable()) {
            cancel = true;
         }
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.reset();
   }

   public Map<BlockPos, Block> searchBlocks(int radius) {
      Map<BlockPos, Block> blocks = new HashMap<>();
      LocalPlayer thePlayer = mc.player;
      if (thePlayer == null) {
         return blocks;
      }

      for (int x = radius; x >= -radius + 1; x--) {
         for (int y = radius; y >= -radius + 1; y--) {
            for (int z = radius; z >= -radius + 1; z--) {
               BlockPos blockPos = BlockPos.containing(thePlayer.getX() + x, thePlayer.getY() + y, thePlayer.getZ() + z);
               Block block = BlockUtil.getBlock(blockPos);
               if (block != null) {
                  blocks.put(blockPos, block);
               }
            }
         }
      }

      return blocks;
   }
}
