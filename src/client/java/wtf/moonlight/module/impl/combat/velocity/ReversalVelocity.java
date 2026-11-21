package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.MovementUtil;

/**
 * LiquidBounce VelocityReversal：正常吃击退，Delay tick 后把水平速度乘以 -X/-Z Modifier（反向拉回）。
 * LB 注明默认值可过 Vulcan（2025-03-09，anticheat-test.com）。
 */
public class ReversalVelocity extends Mode<Velocity> {
   private final SliderValue delay = this.number("Reversal Delay", 2.0, 1.0, 5.0, 1.0);
   private final SliderValue xModifier = this.number("X Modifier", 0.5, 0.0, 1.0, 0.05);
   private final SliderValue zModifier = this.number("Z Modifier", 0.5, 0.0, 1.0, 0.05);
   private final BoolValue onlyMoving = this.bool("Only Moving", false);
   private volatile boolean handling;
   private int ticks;

   public ReversalVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.reset();
   }

   private void reset() {
      this.ticks = 0;
      this.handling = false;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING || mc.player == null) {
         return;
      }

      if (event.getPacket() instanceof ClientboundSetEntityMotionPacket packet && packet.id() == mc.player.getId()) {
         if (this.onlyMoving.get() && !MovementUtil.isMoving()) {
            return;
         }

         this.ticks = 0;
         this.handling = true;
      }
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || !this.handling || mc.player == null) {
         return;
      }

      Vec3 m = mc.player.getDeltaMovement();
      if (m.lengthSqr() == 0.0) {
         this.reset();
      } else if (this.ticks++ >= this.delay.getValue()) {
         mc.player.setDeltaMovement(m.x * -this.xModifier.getValue(), m.y, m.z * -this.zModifier.getValue());
         this.reset();
      }
   }
}
