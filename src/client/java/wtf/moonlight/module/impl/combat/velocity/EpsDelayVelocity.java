package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * eps-plus（Epsilon）Velocity Delay：吃到击退后（距上次回弹/爆炸 ≥100ms）把之后收到的包压 Delay Ticks 个 tick，
 * 到点按原顺序一次放出；击退包本身照常处理。Jump Reset：受击那 tick（hurtTime 9）在地面上就起跳。
 * 与 eps 的差别：KeepAlive / Respawn / Disconnect 不压。
 */
public class EpsDelayVelocity extends Mode<Velocity> {
   private final SliderValue delayTicks = this.number("Delay Ticks", 3, 1, 5, 1);
   private final BoolValue jumpReset = this.bool("Jump Reset", false);

   private final Object lock = new Object();
   private final Queue<Packet<?>> packets = new ArrayDeque<>();
   private volatile long lag;
   private volatile int ticksRemaining;
   private boolean flushing;

   public EpsDelayVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.flush();
      this.reset();
   }

   private void reset() {
      synchronized (this.lock) {
         this.ticksRemaining = 0;
         this.packets.clear();
         this.lag = 0L;
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.reset();
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING || mc.player == null || this.flushing) {
         return;
      }

      Packet<?> packet = event.getPacket();
      synchronized (this.lock) {
         if (packet instanceof ClientboundDisconnectPacket) {
            this.ticksRemaining = 0;
            this.packets.clear();
            return;
         }

         if (packet instanceof ClientboundPlayerPositionPacket || packet instanceof ClientboundExplodePacket) {
            this.lag = System.currentTimeMillis();
         }

         if (this.ticksRemaining > 0) {
            if (!(packet instanceof ClientboundKeepAlivePacket) && !(packet instanceof ClientboundRespawnPacket)) {
               event.setCancelled(true);
               this.packets.add(packet);
            }
            return;
         }

         if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == mc.player.getId()
            && System.currentTimeMillis() - this.lag >= 100L) {
            Vec3 movement = motion.movement();
            if (movement.y > 0.0 && (movement.x != 0.0 || movement.z != 0.0)) {
               this.ticksRemaining = this.delayTicks.getValue().intValue();
            }
         }
      }
   }

   @EventTarget
   @EventPriority(12)
   public void onPlayerTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE) {
         return;
      }

      boolean release;
      synchronized (this.lock) {
         if (this.ticksRemaining <= 0) {
            return;
         }

         release = --this.ticksRemaining == 0;
      }

      if (release) {
         this.flush();
      }
   }

   @EventTarget
   @EventPriority(12)
   public void onMoveInput(MoveInputEvent event) {
      if (this.jumpReset.get() && mc.player != null && mc.player.onGround() && mc.player.hurtTime == 9) {
         event.setJumping(true);
      }
   }

   private void flush() {
      List<Packet<?>> pending;
      synchronized (this.lock) {
         this.ticksRemaining = 0;
         pending = new ArrayList<>(this.packets);
         this.packets.clear();
      }

      if (pending.isEmpty() || mc.getConnection() == null) {
         return;
      }

      this.flushing = true;
      try {
         BlinkComponent.dispatch();
         for (Packet<?> packet : pending) {
            PacketUtils.receive(packet);
         }
      } finally {
         this.flushing = false;
      }
   }
}
