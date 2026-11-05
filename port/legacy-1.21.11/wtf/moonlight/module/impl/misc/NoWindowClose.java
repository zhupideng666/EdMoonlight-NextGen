// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;

import com.cubk.EventTarget;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.util.DebugUtil;

@ModuleInfo(
   name = "NoWindowClose",
   category = Categor.Misc
)
public class NoWindowClose extends Module {
   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundContainerClosePacket) {
         DebugUtil.sendMessage("Cancel ClientboundContainerClosePacket!");
         event.setCancelled(true);
      }
   }
}
