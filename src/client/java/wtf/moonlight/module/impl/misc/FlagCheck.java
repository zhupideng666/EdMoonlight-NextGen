// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;

import com.cubk.EventTarget;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.DebugUtil;

@ModuleInfo(
   name = "FlagCheck",
   category = Categor.Misc
)
public class FlagCheck extends Module {
   private final ListValue displayMode = new ListValue("Display Mode", new String[]{"Chat Bar", "Notification"}, "Chat Bar", this);
   private final BoolValue showPositionText = new BoolValue("Show Position Text", false, this);
   private int worldTick = 0;

   @EventTarget
   public void onTick(TickEvent event) {
      if (this.worldTick > 0) {
         this.worldTick--;
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (this.worldTick <= 0) {
         if (event.getPacket() instanceof ClientboundPlayerPositionPacket s08) {
            String text = "Detect Flag!"
               + (
                  this.showPositionText.get()
                     ? " Position: " + String.format("%.2f", s08.change().position().x) + "," + String.format("%.2f", s08.change().position().y) + "," + String.format("%.2f", s08.change().position().z)
                     : ""
               );
            String var5 = this.displayMode.getValue();
            switch (var5) {
               case "Chat Bar":
                  DebugUtil.sendMessage(text);
                  break;
               case "Notification":
                  NotificationManager.post(NotificationType.INFO, ChatFormatting.RED + "FlagCheck", text, 3.0F);
            }
         }
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.worldTick = 10;
   }
}
