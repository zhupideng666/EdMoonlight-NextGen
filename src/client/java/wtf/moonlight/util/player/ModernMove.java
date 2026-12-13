package wtf.moonlight.util.player;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Modern 1.6.3 MovementUtils / 自伤发包的等价实现，供 Modern 对齐来的 CubeCraft 等模式共用。
 * 数值与原版一致（未做调整）。
 */
public final class ModernMove implements InstanceAccess {
   private ModernMove() {
   }

  /** Modern MovementUtils.Z()：疾跑 0.287，否则 0.223（不含速度药水）。 */
   public static double rawBase() {
      return mc.player.isSprinting() ? 0.287F : 0.223F;
   }

  /** Modern MovementUtils.aa()：rawBase × 速度药水。 */
   public static double base() {
      double speed = rawBase();
      if (mc.player.hasEffect(MobEffects.SPEED)) {
         speed *= 1.0 + 0.2 * (mc.player.getEffect(MobEffects.SPEED).getAmplifier() + 1);
      }

      return speed;
   }

  /** Modern MovementUtils.Y()：起跳速度 0.42 + 跳跃提升。 */
   public static double jumpMotion() {
      double motion = 0.42F;
      if (mc.player.hasEffect(MobEffects.JUMP_BOOST)) {
         motion += (mc.player.getEffect(MobEffects.JUMP_BOOST).getAmplifier() + 1) * 0.1F;
      }

      return motion;
   }

  /** Modern 自伤所需的下落高度：最大安全高度 3 + 跳跃提升等级。 */
   public static double fallDamageHeight() {
      int boost = mc.player.hasEffect(MobEffects.JUMP_BOOST) ? mc.player.getEffect(MobEffects.JUMP_BOOST).getAmplifier() + 1 : 0;
      return 3.0 + boost;
   }

  /** Modern MovementUtils.setSpeed(MoveEvent, speed)：只改本次移动，不改 deltaMovement。 */
   public static void setSpeed(MoveEvent event, double speed) {
      double dir = MovementUtil.getDirection();
      event.setX(-Math.sin(dir) * speed);
      event.setZ(Math.cos(dir) * speed);
   }

  /** Modern MovementUtils.setSpeed(speed)：直接改玩家水平速度（不移动时也按朝向设置）。 */
   public static void setMotion(double speed) {
      double dir = MovementUtil.getDirection();
      Vec3 motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(-Math.sin(dir) * speed, motion.y, Math.cos(dir) * speed);
   }

   public static void setMotionY(double y) {
      Vec3 motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(motion.x, y, motion.z);
   }

  /** 上一 tick 的水平位移（在 MotionEvent PRE 调用时为本 tick 位移）。 */
   public static double lastDistance() {
      return Math.hypot(mc.player.getX() - mc.player.xo, mc.player.getZ() - mc.player.zo);
   }

   public static ServerboundMovePlayerPacket pos(double x, double y, double z, boolean onGround) {
      return new ServerboundMovePlayerPacket.Pos(x, y, z, onGround, mc.player.horizontalCollision);
   }

   public static void sendOffset(double yOffset, boolean onGround) {
      PacketUtils.sendPacketNoEvent(pos(mc.player.getX(), mc.player.getY() + yOffset, mc.player.getZ(), onGround));
   }
}
