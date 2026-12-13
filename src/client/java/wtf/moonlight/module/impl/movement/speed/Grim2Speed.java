// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.speed;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.JumpEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.TeleportEvent;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;

/** PrimeGrim 礼包 Grim2Speed，逻辑未改，仅适配 Moonlight API（原自赋值的 PostStrafe 监听已省略）。 */
public class Grim2Speed extends Mode<Speed> {
   public boolean shouldJump;
   public int groundTicks;
   public int strafeTicks;
   public BoolValue highPingModeMa = this.bool("High Ping Mode (May be slower)", false);
   public SliderValue speed = this.number("Speed", 1.0, 0.0, 1.0, 0.001);
  /**
  * 原版每 2 tick 额外发两个 C03：Grim 把每个飞行包都算一 tick（Timer.java shouldCountPacketForTimer），
  * 平均每 tick 多 1 个 → 必 Timer（实测 x93），Timer 还会取消包让服务端位置落后 → Scaffold PositionPlace/AirLiquidPlace。
  * 躲不掉，默认不发。
  */
   public BoolValue extraPackets = this.bool("Extra C03 (Timer)", false);
   public boolean sentDoublePacket;

   public Grim2Speed(String name, Speed speed) {
      super(name, speed);
   }

   @EventTarget
   public void onJump(JumpEvent event) {
      if (!mc.player.jumping && !this.scaffolding()) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      this.groundTicks = mc.player.onGround() ? ++this.groundTicks : 0;
      if (this.strafeTicks > -1) {
         double d3 = 0.03;
         if (this.strafeTicks % 2 == 0) {
            d3 = mc.player.onGround() ? 0.085 : 0.03;
         }

         MovementUtil.moveFlying(d3 * this.speed.getValue().doubleValue());
      }

      this.strafeTicks++;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre()) {
         this.shouldJump = false;
      } else if (this.strafeTicks % 2 == 0) {
         this.sendExtraPackets();
         this.sentDoublePacket = true;
      }
   }

  /** Scaffold 开着时照常加速，只是不禁跳/不强制跳（让 Scaffold 自己管跳跃）。 */
   private boolean scaffolding() {
      wtf.moonlight.module.impl.movement.Scaffold scaffold = this.getModule(wtf.moonlight.module.impl.movement.Scaffold.class);
      return scaffold != null && scaffold.isEnabled();
   }

  /**
  * NoEvent：走 PacketUtils.sendPacket 时 RotationUtil 会把它们改写成带 KillAura 转头的 C05，
  * 每 2 tick 多两次转头 → KillAura 限速失效、疯狂转头打人。
  */
   private void sendExtraPackets() {
      if (!this.extraPackets.get()) {
         return;
      }

      boolean first = !this.highPingModeMa.get();
      PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.StatusOnly(first, mc.player.horizontalCollision));
      PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.StatusOnly(false, mc.player.horizontalCollision));
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.shouldJump && !this.scaffolding()) {
         event.setJumping(true);
      }
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ClientboundPlayerPositionPacket) {
            if (this.strafeTicks % 2 == 1) {
               this.strafeTicks++;
            }

            GameTimer.setSpeed(1.0F);
         }

         if (packet instanceof ClientboundSetEntityMotionPacket s12PacketEntityVelocity) {
            this.sentDoublePacket = false;
            if (s12PacketEntityVelocity.id() == mc.player.getId()) {
               this.shouldJump = true;
            }
         }
      }
   }

   @EventTarget
   public void onTeleport(TeleportEvent event) {
      GameTimer.setSpeed(1.0F);
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
   }

   @Override
   public void onEnable() {
      this.sendExtraPackets();

      if (ProtocolUtil.targetVersion().equalTo(ProtocolUtil.Version.v1_8)
         || ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_18_2)) {
         DebugUtil.sendMessage("this will only work 1.9-1.18.1");
      } else {
         DebugUtil.sendMessage("ping needs to be below 150ms for this to work consistantly");
      }

      this.strafeTicks = 0;
      this.groundTicks = 0;
      GameTimer.setSpeed(1.0F);
   }
}
