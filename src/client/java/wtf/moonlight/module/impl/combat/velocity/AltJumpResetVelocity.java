package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.combat.BackTrack;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.impl.movement.HighJump;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.RotationUtil;

/**  AntiKB Jump Reset: one input jump per knockback, optional facing and swing prediction. */
public final class AltJumpResetVelocity extends Mode<Velocity> {
   private final BoolValue rotate = this.bool("Rotate", true);
   private final BoolValue followDirection = this.bool("Follow Direction", true);
   private final BoolValue predict = this.bool("Predict", false);
   private final SliderValue rotateTicks = this.number("Rotate Ticks", 12, 3, 20, 1);
   private final AtomicReference<Knockback> pending = new AtomicReference<>();
   private record Knockback(Object connection, Object level, Vec3 motion) { }
   private Object connection;
   private Object level;
   private int pendingTicks;
   private int lastKnockbackTick = -100;
   private int lastPredictionTick = -100;
   private int rotationTicks;
   private Float yaw;
   private float[] ownedRotation;

   public AltJumpResetVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() { this.reset(); }

   @Override
   public void onDisable() { this.reset(); }

   @EventTarget
   public void onWorld(WorldEvent event) { this.reset(); }

   private void reset() {
      this.pending.set(null);
      this.pendingTicks = this.rotationTicks = 0;
      this.yaw = null;
      this.releaseRotation();
      this.lastKnockbackTick = this.lastPredictionTick = -100;
      this.connection = mc.getConnection();
      this.level = mc.level;
   }

   private void releaseRotation() {
      RotationUtil.releaseRotation(this.ownedRotation);
      this.ownedRotation = null;
   }

   private void cancelPending() {
      this.pending.set(null);
      this.pendingTicks = this.rotationTicks = 0;
      this.yaw = null;
      this.releaseRotation();
   }

   private boolean suspended() {
      return this.getModule(Scaffold.class).isEnabled() || this.getModule(LongJump.class).isEnabled()
         || this.getModule(HighJump.class).isEnabled() || this.getModule(BackTrack.class).isEnabled()
         || BlinkComponent.blinking || Clutch.isWorking();
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING && !event.isCancelled() && mc.player != null
         && event.getNetHandler() == mc.getConnection() && event.getPacket() instanceof ClientboundSetEntityMotionPacket motion && motion.id() == mc.player.getId()) {
  // Only publish immutable input on Netty; rotation and player state are changed on the tick thread.
         this.pending.set(new Knockback(mc.getConnection(), mc.level, motion.movement()));
      }
   }

   @EventTarget
   @EventPriority(12)
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) return;
      if (this.connection != mc.getConnection() || this.level != mc.level) this.reset();
      if (this.suspended() || mc.gui.screen() != null || !mc.player.isAlive()) {
         this.cancelPending();
         return;
      }
      Knockback knockback = this.pending.getAndSet(null);
      if (knockback != null && knockback.connection() == mc.getConnection() && knockback.level() == mc.level) {
         this.lastKnockbackTick = mc.player.tickCount;
         this.pendingTicks = 2;
         KillAura aura = this.getModule(KillAura.class);
         if ((this.rotate.get() || this.followDirection.get()) && !(aura.isEnabled() && aura.target != null)
            && knockback.motion().horizontalDistanceSqr() > 1.0E-12) {
            this.yaw = (float)Math.toDegrees(Math.atan2(knockback.motion().x, -knockback.motion().z));
            this.rotationTicks = this.rotateTicks.getValue().intValue();
         }
      }
      if (this.yaw != null) {
         if (this.rotationTicks-- <= 0 || !this.rotate.get() && !this.followDirection.get()) {
            this.yaw = null;
            this.releaseRotation();
         } else {
            RotationUtil.setRotation(new float[]{this.yaw, mc.player.getXRot()}, MovementCorrection.SILENT, 1);
            this.ownedRotation = RotationUtil.currentRotation;
         }
      }
   }

   @EventTarget
   @EventPriority(12)
   public void onMoveInput(MoveInputEvent event) {
      LocalPlayer player = mc.player;
      if (player == null || mc.gui.screen() != null || this.suspended()) {
         this.cancelPending();
         return;
      }
      if (this.yaw != null && this.followDirection.get()) {
         event.setForward(1.0F);
         event.setStrafe(0.0F);
      }
  // Input can stop ticking while sleeping/using a screen; never carry an old jump until wake-up.
      if (player.tickCount - this.lastKnockbackTick > 2) this.pendingTicks = 0;
      boolean incoming = this.pendingTicks > 0;
      if (incoming) --this.pendingTicks;
      if (canJump(player) && !player.isOnFire() && !event.isSneaking() && (incoming || this.shouldPredict(player))) {
         event.setJumping(true);
         this.pendingTicks = 0;
         this.lastPredictionTick = player.tickCount;
      }
   }

   private static boolean canJump(LocalPlayer player) {
      return player.onGround() && !player.onClimbable() && !player.isInWater() && !player.isInLava()
         && !player.isPassenger() && !player.getAbilities().flying && !player.isInWeb();
   }

   private boolean shouldPredict(LocalPlayer player) {
      if (!this.predict.get() || player.tickCount - this.lastPredictionTick < 4) return false;
      if (player.hurtTime > 0) {
         int age = player.tickCount - this.lastKnockbackTick;
         return age >= 0 && age <= 2 && this.lastPredictionTick < this.lastKnockbackTick;
      }
      KillAura aura = this.getModule(KillAura.class);
      LivingEntity target = aura.isEnabled() ? aura.target : null;
      if (target == null || !target.isAlive() || !target.swinging || target.swingTime > 1) return false;
      Vec3 eyes = target.getEyePosition();
      double distance = eyes.distanceTo(player.getEyePosition());
      if (distance > 3.2) return false;
      Vec3 look = target.getLookAngle();
      double dx = player.getX() - target.getX(), dz = player.getZ() - target.getZ();
      double denominator = Math.hypot(dx, dz) * Math.hypot(look.x, look.z);
      if (denominator > 1.0E-8 && (look.x * dx + look.z * dz) / denominator < 0.866) return false;
      return player.getBoundingBox().inflate(0.1).clip(eyes, eyes.add(look.scale(distance + 0.5))).isPresent();
   }
}
