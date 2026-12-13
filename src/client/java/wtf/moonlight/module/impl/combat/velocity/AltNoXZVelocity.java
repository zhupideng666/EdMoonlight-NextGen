package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.ArrayDeque;
import java.util.Queue;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketType;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.SprintEvent;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.impl.movement.HighJump;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.AuraAttackGuard;
import wtf.moonlight.util.player.CombatRaycast;
import wtf.moonlight.util.player.RotationUtil;

/**
 *  AntiKB/NoXZ: hold knockback until a sprinting counter can reach its target, then
 * spread the calculated 0.6 reductions over successive ticks. Effectiveness depends on the server.
 * Unlike the original, teleports drain the old queue before applying the correction; connection
 * transitions discard it. The queue is bounded by both time and packet count.
 */
public final class AltNoXZVelocity extends Mode<Velocity> {
   private final BoolValue requireAura = this.bool("Require Aura", true);
   private final BoolValue delayTillGround = this.bool("Delay Till Ground", false);
   private final SliderValue targetMotion = this.number("Target Motion", 0.15, 0.05, 0.5, 0.05);
   private final SliderValue releaseDistance = this.number("Release Distance", 1.6, 0.1, 3.0, 0.1);
   private static final int MAX_DELAY_TICKS = 40;
   private static final int MAX_QUEUED_PACKETS = 2048;
   private final Queue<Packet<?>> packets = new ArrayDeque<>();
   private ClientPacketListener connection;
   private Object level;
   private boolean delaying;
   private boolean replaying;
   private int delayTicks;
   private int counterRemaining;
   private int counterTicks;
   private int cooldown;
   private int lastAttackTick = -1;

   public AltNoXZVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @Override
   public synchronized void onEnable() {
      this.clear();
      this.connection = mc.getConnection();
      this.level = mc.level;
   }

   @Override
   public synchronized void onDisable() {
      this.flush();
      this.clear();
   }

   @EventTarget
   public synchronized void onWorld(WorldEvent event) {
      this.clear();
      this.connection = null;
      this.level = null;
   }

   private boolean context() {
      if (mc.player == null || mc.level == null || mc.getConnection() == null) {
         this.clear();
         return false;
      }
      if (this.connection != mc.getConnection() || this.level != mc.level) {
         this.clear();
         this.connection = mc.getConnection();
         this.level = mc.level;
      }
      return true;
   }

   private boolean suspended() {
      return BlinkComponent.blinking || this.getModule(Scaffold.class).isEnabled()
         || this.getModule(LongJump.class).isEnabled() || this.getModule(HighJump.class).isEnabled()
         || Clutch.isWorking() || mc.player.isPassenger() || !mc.player.isAlive();
   }

   @EventTarget
   @EventPriority(100)
   public synchronized void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING && !event.isCancelled()
         && event.getPacket() instanceof ServerboundAttackPacket && mc.player != null && mc.isSameThread()) {
         this.lastAttackTick = mc.player.tickCount;
         return;
      }
      if (event.getState() != PacketEvent.State.INCOMING || event.isCancelled()
         || this.replaying && mc.isSameThread() || !this.context()
         || event.getNetHandler() != this.connection) return;
      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundDisconnectPacket || packet instanceof ClientboundRespawnPacket
         || packet instanceof ClientboundLoginPacket || packet instanceof ClientboundStartConfigurationPacket
         || packet instanceof ClientboundTransferPacket) {
         this.clear();
         return;
      }
      if (packet instanceof ClientboundPlayerPositionPacket) {
         this.cooldown = 2;
         this.counterRemaining = 0;
         if (this.delaying) {
            this.packets.add(packet);
            event.setCancelled(true);
            this.scheduleFlush();
         }
         return;
      }
      if (!this.delaying && this.counterRemaining == 0 && this.cooldown == 0
         && packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == mc.player.getId()
         && motion.movement().horizontalDistance() >= this.targetMotion.getValue()
         && !this.suspended() && !mc.player.isUsingItem()
         && (this.requireAura.get() ? this.getModule(KillAura.class).isEnabled() : this.currentTarget() != null)) {
         this.delaying = true;
         this.delayTicks = 0;
      }
      if (this.delaying && !this.allowedDuringDelay(packet)) {
         this.packets.add(packet);
         event.setCancelled(true);
         if (this.packets.size() >= MAX_QUEUED_PACKETS) this.scheduleFlush();
      }
   }

  /**
  * End a delay synchronously on Netty when the bound/correction is reached. Native handlers
  * queue through PacketProcessor in 26.2, not Minecraft.execute; using that same FIFO keeps
  * subsequent incoming packets behind this bounded batch even if rendering is stalled.
  */
   private void scheduleFlush() {
      this.delaying = false;
      this.delayTicks = this.counterRemaining = this.counterTicks = 0;
      this.cooldown = Math.max(this.cooldown, 2);
      ClientPacketListener expected = this.connection;
      Object expectedLevel = this.level;
      if (expected == null || expected != mc.getConnection() || expectedLevel != mc.level) {
         this.packets.clear();
         return;
      }
      try {
         for (Packet<?> packet; (packet = this.packets.poll()) != null;) {
            mc.packetProcessor().scheduleIfPossible(expected, new DeferredPacket(packet, expected, expectedLevel));
         }
      } catch (RejectedExecutionException shuttingDown) {
         this.packets.clear();
      }
   }

  /** Local-only envelope: never encoded, retains the original listener and world for replay. */
   private record DeferredPacket(Packet<?> packet, ClientPacketListener expected, Object expectedLevel)
      implements Packet<ClientPacketListener> {
      @Override
      @SuppressWarnings({"unchecked", "rawtypes"})
      public PacketType<? extends Packet<ClientPacketListener>> type() { return (PacketType)this.packet.type(); }

      @Override
      @SuppressWarnings("unchecked")
      public void handle(ClientPacketListener listener) {
  // Native PacketProcessor also checks listener.shouldHandleMessage before calling us.
         if (listener == this.expected && mc.getConnection() == this.expected && mc.level == this.expectedLevel
            && listener.shouldHandleMessage(this.packet)) {
            ((Packet<ClientPacketListener>)this.packet).handle(listener);
         }
      }
   }

   @EventTarget
   @EventPriority(Integer.MAX_VALUE)
   public synchronized void onAttack(AttackEvent event) {
  // Covers Aura's NoEvent path as well as ordinary/manual attacks, conservatively
  // reserving this tick even if a later network guard cancels that attack attempt.
      if (!event.isCancelled() && mc.player != null && mc.isSameThread()) this.lastAttackTick = mc.player.tickCount;
   }

   @EventTarget
   @EventPriority(12)
   public synchronized void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || !this.context()) return;
      if (this.cooldown > 0) --this.cooldown;
      if (this.suspended() || this.delaying && (++this.delayTicks >= MAX_DELAY_TICKS
         || this.currentTarget() == null) || this.counterRemaining > 0 && ++this.counterTicks > 40) {
         this.flush();
         this.counterRemaining = 0;
      }
   }

   @EventTarget
   @EventPriority(12)
   public synchronized void onMotion(MotionEvent event) {
      if (!event.isPre() || !this.context() || this.cooldown > 0) return;
      if (this.suspended() || mc.gui.screen() != null || mc.player.isUsingItem()) {
         this.flush();
         this.counterRemaining = 0;
         return;
      }
      LivingEntity target = this.currentTarget();
      if (this.delaying && target != null && mc.player.isSprinting()
         && (!this.delayTillGround.get() || mc.player.onGround())
         && mc.player.getEyePosition().distanceTo(RotationUtil.getNearestPointBB(
            mc.player.getEyePosition(), target.getBoundingBox())) <= this.releaseDistance.getValue()
         && this.aimingAt(target)) {
         this.flush();
         if (!this.context() || !mc.player.isAlive()) return;
         this.counterRemaining = requiredAttacks(mc.player.getDeltaMovement().horizontalDistance(), this.targetMotion.getValue());
         this.counterTicks = 0;
      }
      if (this.counterRemaining <= 0 || target == null || !mc.player.isSprinting() || !this.aimingAt(target)) return;
      if (mc.player.getDeltaMovement().horizontalDistance() < this.targetMotion.getValue()) {
         this.counterRemaining = 0;
         return;
      }
  // Aura runs before Motion PRE. Its normal attack can already perform this tick's slowdown.
      if (this.lastAttackTick == mc.player.tickCount) return;
      KillAura aura = this.getModule(KillAura.class);
      if (aura.isEnabled() && !aura.canAttackTarget(target)) return;
      AttackEvent attackEvent = new AttackEvent(target);
      Client.INSTANCE.getEventManager().call(attackEvent);
      if (attackEvent.isCancelled()) return;
      try (var ignored = AuraAttackGuard.begin(target, aura)) {
         mc.gameMode.ensureHasSentCarriedItem();
         if (!PacketUtils.trySendPacket(PacketUtils.attackPacket(target), false)) return;
         mc.player.setDeltaMovement(mc.player.getDeltaMovement().multiply(0.6, 1.0, 0.6));
         mc.player.setSprinting(false);
         mc.player.swing(InteractionHand.MAIN_HAND);
         --this.counterRemaining;
      }
   }

   static int requiredAttacks(double strength, double threshold) {
      if (!Double.isFinite(strength) || !Double.isFinite(threshold) || threshold <= 0 || strength < threshold) return 0;
      for (int attacks = 1; attacks <= 9; ++attacks) {
         strength *= 0.6;
         if (strength < threshold) return attacks;
      }
      return 9;
   }

   private LivingEntity currentTarget() {
      KillAura aura = this.getModule(KillAura.class);
      if (this.requireAura.get()) {
         return aura.isEnabled() && aura.target != null && aura.target.isAlive() && !aura.target.isRemoved() ? aura.target : null;
      }
      return mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity living
         && living != mc.player && living.isAlive() && !living.isRemoved()
         && !wtf.moonlight.util.ClientVisualEntities.isVisual(living)
         && (!(living instanceof net.minecraft.world.entity.player.Player player)
            || !Client.INSTANCE.getFriendManager().isFriend(player)) ? living : null;
   }

   private boolean aimingAt(LivingEntity target) {
      return CombatRaycast.hitsTarget(target, RotationUtil.serverRotation, 3.0, false);
   }

   @EventTarget
   public synchronized void onMoveInput(MoveInputEvent event) {
      if ((this.delaying || this.counterRemaining > 0) && mc.gui.screen() == null) {
         event.setForward(1.0F);
         event.setStrafe(0.0F);
         if (this.counterRemaining > 0) event.setJumping(false);
      }
   }

   @EventTarget
   public synchronized void onSprint(SprintEvent event) {
      if (mc.player != null && mc.gui.screen() == null && (this.delaying || this.counterRemaining > 0)
         && !mc.player.isUsingItem() && !mc.player.isShiftKeyDown()) mc.player.setSprinting(true);
   }

   private void flush() {
      if (!mc.isSameThread()) {
         this.scheduleFlush();
         return;
      }
      this.delaying = false;
      this.delayTicks = 0;
      if (this.connection != mc.getConnection() || this.level != mc.level || mc.level == null) {
         this.packets.clear();
         return;
      }
      this.replaying = true;
      try {
         for (Packet<?> packet; (packet = this.packets.poll()) != null;) {
            if (this.connection != mc.getConnection() || this.level != mc.level) {
               this.packets.clear();
               break;
            }
            PacketUtils.receive(packet);
         }
      } finally {
         this.replaying = false;
      }
   }

   private void clear() {
      this.packets.clear();
      this.delaying = false;
      this.delayTicks = this.counterRemaining = this.counterTicks = this.cooldown = 0;
      this.lastAttackTick = -1;
   }

   private boolean allowedDuringDelay(Packet<?> packet) {
  // Entity positions must continue updating so the counter can wait for an approaching target.
      return packet instanceof ClientboundKeepAlivePacket
  // These native handlers run directly on Netty rather than PacketProcessor; never split
  // chunk-batch boundaries between the delayed world packets and their native replies.
         || packet instanceof ClientboundChunkBatchStartPacket || packet instanceof ClientboundChunkBatchFinishedPacket
         || packet instanceof ClientboundDebugSamplePacket || packet instanceof ClientboundPongResponsePacket
         || packet instanceof ClientboundLowDiskSpaceWarningPacket || packet instanceof ClientboundMoveEntityPacket
         || packet instanceof ClientboundTeleportEntityPacket || packet instanceof ClientboundEntityPositionSyncPacket
         || packet instanceof ClientboundRotateHeadPacket || packet instanceof ClientboundRemoveEntitiesPacket
         || packet instanceof ClientboundSetEntityDataPacket data && data.id() != mc.player.getId()
         || packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() != mc.player.getId()
         || packet instanceof ClientboundSetHealthPacket || packet instanceof ClientboundDamageEventPacket
         || packet instanceof ClientboundHurtAnimationPacket || packet instanceof ClientboundSystemChatPacket
         || packet instanceof ClientboundPlayerChatPacket || packet instanceof ClientboundSoundPacket
         || packet instanceof ClientboundSoundEntityPacket || packet instanceof ClientboundSetEquipmentPacket;
   }
}
