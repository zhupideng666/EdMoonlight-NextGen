// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.TeleportEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;

@ModuleInfo(
   name = "NoRotate",
   category = Categor.Misc
)
public class NoRotate extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Edit", "Packet"}, "Edit", this);
   private float yaw;
   private float pitch;
   private boolean teleport;

   @EventTarget
   public void onTeleport(TeleportEvent event) {
      if (this.getModule(Disabler.class).options.isEnabled("Watchdog Motion") && this.getModule(Disabler.class).testTicks == -1
         || !this.getModule(Disabler.class).options.isEnabled("Watchdog Motion")) {
         String var2 = this.mode.getValue();
         switch (var2) {
            case "Packet":
               event.setYaw(mc.player.yRot);
               event.setPitch(mc.player.xRot);
               break;
            case "Edit":
               this.yaw = event.getYaw();
               this.pitch = event.getPitch();
               event.setYaw(mc.player.yRot);
               event.setPitch(mc.player.xRot);
               this.teleport = true;
         }
      }
   }

   @EventTarget
   private void onPacket(PacketEvent event) {
      if (this.mode.is("Edit") && this.teleport && event.getPacket() instanceof ServerboundMovePlayerPacket.PosRot c06PacketPlayerPosLook) {
         c06PacketPlayerPosLook.yRot = this.yaw;
         c06PacketPlayerPosLook.xRot = this.pitch;
         event.setPacket(c06PacketPlayerPosLook);
         this.teleport = false;
      }
   }
}
