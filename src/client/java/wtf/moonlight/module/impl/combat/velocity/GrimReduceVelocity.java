package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.Comparator;
import java.util.List;
import wtf.moonlight.component.BadPacketsComponent;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.component.EntityTickComponent;
import wtf.moonlight.component.TargetComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.impl.movement.speed.GrimSpeed;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

/**
 * PrimeGrim 礼包 GrimReduceVelocity，逻辑未改，仅适配 Moonlight API。
 * 混淆映射：ae = ticksSinceVelocity，Zl = ticksSinceTeleport，tR = offGroundTicks，aY = ticksSinceAttack（EntityTickComponent），
 * jE = KillAura.target，m = ServerboundSwingPacket，z = ClientboundTeleportEntityPacket，ad = ClientboundSetEntityDataPacket，
 * TargetComponent.f(range) = getTargets(range)，bR() = getTargets()，PlayerUtil.v = calculatePerfectRangeToEntity，RotationUtil.y = getAngles。
 * Prime 优先级 VERY_LOW(0)/MEDIUM(2) 映射为 Moonlight 12/10。
 */
public class GrimReduceVelocity extends Mode<Velocity> {
   public static boolean dj = false;
   public final ConcurrentLinkedQueue<Packet<?>> delayedPackets = new ConcurrentLinkedQueue<>();
   public SliderValue reduceTicks;
   public boolean shouldReduce;
   public BoolValue delayPlus;
   public BoolValue rotations;
   public static float jq;
   public BoolValue delayTillGround = this.bool("Delay till Ground", true);
   public SliderValue range;
   public static float jp;
   public BoolValue stopSprint;
   public BoolValue jumpReset = this.bool("Jump Reset", true);
   public BoolValue extraHit;
   public static boolean dk;
   public static boolean flushingPackets;
   public SliderValue teleportDisableTicks;
   public BoolValue onSwingDisableOnAura;
   public boolean pendingJumpReset;
   private int holdTicks;

   public GrimReduceVelocity(String name, Velocity velocity) {
      super(name, velocity);
      this.reduceTicks = this.number("Reduce Ticks", 14, 1, 20, 1);
      this.teleportDisableTicks = this.number("Teleport Disable Ticks", 2, 1, 7, 1);
      this.onSwingDisableOnAura = this.bool("On Swing Disable on Aura", true);
      this.rotations = this.bool("Rotate", false);
      this.delayPlus = this.bool("Delay Plus", false);
      this.extraHit = this.bool("Extra Hit", true);
      this.stopSprint = this.bool("Stop Sprint", true);
      this.range = this.number("Range", 8, 1, 100, 1);
   }

   public static Vec3 closestPointOnBox(Vec3 vec, AABB axisAlignedBB) {
      double d5 = clamp(vec.x, axisAlignedBB.minX, axisAlignedBB.maxX);
      double d6 = clamp(vec.y, axisAlignedBB.minY, axisAlignedBB.maxY);
      double d7 = clamp(vec.z, axisAlignedBB.minZ, axisAlignedBB.maxZ);
      return new Vec3(d5, d6, d7);
   }

   private boolean grimSpeedFastFall() {
      Speed speed = this.getModule(Speed.class);
      return speed.isEnabled() && speed.getRiseMode() instanceof GrimSpeed grimSpeed && grimSpeed.fastFall.get();
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING) {
         return;
      }

      boolean wo2 = this.grimSpeedFastFall();
      if (flushingPackets
         || mc.player.ed().ticksSinceTeleport < 3
         || mc.player.isInWeb()
         || !this.delayTillGround.get() && !this.delayPlus.get()
         || wo2) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundSetEntityMotionPacket s12PacketEntityVelocity && s12PacketEntityVelocity.id() == mc.player.getId()) {
         this.pendingJumpReset = true;
         this.delayedPackets.add(s12PacketEntityVelocity);
         dj = true;
         event.setCancelled(true);
      }

  // Grim 2.3.65：只暂存 S32/S14/S1C/S18 时，S08、药水、属性等包会先于它们的 transaction 到达客户端，
  // 回弹时客户端在 pong 发出前就应答了 S08 → BadPacketsN + 无限重发（SetbackTeleportUtil.java:286-308）。
  // 改为暂存击退之后的所有包（KeepAlive / Respawn 除外），整体保持原顺序释放，在 Grim 看来就是普通延迟。
      if (dj && !event.isCancelled() && !(packet instanceof ClientboundKeepAlivePacket) && !(packet instanceof ClientboundRespawnPacket)) {
         this.delayedPackets.add(packet);
         event.setCancelled(true);
      }
   }

   @EventTarget
   @EventPriority(12)
   public void onPreUpdateVeryLow(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE) {
         return;
      }

      this.shouldReduce = false;
      KillAura killAura = this.getModule(KillAura.class);
      List<LivingEntity> list2 = TargetComponent.getTargets(this.range.getValue().intValue());
      List<LivingEntity> list3 = TargetComponent.getTargets();
      LivingEntity entityLivingBase2 = killAura.isEnabled() && killAura.target != null ? killAura.target : this.getClosest(list3);
      if (entityLivingBase2 == null) {
         return;
      }

      if (mc.player.ed().ticksSinceVelocity < 7 && this.rotations.get() && !this.getModule(Scaffold.class).isEnabled()) {
         this.lookAt(entityLivingBase2);
      }

      if (this.getParent().onSwing.get() && !mc.player.swinging) {
         if (this.getModule(KillAura.class).target == null) {
            return;
         }

         if (!this.onSwingDisableOnAura.get()) {
            return;
         }
      }

      boolean wo2 = this.grimSpeedFastFall();
      if (mc.player.tickCount <= 20) {
         return;
      }

      if (wo2) {
         return;
      }

      LivingEntity entityLivingBase = killAura.isEnabled() && killAura.target != null ? killAura.target : this.getClosest(list2);
      if (mc.player.ed().ticksSinceVelocity <= this.reduceTicks.getValue().intValue()
         && !BadPacketsComponent.bad(false, false, false, true, false)
         && !this.getModule(Scaffold.class).isEnabled()
         && mc.player.ed().ticksSinceTeleport > this.teleportDisableTicks.getValue().intValue()) {
         this.shouldReduce = true;
      }

      List<LivingEntity> list = TargetComponent.getTargets(this.range.getValue().intValue());
      if (list == null || list.isEmpty()) {
         if (killAura == null) {
            return;
         }

         if (killAura.target == null) {
            return;
         }
      }

      if (killAura.isEnabled() && killAura.target != null) {
         LivingEntity entityLivingBase4 = killAura.target;
         HitResult movingObjectPosition = mc.hitResult;
         if (!(
            mc.player.distanceTo(entityLivingBase4) <= 3.0
               || movingObjectPosition instanceof EntityHitResult entityHit && entityHit.getEntity() == entityLivingBase4
               || this.range.getValue().intValue() <= 3
         )) {
  // Grim 2.3.65：原逻辑在此把 pitch 转到 ~90（看脚下）后照样补刀，Reach 判定未命中碰撞箱（Reach.java:98/136/201），已去掉
         }
      } else {
         LivingEntity entityLivingBase5 = list.get(0);
         Vec3 vec3 = mc.player.getEyePosition(1.0F);
         AABB axisAlignedBB = entityLivingBase5.getBoundingBox().inflate(0.1, 0.1, 0.1);
         Vec3 vec = new Vec3(
               (axisAlignedBB.minX + axisAlignedBB.maxX) * 0.5, (axisAlignedBB.minY + axisAlignedBB.maxY) * 0.5, (axisAlignedBB.minZ + axisAlignedBB.maxZ) * 0.5
            )
            .subtract(vec3)
            .normalize();
         Vec3 vec33 = vec3.add(vec.x * 3.0, vec.y * 3.0, vec.z * 3.0);
         java.util.Optional<Vec3> hit = axisAlignedBB.clip(vec3, vec33);
         if (!((hit.isPresent() ? vec3.distanceTo(hit.get()) : vec3.distanceTo(closestPointOnBox(vec3, axisAlignedBB))) <= 3.0)
            && mc.player.ed().ticksSinceVelocity <= this.reduceTicks.getValue().intValue()
            && !BadPacketsComponent.bad(false, false, false, true, false)) {
  // 同上：去掉 pitch ~90 转头
         }
      }

      if (entityLivingBase == null) {
         return;
      }

  // Grim 2.3.65 Reach：原逻辑会对 Range（默认 8 格）内目标补刀，超过 3 格必被 Reach 取消/判定
      if (mc.player.distanceTo(entityLivingBase) > 3.0F) {
         return;
      }

      if (mc.player.ed().ticksSinceVelocity > this.reduceTicks.getValue().intValue() + 1) {
         return;
      }

      if (BadPacketsComponent.bad(false, false, false, true, false)) {
         return;
      }

      if (this.getModule(Scaffold.class).isEnabled()) {
         return;
      }

      if (mc.player.ed().ticksSinceTeleport <= this.teleportDisableTicks.getValue().intValue()) {
         return;
      }

      if (!this.extraHit.get()) {
         return;
      }

      this.attackWithLegacyOrder(entityLivingBase);
   }

  /** Legacy 1.8 target: send C02 before C0A and still run the local attack side effects used by prediction. */
   private void attackWithLegacyOrder(Entity target) {
      KillAura aura = this.getModule(KillAura.class);
      if (aura.isEnabled() && (!(target instanceof LivingEntity living) || !aura.canAttackTarget(living))) {
         return;
      }
      try (var ignored = wtf.moonlight.util.player.AuraAttackGuard.begin(target instanceof LivingEntity living ? living : null, aura)) {
      if (ProtocolUtil.isOlderThanOrEqual1_8()) {
         mc.gameMode.ensureHasSentCarriedItem();
         var attack = PacketUtils.attackPacket(target);
         if (!wtf.moonlight.util.player.AuraAttackGuard.allowReplay(attack)) return;
         PacketUtils.sendPacket(attack);
         if (!mc.gameMode.isSpectator()) {
            mc.player.attack(target);
            mc.player.resetAttackStrengthTicker();
         }
         PacketUtils.sendPacket(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      } else {
         PlayerUtil.attack(target, true);
      }
      }
   }

   @EventTarget
   @EventPriority(10)
   public void onPreUpdate(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE) {
         return;
      }

      KillAura killAura = this.getModule(KillAura.class);
      if (mc.player.onGround() && dj && !this.delayPlus.get()
         || mc.player.ed().ticksSinceTeleport < 3 && dj
         || this.delayPlus.get()
            && (mc.player.onGround() || !this.delayTillGround.get())
            && dj
            && (killAura.target == null || PlayerUtil.calculatePerfectRangeToEntity(killAura.target) < 2.7 || EntityTickComponent.ticksSinceAttack == 1)) {
         dj = false;
         flushingPackets = true;
         BlinkComponent.dispatch();
         for (Packet<?> p; (p = this.delayedPackets.poll()) != null; ) PacketUtils.receive(p);
         this.delayedPackets.clear();
         flushingPackets = false;
      }

  // 防止 Delay Plus 在地面上目标一直 >= 2.7 格时无限暂存（Grim max-transaction-time 60s 会踢出）
      if (dj) {
         this.holdTicks++;
      } else {
         this.holdTicks = 0;
      }

      if ((mc.player.ed().offGroundTicks > 25 || this.holdTicks > 40) && dj) {
         this.holdTicks = 0;
         dj = false;
         flushingPackets = true;
         BlinkComponent.dispatch();
         for (Packet<?> p; (p = this.delayedPackets.poll()) != null; ) PacketUtils.receive(p);
         this.delayedPackets.clear();
         flushingPackets = false;
      }
   }

   @EventTarget
   public void onPreMotion(MotionEvent event) {
      if (event.isPre()) {
         this.pendingJumpReset = false;
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.pendingJumpReset && this.jumpReset.get()) {
         event.setJumping(true);
      }

      if (mc.player.ed().ticksSinceVelocity < 7 && this.rotations.get() && !this.getModule(Scaffold.class).isEnabled()) {
         event.setForward(1.0F);
         event.setStrafe(0.0F);
      }
   }

   public static double clamp(double d2, double d3, double d4) {
      return d2 < d3 ? d3 : Math.min(d2, d4);
   }

   public LivingEntity getClosest(List<LivingEntity> list) {
      return list != null && !list.isEmpty()
         ? list.stream().min(Comparator.comparingDouble(entity -> mc.player.distanceTo(entity))).orElse(null)
         : null;
   }

   public void lookAt(Entity entity) {
      if (entity != null) {
         float[] vector2f = RotationUtil.getAngles(entity);
         RotationUtil.setRotation(new float[]{vector2f[0], mc.player.xRot}, MovementCorrection.SILENT);
      }
   }
}
