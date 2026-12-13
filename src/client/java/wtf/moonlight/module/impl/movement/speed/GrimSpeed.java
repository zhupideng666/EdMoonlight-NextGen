// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.speed;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.ProtocolUtil;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.module.impl.combat.velocity.GrimVelocity;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;

/** PrimeGrim 礼包 GrimSpeed，逻辑未改，仅适配 Moonlight API。Prime 优先级 p 映射为 Moonlight 12-p。 */
public class GrimSpeed extends Mode<Speed> {
   private final SliderValue boundingBoxSize = this.number("Bounding Box Size", 0.4, 0.0, 1.0, 0.1);
  // 默认值按 Grim 2.3.65 调整：推挤允许量正好 0.08/实体（没有余量）→ 0.07；额外 1e-4 推力会累积到 0.001 阈值 → 0
   private final SliderValue inPlayerSpeed = this.number("in Player Speed", 0.07, 0.0, 0.08, 0.01);
   private final SliderValue moveFlyingIncrease = this.number("Move Flying Increase", 0.0, 0.0, 0.001, 1.0E-5);
   public final BoolValue fastFall = this.bool("Fast Fall", true);
   private int airTicks = 0;
   private int groundSpoof = 0;

   public GrimSpeed(String name, Speed speed) {
      super(name, speed);
   }

   @EventTarget
   @EventPriority(11)
   public void onPreUpdate(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE) {
         if (!mc.player.onGround()) {
            this.airTicks++;
         } else {
            this.airTicks = 0;
         }

         if (!mc.player.isInWeb()
            && !mc.player.onGround()
            && (!mc.options.keyUp.isDown() || !mc.options.keyRight.isDown())
            && (!mc.options.keyUp.isDown() || !mc.options.keyLeft.isDown())
            && !this.fastFall.get()) {
            RotationUtil.setRotation(
               new float[]{(float)(mc.player.yRot + 45.0F + Math.random()), mc.player.xRot}, MovementCorrection.SILENT
            );
         }
      }
   }

   @EventTarget
   @EventPriority(8)
   public void onPreMotion(MotionEvent event) {
      if (event.isPre()) {
         if (this.fastFall.get()) {
            if (this.groundSpoof == 0) {
               this.groundSpoof = event.isOnGround() ? 1 : 0;
            } else {
               this.groundSpoof = 0;
            }

            event.setOnGround(this.groundSpoof != 0);
            if (mc.player.onGround()) {
               mc.player.jumpFromGround();
  // 防止下一 tick 原版再跳一次（Grim 不建模 jumpTicks，二次起跳 = 立即回弹）
               mc.player.noJumpDelay = 10;
            }
         }
      }
   }

  // Grim 2.3.65：原 PostMotion 的 START_FALL_FLYING（无鞘翅 → PacketEntityAction 强制 resync）
  // 和空中 airTicks==2 的 jump()（无起跳候选 → 偏移 >0.1 立即回弹）已删除。

   @EventTarget
   @EventPriority(8)
   public void onStrafe(StrafeEvent event) {
      java.util.stream.StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false)
         .filter(entity -> entity instanceof LivingEntity)
         .map(entity -> (LivingEntity)entity)
         .filter(
            entity -> entity != mc.player
  // Grim 的实体推挤允许量不计盔甲架（全息/NPC），计入就是凭空多 0.08
               && !(entity instanceof ArmorStand)
               && mc.player
                  .getBoundingBox()
                  .inflate(this.boundingBoxSize.getValue().doubleValue(), this.boundingBoxSize.getValue().doubleValue(), this.boundingBoxSize.getValue().doubleValue())
                  .intersects(entity.getBoundingBox())
         )
         .forEach(entity -> MovementUtil.moveFlying(this.inPlayerSpeed.getValue().doubleValue()));
      MovementUtil.moveFlying(this.moveFlyingIncrease.getValue().doubleValue());
      if ((!GrimVelocity.dj && (GrimVelocity.velocityTicks == 0 || GrimVelocity.velocityTicks >= 6) || !mc.player.onGround())
         && mc.player.hurtTime == 0
         && mc.player.onGround()
         && mc.options.keyJump.isDown()
  // StrafeEvent 在原版跳跃之后、onGround 仍为 true 时触发，这里再 jump() 会叠第二次 +0.2 疾跑加速
         && !this.fastFall.get()
         && mc.player.noJumpDelay != 10) {
         mc.player.jumpFromGround();
      }
   }

   @Override
   public void onDisable() {
      mc.options.keyShift.setDown(false);
      mc.options.keyJump.setDown(false);
      this.airTicks = 0;
      this.groundSpoof = 0;
   }

   private void startFallFlying() {
      if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_9)) {
  // EdMoonlight: 1.8 客户端经 ViaRewind 直接发 1.9+ 的包；NextGen 客户端本身就是 1.21，直接发原生包
         PacketUtils.sendPacketNoEvent(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
      }
   }
}
