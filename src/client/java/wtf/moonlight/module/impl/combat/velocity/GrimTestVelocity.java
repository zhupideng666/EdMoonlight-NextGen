package wtf.moonlight.module.impl.combat.velocity;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.PlayerUtil;
import net.minecraft.world.InteractionHand;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * PrimeGrim 礼包 GrimTestVelocity，逻辑未改，仅适配 Moonlight API。
 * 混淆映射：ab = ClientboundEntityEventPacket，a = ClientboundKeepAlivePacket，c = ClientboundSystemChatPacket，bt = ClientboundCustomPayloadPacket。
 * Grim Full 的 setPacket 改为原地修改 yaw/pitch（原逻辑只替换同类型 C05/C06，等价）。
 */
public final class GrimTestVelocity extends Mode<Velocity> {
   private final ListValue mode = this.list("Type", new String[]{"Reduce", "Jump Reset", "Grim Full"}, "Reduce");
   private final SliderValue minAttacks = this.number("Min Attacks", 2, 1, 5, 1, () -> !this.u("Reduce"));
   private final SliderValue maxAttacks = this.number("Max Attacks", 3, 1, 10, 1, () -> !this.u("Reduce"));
   private final BoolValue delayRelease = this.bool("Delay Release", false, () -> !this.u("Reduce"));
   private final SliderValue delaySpeedThreshold = this.number(
      "Delay Speed Threshold", 0.6, 0.1, 2, 0.05, () -> !this.u("Reduce") || !this.delayRelease.get()
   );
   private final SliderValue delayTimeoutMs = this.number("Delay Timeout (ms)", 5000, 50, 10000, 50, () -> !this.u("Reduce") || !this.delayRelease.get());
   private final SliderValue jumpResetTick = this.number("Jump Reset Tick", 1, 0, 9, 1, () -> !this.u("Jump Reset"));
   private final SliderValue grimLevel = this.number("Grim Level", 0.001, 0.001, 0.1, 0.001, () -> !this.u("Grim Full"));
   private Entity target;
   private boolean velocityReceived;
   private int jumpResetCountdown;
   private double knockbackSpeed;
   private int pendingAttacks;
   private volatile int armedAttacks;
   private boolean hurtReceived;
   private long enableTime;
   private boolean wasNotSprinting;
   private int attackCount;
   private final Random random = new Random();
   private final Queue<Packet<?>> delayedPackets = new ConcurrentLinkedQueue<>();
   private boolean delaying;
   private Vec3 pendingVelocity;
   private long delayStart;
   private boolean velocityApplied;
   private boolean skipNextDelay;

   public GrimTestVelocity(String name, Velocity velocity) {
      super(name, velocity);
   }

   @EventTarget
   public void onPacketSend(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING && mc.player != null && mc.level != null) {
         if (this.u("Grim Full")) {
            if (event.getPacket() instanceof ServerboundMovePlayerPacket c03packetplayer && c03packetplayer.hasRot) {
               float f = c03packetplayer.yRot;
               float f1 = c03packetplayer.xRot;
               if (this.h(f) || this.h(f1)) {
                  float f2 = this.grimLevel.getValue();
                  float f3 = f + (this.random.nextBoolean() ? 1 : -1) * f2;
                  float f4 = f1 + (this.random.nextBoolean() ? 1 : -1) * f2;
                  if (c03packetplayer instanceof ServerboundMovePlayerPacket.PosRot || c03packetplayer instanceof ServerboundMovePlayerPacket.Rot) {
                     c03packetplayer.yRot = f3;
  // pitch 噪声可能把 ±90 推到 90.001，Grim 2.3.65 BadPacketsD 判定越界
                     c03packetplayer.xRot = Mth.clamp(f4, -90.0F, 90.0F);
                  }
               }
            }
         }
      }
   }

   @EventTarget
   public void onPacketReceive(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING || mc.player == null || mc.level == null) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (this.u("Grim Full")) {
         if (packet instanceof ClientboundSetEntityMotionPacket s12packetentityvelocity && s12packetentityvelocity.id() == mc.player.getId()) {
            event.setCancelled(true);
            return;
         }

         if (packet instanceof ClientboundPlayerPositionPacket s08packetplayerposlook) {
            mc.player.setPos(net.minecraft.world.entity.PositionMoveRotation.calculateAbsolute(
               net.minecraft.world.entity.PositionMoveRotation.of(mc.player), s08packetplayerposlook.change(), s08packetplayerposlook.relatives()
            ).position());
            mc.player.setDeltaMovement(0.0, 0.0, 0.0);
            event.setCancelled(true);
            return;
         }
      }

      if (this.u("Reduce") && this.delayRelease.get() && packet instanceof ClientboundPlayerPositionPacket && !this.delaying) {
         this.skipNextDelay = true;
         this.t("Flag detected, skipping next delay.");
      }

      if (packet instanceof ClientboundEntityEventPacket ab && ab.getEntity(mc.level) == mc.player && ab.getEventId() == 2) {
         this.hurtReceived = true;
      }

      if (packet instanceof ClientboundSetEntityMotionPacket s12packetentityvelocity1) {
         if (s12packetentityvelocity1.id() != mc.player.getId()) {
            return;
         }

         this.velocityReceived = true;
         KillAura killaura = this.getModule(KillAura.class);
         this.target = killaura != null ? killaura.target : null;
         double d0 = s12packetentityvelocity1.movement().x;
         double d1 = s12packetentityvelocity1.movement().y;
         double d2 = s12packetentityvelocity1.movement().z;
         double d3 = Math.sqrt(d0 * d0 + d2 * d2);
         this.knockbackSpeed = d3;
         if (this.u("Reduce")) {
            if (this.hurtReceived) {
               this.hurtReceived = false;
               if (this.isInLiquidOrWeb()) {
                  return;
               }

               if (System.currentTimeMillis() - this.enableTime < 1000L) {
                  return;
               }

               if (d3 < 0.1) {
                  return;
               }

               if (!mc.player.isSprinting()) {
                  return;
               }

               if (this.delayRelease.get() && !this.skipNextDelay) {
                  if (d3 >= this.delaySpeedThreshold.getValue().doubleValue()) {
                     event.setCancelled(true);
                     this.delaying = true;
                     this.pendingVelocity = new Vec3(d0, d1, d2);
                     this.delayStart = System.currentTimeMillis();
                     this.t("Strong KB (speed: " + String.format("%.3f", d3) + "), delay started.");
                     return;
                  }

                  this.t("Weak KB (speed: " + String.format("%.3f", d3) + "), normal reduce.");
               }

               if (this.skipNextDelay) {
                  this.skipNextDelay = false;
                  this.t("Flagged, using normal reduce this time.");
               }

  // 在 netty 线程只“预约”，真正生效放到主线程 VelocityEvent（S12 应用前一刻），避免击退还没应用就先减速
               this.armedAttacks = this.getRandomAttackCount();
               this.wasNotSprinting = !mc.player.isSprinting();
            }
         } else if (this.u("Jump Reset")) {
            this.jumpResetCountdown = this.jumpResetTick.getValue().intValue();
         }
      }

      if (this.delaying) {
         if (packet instanceof ClientboundBlockUpdatePacket || packet instanceof ClientboundSoundPacket || packet instanceof ClientboundSystemChatPacket) {
            return;
         }

         if (packet instanceof ClientboundSetPlayerTeamPacket || packet instanceof ClientboundKeepAlivePacket) {
            return;
         }

         if (packet instanceof ClientboundSetHealthPacket s06packetupdatehealth) {
            if (s06packetupdatehealth.getHealth() <= 0.0F) {
               this.t("Player died, releasing all packets.");
               this.endDelay(true);
            }

            return;
         }

         if (packet instanceof ClientboundCustomPayloadPacket || packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundPlayerPositionPacket) {
            this.t("Critical packet received, releasing all packets.");
            this.endDelay(true);
            return;
         }

         this.delayedPackets.add(packet);
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onPreUpdate(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      if (mc.player.hurtTime == 0) {
         this.velocityReceived = false;
         this.knockbackSpeed = 0.0;
      }

      if (this.delaying && this.pendingVelocity != null) {
         HitResult movingobjectposition = mc.hitResult;
         if (movingobjectposition != null && movingobjectposition.getEntity() instanceof Player entityplayer) {
            KillAura aura = this.getModule(KillAura.class);
            if (aura.isEnabled() && !aura.canAttackTarget(entityplayer)) {
               Vec3 fullVelocity = this.pendingVelocity;
               this.endDelay(true);
               mc.player.setDeltaMovement(fullVelocity);
               this.velocityApplied = true;
               return;
            }
  // 先释放暂存的 transaction 再攻击：否则 C02 会夹在 C03 与 pong 之间，触发 PostCheck（PostCheck.java:85-90）
            Vec3 velocity = this.pendingVelocity;
            this.endDelay(true);
            int i = this.getRandomAttackCount();
            int slows = this.allowedSlows();
            double d0 = 1.0;

            for (int j = 0; j < i; j++) {
               if (mc.player.isSprinting()) {
                  mc.player.setSprinting(false);
               }

               try (var ignored = wtf.moonlight.util.player.AuraAttackGuard.begin(entityplayer, aura)) {
                  PlayerUtil.attack(entityplayer, true);
               }
               if (slows-- > 0) {
                  d0 *= 0.6;
               }
            }

            mc.player.setDeltaMovement(velocity.x * d0, velocity.y, velocity.z * d0);
            this.t("Target acquired, attacks: " + i + ", KB reduced to " + String.format("%.1f%%", d0 * 100.0));
            return;
         }

         if (!this.velocityApplied) {
            long k = System.currentTimeMillis() - this.delayStart;
            if (k >= this.delayTimeoutMs.getValue().longValue()) {
               mc.player.setDeltaMovement(this.pendingVelocity.x, this.pendingVelocity.y, this.pendingVelocity.z);
               this.t("Timeout (" + k + "ms), applying full KB.");
               this.velocityApplied = true;
            }
         }

         if (this.velocityApplied) {
            this.endDelay(true);
         }
      }

      if (this.skipNextDelay && mc.player.hurtTime == 0) {
         this.skipNextDelay = false;
      }

      if (this.u("Reduce") && this.target != null && this.pendingAttacks > 0) {
         KillAura aura = this.getModule(KillAura.class);
         if (aura.isEnabled() && (!(this.target instanceof net.minecraft.world.entity.LivingEntity living) || !aura.canAttackTarget(living))) {
            this.pendingAttacks = 0;
            return;
         }
         if (this.wasNotSprinting) {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
         }

         int slows = this.allowedSlows();

         while (this.pendingAttacks >= 1) {
            mc.gameMode.ensureHasSentCarriedItem();
            var attack = PacketUtils.attackPacket(this.target);
            if (!wtf.moonlight.util.player.AuraAttackGuard.allowReplay(attack)) {
               this.pendingAttacks = 0;
               break;
            }
  // 1.8：只发 C02 + swingItem，减速在下面按 Grim 允许的次数手动做（本地攻击会再 ×0.6 一次）
            wtf.moonlight.util.packet.PacketUtils.sendPacket(attack);
            mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
  // Grim 2.3.65 只允许 PacketPlayerAttack.java:53-73 计算出的减速次数；多出的 ×0.6 = Simulation / AntiKB
            if (slows-- > 0) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * 0.6, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * 0.6);
            }

  // 原逻辑此处 mc.player.onGround = false：客户端改用空中摩擦而 Grim 按地面预测，每次都偏移 → 已删
            this.pendingAttacks--;
         }

         if (this.wasNotSprinting) {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
            this.wasNotSprinting = false;
         }
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
  // 原逻辑在 PRE 先减计数再在这里判断 == 1，默认 Jump Reset Tick=1 时几乎从不触发；改为在这里倒数（0 = 关闭）
      if (mc.player != null && this.u("Jump Reset") && this.jumpResetCountdown > 0 && --this.jumpResetCountdown == 0 && mc.player.onGround()) {
         event.setJumping(true);
         event.setForward(1.0F);
      }
   }

   @Override
   public void onEnable() {
      this.enableTime = System.currentTimeMillis();
   }

   @Override
   public void onDisable() {
      this.velocityReceived = false;
      this.jumpResetCountdown = 0;
      this.target = null;
      this.knockbackSpeed = 0.0;
      this.pendingAttacks = 0;
      this.armedAttacks = 0;
      this.hurtReceived = false;
      this.wasNotSprinting = false;
      this.endDelay(true);
   }

   private void endDelay(boolean var1) {
      this.delaying = false;
      if (var1) {
         BlinkComponent.dispatch();

         while (!this.delayedPackets.isEmpty()) {
            Packet<?> packet = this.delayedPackets.poll();
            if (packet != null) {
               PacketUtils.receive(packet);
            }
         }
      } else {
         this.delayedPackets.clear();
      }

      this.pendingVelocity = null;
      this.velocityApplied = false;
      this.delayStart = 0L;
   }

   private void t(String var1) {
      if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.VELOCITY_TEST)) {
         DebugUtil.sendMessage("[Delay] " + var1);
      }
   }

  /** Grim 2.3.65 PacketPlayerAttack.java:53-73：1.8 客户端（无击退附魔）每 tick 最多 1 次 ×0.6，1.9+ 最多 5 次。 */
   private int allowedSlows() {
      boolean legacy = ProtocolUtil.isOlderThanOrEqual1_8();
      boolean knockbackEnchant = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(19), mc.player.getMainHandItem()) > 0;
      return legacy && !knockbackEnchant ? 1 : 5;
   }

   @EventTarget
   public void onVelocity(VelocityEvent event) {
      if (this.armedAttacks > 0) {
         this.pendingAttacks = this.armedAttacks;
         this.armedAttacks = 0;
      }
   }

   private boolean h(float var1) {
      float f = Math.abs(var1 % 90.0F);
      return f < 0.01F || f > 89.99F;
   }

   private int getRandomAttackCount() {
      int i = this.minAttacks.getValue().intValue();
      int j = this.maxAttacks.getValue().intValue();
      if (i < 1) {
         i = 1;
      }

      if (j < 1) {
         j = 1;
      }

      if (i > j) {
         int k = i;
         i = j;
         j = k;
      }

      if (i == j) {
         this.attackCount = i;
         return i;
      } else {
         this.attackCount = ThreadLocalRandom.current().nextInt(i, j + 1);
         return this.attackCount;
      }
   }

   private boolean isInLiquidOrWeb() {
      if (mc.player == null || mc.level == null) {
         return false;
      } else if (mc.player.isInWater() || mc.player.isInLava()) {
         return true;
      } else if (mc.player.onClimbable()) {
         return true;
      } else {
         BlockPos blockpos = mc.player.blockPosition();
         return mc.level.getBlockState(blockpos).getBlock() instanceof WebBlock;
      }
   }

   private boolean u(String var1) {
      return this.mode.getValue() != null && this.mode.getValue().equalsIgnoreCase(var1);
   }
}
