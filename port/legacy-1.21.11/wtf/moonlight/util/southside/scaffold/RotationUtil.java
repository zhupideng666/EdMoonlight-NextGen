package wtf.moonlight.util.southside.scaffold;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * Southside RotationUtil 中 Scaffold 用到的两个方法。
 * targetRotation 由 Moonlight 的 RotationUtil 承载：它同样在 C03 发出时覆盖转头（仅当与 serverRotation 不同），
 * 并在下一个 TickEvent 失效；SILENT 修正 = Southside 默认开启的 StrafeFix（MoveInput 修正 + Strafe/Jump 用目标 yaw）。
 */
public class RotationUtil implements InstanceAccess {
   public static void setTargetRotation(Rotation rotation, int keepLength) {
      setTargetRotation(rotation, keepLength, false);
   }

   /**
    * unfair：Scaffold 的 Unfair Smart Center。
    * ① 会给出 90°~180° 的越界 pitch，此时不按 ±90 丢弃；
    * ② 不做移动修正（MovementCorrection.OFF）——与旧 Moonlight 一致（用户旧配置的 Addons 里没有 Movement Fix）：
    *    只改发给服务端的转头，本地仍按视角方向移动，W 不会被改写成侧移/后退，疾跑一直保持。
    */
   public static void setTargetRotation(Rotation rotation, int keepLength, boolean unfair) {
      setTargetRotation(rotation, keepLength, unfair, !unfair);
   }

   /** movementFix：是否做 SILENT 移动修正（Unfair 下由 Scaffold 的 Addons → Movement Fix 决定，默认关）。 */
   public static void setTargetRotation(Rotation rotation, int keepLength, boolean unfair, boolean movementFix) {
      if (!Double.isNaN(rotation.yaw) && !Double.isNaN(rotation.pitch) && (unfair || !(rotation.pitch > 90.0F) && !(rotation.pitch < -90.0F))) {
         // Southside 这里不做 GCD 修正（fixedSensitivity 被注释掉了）；keepLength 恒为 0 = 只保持到下一个 tick
         wtf.moonlight.util.player.RotationUtil.setRotation(rotation.toArray(), movementFix ? MovementCorrection.SILENT : MovementCorrection.OFF, false);
      }
   }

   public static Rotation getRotationBlock(BlockPos pos, float predict) {
      return new Rotation(mc.player.getEyePosition(predict), Vec3.atCenterOf(pos));
   }

   /** 同 getRotationBlock，但看向任意点（半砖等非整格方块用碰撞箱中心）。 */
   public static Rotation getRotationPoint(Vec3 point, float predict) {
      return new Rotation(mc.player.getEyePosition(predict), point);
   }
}
