// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.disabler;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;

import com.cubk.EventTarget;
import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.packet.PacketUtils;

/** PrimeGrim 礼包 GrimSpectateDisabler，逻辑未改，仅适配 Moonlight API。 */
public class GrimSpectateDisabler extends Mode<Disabler> {
   private final ConcurrentLinkedQueue<Packet<?>> heldPackets = new ConcurrentLinkedQueue<>();
   private boolean flagged = false;

   public GrimSpectateDisabler(String name, Disabler disabler) {
      super(name, disabler);
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (mc.player.tickCount < 20) {
         this.heldPackets.clear();
      } else {
         if (packet instanceof ClientboundPlayerPositionPacket) {
            if (mc.player.getAbilities().flying && !this.flagged) {
               this.flagged = true;
            } else if (this.flagged) {
               this.heldPackets.add(packet);
               event.setCancelled(true);
               DebugUtil.sendMessage("Grim Spectate: flagged, re-enable to release.");
            }
         }

         if (this.flagged && packet instanceof ClientboundPingPacket) {
            this.heldPackets.add(packet);
            event.setCancelled(true);
            PacketUtils.sendPacketNoEvent(new ServerboundPongPacket(0));
         }
      }
   }

   @Override
   public void onDisable() {
      if (mc != null && mc.player != null) {
         Iterator<Packet<?>> iterator = this.heldPackets.iterator();

         while (iterator.hasNext()) {
            PacketUtils.receive(iterator.next());
         }
      }

      this.heldPackets.clear();
      this.flagged = false;
   }
}
