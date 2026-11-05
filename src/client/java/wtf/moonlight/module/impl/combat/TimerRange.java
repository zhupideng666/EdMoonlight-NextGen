package wtf.moonlight.module.impl.combat;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import java.util.ArrayList;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;

@ModuleInfo(
   name = "TimerRange",
   category = Categor.Combat
)
public class TimerRange extends Module {
   private final ArrayList<Integer> diffs = new ArrayList<>();
   public long balanceCounter = 0L;
   private long lastTime;
   private ClientLevel lastWorld = null;

   @EventTarget
   public void onEventSendPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (event.getState() == PacketEvent.State.INCOMING && packet instanceof ClientboundPlayerPositionPacket) {
         this.balanceCounter -= 100L;
      }

      if (packet instanceof ServerboundMovePlayerPacket) {
         if (this.lastWorld != null && this.lastWorld != mc.level) {
            this.balanceCounter = 0L;
            this.diffs.clear();
         }

         if (this.balanceCounter > 0L) {
            this.balanceCounter--;
         }

         long diff = System.currentTimeMillis() - this.lastTime;
         this.diffs.add((int)diff);
         this.balanceCounter += (diff - 50L) * -3L;
         this.lastTime = System.currentTimeMillis();
         this.lastWorld = mc.level;
      }
   }
}
