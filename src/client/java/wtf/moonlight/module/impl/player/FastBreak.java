package wtf.moonlight.module.impl.player;

import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;

import com.cubk.EventTarget;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "FastBreak",
   category = Categor.Player
)
public class FastBreak extends Module {
   private final BoolValue instant = new BoolValue("Instant", false, this);
   private final SliderValue breakDamage = new SliderValue("Break Damage", 0.8F, 0.0F, 1.0F, 0.05F, this, () -> !this.instant.get());
   private final BoolValue noBlink = new BoolValue("No Blink", false, this);

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (!this.noBlink.get() || PingSpoofComponent.packets.isEmpty()) {
         if (mc.gameMode.destroyProgress >= this.breakDamage.getValue() || this.instant.get()) {
            mc.gameMode.destroyProgress = 1.0F;
         }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (!this.noBlink.get() || PingSpoofComponent.packets.isEmpty()) {
         if (this.instant.get() && event.getPacket() instanceof ServerboundPlayerActionPacket c07) {
            this.sendPacketNoEvent(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, c07.getPos(), c07.getDirection()));
            this.sendPacketNoEvent(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, c07.getPos(), c07.getDirection()));
         }
      }
   }
}
