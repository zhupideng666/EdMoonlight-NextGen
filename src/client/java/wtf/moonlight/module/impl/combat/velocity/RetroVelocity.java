package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.player.RetroMove;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Retro 2.7 Velocity BlocksMC：照常吃击退；站地上超过 1 tick 时挨的击退，在吃完那一 tick 的发包前
 * 把水平速度 ×1.5 并转到按键方向（没按键也转），借击退往自己想走的方向冲。
 */
public class RetroVelocity extends Mode<Velocity> {
   private int ticks;

   public RetroVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.ticks = 0;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING
         && mc.player != null
         && event.getPacket() instanceof ClientboundSetEntityMotionPacket packet
         && packet.id() == mc.player.getId()
         && RetroMove.onGroundTicks > 1) {
         this.ticks = 1;
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null) {
         return;
      }

      RetroMove.update();
      this.ticks--;
      if (this.ticks == 0) {
         RetroMove.multiplyXZ(1.5);
         RetroMove.strafeAlways(MovementUtil.getSpeed());
      }
   }
}
