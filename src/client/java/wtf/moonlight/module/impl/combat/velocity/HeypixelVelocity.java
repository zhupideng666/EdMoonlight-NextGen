package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventTarget;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.submode.Mode;

/** 只改输入方向的跳跃重置：服务端看到的视角不动。 */
public final class HeypixelVelocity extends Mode<Velocity> {
   private final AtomicReference<Knockback> pending = new AtomicReference<>();

   private record Knockback(LocalPlayer player, int tick) { }

   public HeypixelVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.pending.set(null);
   }

   @Override
   public void onDisable() {
      this.pending.set(null);
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.pending.set(null);
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      LocalPlayer player = mc.player;
      if (player != null && event.getState() == PacketEvent.State.INCOMING
         && event.getPacket() instanceof ClientboundSetEntityMotionPacket motion
         && motion.id() == player.getId() && motion.movement().horizontalDistanceSqr() > 0.0) {
  // Netty only publishes a marker; vanilla still applies the complete knockback.
         this.pending.set(new Knockback(player, player.tickCount));
      }
   }

   @EventTarget
   public void onInput(MoveInputEvent event) {
      Knockback knockback = this.pending.get();
      if (knockback == null) {
         return;
      }

      LocalPlayer player = mc.player;
  // Match the original's inclusive age-3 window and discard stale player/GUI state.
      if (player != knockback.player() || player.tickCount - knockback.tick() > 3
         || mc.gui.screen() != null || !player.isAlive()) {
         this.pending.compareAndSet(knockback, null);
         return;
      }

      if (player.hurtTime > 0 && player.onGround() && !player.isInWater()
         && !player.isInLava() && !player.isPassenger()
         && this.pending.compareAndSet(knockback, null)) {
  // Consume exactly this marker without clearing a newer packet's knockback.
         event.setJumping(true);
      }
   }
}
