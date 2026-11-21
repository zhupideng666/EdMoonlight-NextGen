package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.rise.Mode;

/** Cryptix 2.7 Disabler "Cancel C0B"：不发开始 / 停止疾跑包（1.8 C0B START/STOP_SPRINTING）。 */
public class CryptixCancelSprintDisabler extends Mode<Disabler> {
   public CryptixCancelSprintDisabler(String name, Disabler parent) {
      super(name, parent);
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING
         && event.getPacket() instanceof ServerboundPlayerCommandPacket packet
         && (packet.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING
            || packet.getAction() == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING)) {
         event.setCancelled(true);
      }
   }
}
