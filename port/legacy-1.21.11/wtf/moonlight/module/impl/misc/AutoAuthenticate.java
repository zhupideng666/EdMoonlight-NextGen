// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import com.cubk.EventTarget;
import org.apache.commons.lang3.StringUtils;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;

@ModuleInfo(
   name = "AutoAuthenticate",
   category = Categor.Misc
)
public class AutoAuthenticate extends Module {
   public final StringValue password = new StringValue("Password", "12341234", this);
   public final SliderValue delay = new SliderValue("Delay", 1000.0F, 100.0F, 5000.0F, 100.0F, this);
   private final String[] PASSWORD_PLACEHOLDERS = new String[]{"password", "pass"};
   private String runCommand;
   private long runAt;

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (this.runAt < System.currentTimeMillis() && this.runCommand != null) {
         mc.player.connection.sendChat(this.runCommand);
         this.reset();
      }
   }

   @EventTarget
   public void onChatReceivedEvent(PacketEvent event) {
      if (event.getPacket() instanceof ClientboundSystemChatPacket s02PacketChat) {
         String msg = s02PacketChat.content().getString();
         String password = this.password.getValue();
         int passCount = this.count(msg);
         if (passCount > 0) {
            if (msg.contains("/register ") || msg.contains("/reg ")) {
               this.setRun("/register " + StringUtils.repeat(password + " ", passCount));
            } else if (msg.contains("/login ")) {
               this.setRun("/login " + StringUtils.repeat(password + " ", passCount));
            }
         }
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.reset();
   }

   @Override
   public void onEnable() {
      this.reset();
      super.onEnable();
   }

   private int count(String data) {
      int count = 0;
      data = data.toLowerCase();

      for (String pass : this.PASSWORD_PLACEHOLDERS) {
         count += StringUtils.countMatches(data, pass);
      }

      return count;
   }

   private void setRun(String runCommand) {
      long currentTimeMillis = System.currentTimeMillis();
      this.runAt = (long)((float)currentTimeMillis + this.delay.getValue());
      this.runCommand = runCommand.trim();
   }

   private void reset() {
      this.runCommand = null;
   }
}
