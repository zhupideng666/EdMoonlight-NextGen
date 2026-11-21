package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.player.CryptixMove;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Cryptix 2.7 Velocity BlocksMC：照常吃击退；站地上超过 1 tick 时挨的击退，在吃完那一 tick 的发包前
 * 把水平速度 ×1.5 并转到按键方向（没按键也转），借击退往自己想走的方向冲。
 */
public class CryptixVelocity extends Mode<Velocity> {
   private int ticks;

   public CryptixVelocity(String name, Velocity parent) {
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
         && CryptixMove.onGroundTicks > 1) {
         this.ticks = 1;
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null) {
         return;
      }

      CryptixMove.update();
      this.ticks--;
      if (this.ticks == 0) {
         CryptixMove.multiplyXZ(1.5);
         CryptixMove.strafeAlways(MovementUtil.getSpeed());
      }
   }
}
