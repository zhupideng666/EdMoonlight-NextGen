package wtf.moonlight.util.player;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * Cryptix 2.7（1.8.9）移植公用的小工具：MovementUtils / Utils 里各模式用到的那几个函数。
 *
 * <p>Cryptix 的 offGroundTicks / onGroundTicks 在 onUpdateWalkingPlayer 开头（本 tick 移动之后）计数；
 * NextGen 的 {@code ed().offGroundTicks} 在 Entity.tick 开头计数，读到的是上一 tick 移动后的状态，慢一拍。
 * Cryptix 的模式按 tick 号写死了动作（第 4 tick 压 Y 等），所以用这里自己的计数：在 MotionEvent PRE 调 {@link #update()}。</p>
 */
public final class CryptixMove implements InstanceAccess {
   public static int offGroundTicks;
   public static int onGroundTicks;
   private static int lastTick = Integer.MIN_VALUE;

   private CryptixMove() {
   }

   /** 每 tick 只计一次（多个模块同 tick 调用不会重复加）。中间断过（模块刚开）就按当前状态从 1 开始。 */
   public static void update() {
      if (mc.player == null) {
         return;
      }

      int tick = mc.player.tickCount;
      if (tick == lastTick) {
         return;
      }

      boolean continuous = tick == lastTick + 1;
      lastTick = tick;
      if (mc.player.onGround()) {
         onGroundTicks = continuous ? onGroundTicks + 1 : 1;
         offGroundTicks = 0;
      } else {
         offGroundTicks = continuous ? offGroundTicks + 1 : 1;
         onGroundTicks = 0;
      }
   }

   public static boolean speedPotion() {
      return MovementUtil.getSpeedEffect() > 0;
   }

   public static double motionY() {
      return mc.player.getDeltaMovement().y;
   }

   public static void setMotionY(double y) {
      Vec3 m = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(m.x, y, m.z);
   }

   public static void addMotionY(double y) {
      setMotionY(motionY() + y);
   }

   /** Utils.setMotion：水平速度乘系数。 */
   public static void multiplyXZ(double factor) {
      Vec3 m = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(m.x * factor, m.y, m.z * factor);
   }

   public static void strafe() {
      MovementUtil.strafe();
   }

   public static void strafe(double speed) {
      MovementUtil.strafe(speed);
   }

   /** MovementUtils.strafe(speed, false)：没按移动键也照样设速度。 */
   public static void strafeAlways(double speed) {
      double yaw = MovementUtil.getDirection();
      Vec3 m = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(-Math.sin(yaw) * speed, m.y, Math.cos(yaw) * speed);
   }

   /** MovementUtils.applyFriction：水平速度低于基础值时补到基础值。 */
   public static void applyFriction() {
      double min = speedPotion() ? 0.367 : 0.255;
      if (MovementUtil.getSpeed() < min) {
         strafe(min);
      }
   }

   /** Utils.getBlocks：快捷栏里最后一个方块物品的槽位，没有返回 -1。 */
   public static int blockSlot() {
      int slot = -1;
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (!stack.isEmpty() && stack.getItem() instanceof BlockItem) {
            slot = i;
         }
      }

      return slot;
   }

   /** Utils.overVoid：脚下一直到世界底部都是空气。 */
   public static boolean overVoid() {
      for (int y = (int)Math.floor(mc.player.getY()); y >= mc.level.getMinY(); y--) {
         if (!mc.level.getBlockState(BlockPos.containing(mc.player.getX(), y, mc.player.getZ())).isAir()) {
            return false;
         }
      }

      return true;
   }

   public static boolean holdingSword() {
      return InventoryUtil.isSword(mc.player.getMainHandItem());
   }

   /** 脚下偏移 dy 处的方块是不是空气（Cryptix 的 getBlock(...) != Blocks.air 判断）。 */
   public static boolean airAt(double dy) {
      return mc.level.getBlockState(BlockPos.containing(mc.player.getX(), mc.player.getY() + dy, mc.player.getZ())).isAir();
   }

   /** 1.8 BlockPos(posX, posY, posZ)：玩家脚所在的方块。 */
   public static BlockPos feet() {
      return BlockPos.containing(mc.player.getX(), mc.player.getY(), mc.player.getZ());
   }

   /** posY % 1 * 100 四舍五入（Cryptix 判断是否站在整格高度用）。 */
   public static long yMod100() {
      return Math.round(mc.player.getY() % 1.0 * 100.0);
   }
}
