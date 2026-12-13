package wtf.moonlight.module.impl.player.nofall;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import java.util.ArrayList;
import wtf.moonlight.component.FallDistanceComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.player.NoFall;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;

/**
 * PrimeGrim 礼包 GrimServer19NoFall，逻辑未改，仅适配 Moonlight API。
 * 混淆映射：a = ClientboundKeepAlivePacket，ae = ticksSinceVelocity，cqL = onGroundTicks，tR = offGroundTicks，Zl = ticksSinceTeleport，
 * FallDistanceComponent.cY = distance，PlayerUtil.vi() = distanceToBlockUnder()，MoveUtil.predictedMotion = MovementUtil.predictedMotionY。
 * 注：原逻辑里 S32 / KeepAlive 分支只有 return（并未真正暂存），heldPackets 永远为空，此处保持原样。
 */
public class GrimServer19NoFall extends Mode<NoFall> {
   private boolean shouldNoFall;
   public static boolean holdingPackets = false;
   public static boolean releasing;
   private final ArrayList<Packet<?>> heldPackets = new ArrayList<>();
   private final BoolValue newestGrimMayFlagTheAnticheat = this.bool("Newest Grim, may flag the anticheat", false);
   private boolean shouldJump;

   public GrimServer19NoFall(String name, NoFall noFall) {
      super(name, noFall);
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING
         && !releasing
         && mc.player.tickCount >= 10
         && !mc.player.horizontalCollision) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ClientboundSetEntityMotionPacket s12packetentityvelocity) {
            if (s12packetentityvelocity.id() == mc.player.getId() && !event.isCancelled()) {
               if (s12packetentityvelocity.id() == mc.player.getId() && s12packetentityvelocity.movement().y > 0
                  || mc.player.ed().ticksSinceVelocity <= 14
                  || mc.player.ed().onGroundTicks <= 1) {
                  this.shouldJump = true;
               }

               if (!mc.player.onGround() && this.shouldNoFall) {
                  holdingPackets = true;
               }
            }
         } else if (packet instanceof ClientboundPingPacket) { // 1.8 S32PacketConfirmTransaction (ViaFabricPlus maps it to ping)
            if (holdingPackets) {
               return;
            }
         } else if (packet instanceof ClientboundKeepAlivePacket) {
            if (holdingPackets) {
               return;
            }
         }
      }
   }

   @EventTarget
   public void onPreMotion(MotionEvent event) {
      if (!event.isPre() || mc.player.horizontalCollision) {
         return;
      }

      float f = FallDistanceComponent.distance;
      if (mc.player.getDeltaMovement().y > 0.1) {
         this.shouldNoFall = false;
      }

      if (f > 3.0F) {
         this.shouldNoFall = true;
      }

      if (this.shouldNoFall && mc.player.onGround()) {
  // Grim 2.3.65：原逻辑每个地面 tick 都发（shouldNoFall 只在 motionY>0.1 才清，而跳跃键又被压住），
  // Newest Grim 选项还一 tick 发两个飞行包 → TimerA；服务端看到你一直冻结，解冻时补发的大位移立即回弹。
  // 改为：每次落地只触发一次、每 tick 只发一个飞行包。
         event.setCancelled(true);
         PacketUtils.sendPacket(
            this.newestGrimMayFlagTheAnticheat.get()
               ? new ServerboundMovePlayerPacket.Pos(mc.player.getX(), mc.player.getY() + 0.01, mc.player.getZ(), true, mc.player.horizontalCollision)
               : new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision)
         );
         this.shouldNoFall = false;
         mc.options.keyJump.setDown(false);
         f = 0.0F;
      }

      if (this.shouldNoFall) {
         mc.options.keyJump.setDown(false);
      }

      if (PlayerUtil.distanceToBlockUnder() > 5.0
         && mc.player.ed().offGroundTicks == 9
         && mc.player.ed().ticksSinceTeleport > 200
         && this.newestGrimMayFlagTheAnticheat.get()) {
         mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, MovementUtil.predictedMotionY(mc.player.getDeltaMovement().y, 10), mc.player.getDeltaMovement().z);
      }

      FallDistanceComponent.distance = f;
   }

   @EventTarget
   public void onPreUpdate(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE && holdingPackets && mc.player.onGround()) {
         releasing = true;
         holdingPackets = false;
         this.heldPackets.forEach(PacketUtils::receive);
         this.heldPackets.clear();
         releasing = false;
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (!mc.player.horizontalCollision) {
         if (this.shouldJump && this.shouldNoFall) {
            event.setJumping(true);
            this.shouldJump = false;
         }
      }
   }

   @Override
   public void onEnable() {
      this.shouldNoFall = false;
   }
}
