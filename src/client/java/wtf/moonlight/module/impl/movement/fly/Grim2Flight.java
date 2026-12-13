// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.fly;
import wtf.moonlight.util.ProtocolUtil;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;

import com.cubk.EventTarget;
import java.util.LinkedList;
import java.util.Queue;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.packet.PacketUtils;

/** PrimeGrim 礼包 Grim2Flight（原 ），逻辑未改，仅适配 Moonlight API。 */
public class Grim2Flight extends Mode<Fly> {
   private boolean pendingFallFlying = false;
   private boolean blinking = false;
   private int pendingTicks = 0;
   public static final Queue<Packet<?>> heldPackets = new LinkedList<>();

   public Grim2Flight(String name, Fly flight) {
      super(name, flight);
   }

   @EventTarget
   public void onWorldChange(WorldEvent event) {
      this.getParent().toggle();
      this.pendingTicks = 0;
      this.pendingFallFlying = false;
      this.blinking = false;
      heldPackets.clear();
   }

   @EventTarget
   public void onPreMotion(MotionEvent event) {
      if (event.isPre()) {
         if (this.pendingFallFlying) {
            this.pendingTicks++;
            if (this.pendingTicks >= 8) {
               for (int i = 0; i < 1; i++) {
                  this.sendFallFlyingPacket();
               }
            }

            this.pendingTicks = 0;
            this.pendingFallFlying = false;
         }
      }
   }

   @EventTarget
   public void onPacketSend(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ServerboundPongPacket && this.blinking) {
            event.setCancelled(true);
            if (heldPackets.isEmpty()) {
               this.pendingFallFlying = true;
            }

            heldPackets.add(packet);
         }

         if (wtf.moonlight.util.packet.PacketUtils.isUseEntity(packet) && this.blinking && !heldPackets.isEmpty()) {
            while (!heldPackets.isEmpty()) {
               PacketUtils.sendPacketNoEvent(heldPackets.poll());
            }
         }
      }
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ClientboundPlayerPositionPacket && this.blinking && !heldPackets.isEmpty()) {
            while (!heldPackets.isEmpty()) {
               PacketUtils.sendPacketNoEvent(heldPackets.poll());
            }
         }

         if (packet instanceof ClientboundSetEntityMotionPacket && ((ClientboundSetEntityMotionPacket)packet).id() == mc.player.getId()) {
            if (this.blinking || !heldPackets.isEmpty()) {
               return;
            }

            this.pendingTicks = 0;
            this.blinking = true;
            event.setCancelled(true);
         }
      }
   }

   @Override
   public void onEnable() {
      this.pendingTicks = 0;
      this.pendingFallFlying = false;
      this.blinking = false;
      heldPackets.clear();
      super.onEnable();
   }

   @Override
   public void onDisable() {
      this.pendingTicks = 0;
      this.pendingFallFlying = false;
      this.blinking = false;

      while (!heldPackets.isEmpty()) {
         PacketUtils.sendPacketNoEvent(heldPackets.poll());
      }

      super.onDisable();
   }

   private void sendFallFlyingPacket() {
      if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_9)) {
  // EdMoonlight: 1.8 客户端经 ViaRewind 直接发 1.9+ 的包；NextGen 客户端本身就是 1.21，直接发原生包
         PacketUtils.sendPacketNoEvent(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
      }
   }
}
