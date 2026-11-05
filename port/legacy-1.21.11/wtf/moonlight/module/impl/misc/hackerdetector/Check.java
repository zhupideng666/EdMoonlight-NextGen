// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.hackerdetector;

import net.minecraft.ChatFormatting;
import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.impl.misc.HackerDetector;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.misc.InstanceAccess;

public abstract class Check implements InstanceAccess {
   public TimerUtil flagTimer = new TimerUtil();
   public int time = 2;

   public abstract String getName();

   public abstract void onPacketReceive(PacketEvent var1, Player var2);

   public abstract void onUpdate(Player var1);

   public void onMotion(Player player, double x, double y, double z) {
   }

   public void flag(Player player, String verbose) {
      if (this.flagTimer.hasTimeElapsed(this.time * 1000L)) {
         DebugUtil.sendMessage(
            player.getName().getString()
               + ChatFormatting.WHITE
               + " detected for "
               + ChatFormatting.GRAY
               + this.getName()
               + ChatFormatting.WHITE
               + ", "
               + ChatFormatting.WHITE
               + verbose
         );
         NotificationManager.post(
            NotificationType.WARNING,
            player.getName().getString() + ChatFormatting.WHITE + " detected for " + ChatFormatting.GRAY + this.getName() + ChatFormatting.WHITE,
            verbose,
            2.0F
         );
         INSTANCE.getModuleManager().getModule(HackerDetector.class).mark(player);
         this.flagTimer.reset();
      }
   }
}
