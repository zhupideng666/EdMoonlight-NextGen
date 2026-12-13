package wtf.moonlight.module.impl.movement;

import com.cubk.EventTarget;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.misc.BlockAABBEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;

/**
 * Legacy Client Jesus 的 NCP / Vanilla 模式：
 * 脚下液体当整格方块碰撞（人在液体里或潜行时不生效），身体泡在液体里而眼睛在空气中时 motionY = 0.08 浮上来；
 * NCP 额外在站在液面上时每隔一个移动包把 Y 压低 0.001（让 NCP 认为在液体里）。
 */
@ModuleInfo(
   name = "Jesus",
   category = Categor.Movement
)
public class Jesus extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"NCP", "Vanilla", "Vulcan 2.9.1", "Retro"}, "NCP", this);
   private final wtf.moonlight.module.submode.ModeHost riseModes = wtf.moonlight.module.submode.ModeHost.of(this, this.mode);
   {
  //  (CCBlueX) LiquidWalkVulcan291
      this.riseModes.add(new wtf.moonlight.module.impl.movement.jesus.VulcanJesus("Vulcan 2.9.1", this));
  // Retro 2.7 Jesus（BlocksMC / Vulcan）
      this.riseModes.add(new wtf.moonlight.module.impl.movement.jesus.RetroJesus("Retro", this));
   }
   private boolean nextTick;

   @Override
   public void onDisable() {
      if (mc.player != null && mc.player.isInWater() && !this.riseModes.isAnySelected()) {
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(0.0, m.y, 0.0);
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      if (mc.player == null || mc.player.isShiftKeyDown() || this.riseModes.isAnySelected()) {
         return;
      }

      if (collideBlock(mc.player.getBoundingBox(), b -> b instanceof LiquidBlock) && this.eyesInAir()) {
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, 0.08, m.z);
      }
   }

   @EventTarget
   public void onBlockAABB(BlockAABBEvent event) {
      if (mc.player == null || !(event.getBlock() instanceof LiquidBlock) || mc.player.isShiftKeyDown() || this.riseModes.isAnySelected()) {
         return;
      }

      if (!collideBlock(mc.player.getBoundingBox(), b -> b instanceof LiquidBlock)) {
         BlockPos pos = event.getBlockPos();
         event.setBoundingBox(new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1));
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null || !this.mode.is("NCP")) {
         return;
      }

      AABB bb = mc.player.getBoundingBox();
      if (collideBlock(new AABB(bb.minX, bb.minY - 0.01, bb.minZ, bb.maxX, bb.maxY, bb.maxZ), b -> b instanceof LiquidBlock)) {
         this.nextTick = !this.nextTick;
         if (this.nextTick) {
            event.setY(event.getY() - 0.001);
         }
      }
   }

  /** 1.8 isInsideOfMaterial(Material.air)：眼睛所在方块是空气。 */
   private boolean eyesInAir() {
      return mc.level.getBlockState(BlockPos.containing(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ())).isAir();
   }

  /**  BlockUtils.collideBlock：碰撞箱底面 Y 那一层覆盖到的所有方块都满足条件。 */
   private static boolean collideBlock(AABB box, Predicate<Block> collide) {
      int y = Mth.floor(box.minY);
      for (int x = Mth.floor(box.minX); x < Mth.floor(box.maxX) + 1; x++) {
         for (int z = Mth.floor(box.minZ); z < Mth.floor(box.maxZ) + 1; z++) {
            if (!collide.test(mc.level.getBlockState(new BlockPos(x, y, z)).getBlock())) {
               return false;
            }
         }
      }

      return true;
   }
}
