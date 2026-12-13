package wtf.moonlight.module.impl.player;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;

/**
 * Modern (1.21.11) AntiHunger：移动包一律报不在地面（Cancel Ground），拦掉开始疾跑包（Cancel Sprint），
 * 让服务端少扣跳跃/疾跑饥饿。注意 Cancel Ground 会让服务端累计下落距离。
 */
@ModuleInfo(
   name = "AntiHunger",
   category = Categor.Player
)
public class AntiHunger extends Module {
   private final BoolValue ground = new BoolValue("Cancel Ground", true, this);
   private final BoolValue sprint = new BoolValue("Cancel Sprint", true, this);

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre() && this.ground.get()) {
         event.setOnGround(false);
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (this.sprint.get()
         && event.getState() == PacketEvent.State.OUTGOING
         && event.getPacket() instanceof ServerboundPlayerCommandPacket command
         && command.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
         event.setCancelled(true);
      }
   }
}
