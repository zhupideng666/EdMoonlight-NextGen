// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.combat;
import net.minecraft.world.InteractionHand;
import wtf.moonlight.util.input.Keys;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.ExplosionVelocityEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.MoveMathEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.velocity.Grim2Velocity;
import wtf.moonlight.module.impl.combat.velocity.GrimReduceVelocity;
import wtf.moonlight.module.impl.combat.velocity.GrimTestVelocity;
import wtf.moonlight.module.impl.combat.velocity.GrimVelocity;
import wtf.moonlight.module.impl.combat.velocity.HeypixelVelocity;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.impl.misc.Debug;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.impl.player.InvManager;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "Velocity",
   category = Categor.Combat
)
public class Velocity extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   public final ListValue mode = new ListValue(
      "Mode",
      new String[]{
         "Grim",
         "Cancel",
         "Legit",
         "Legit 2",
         "Polar",
         "Intave",
         "Reduce",
         "Boost",
         "Skip Tick",
         "Jump Reset",
         "Matrix Semi",
         "Matrix Reverse",
         "Polar Under Block",
         "Grim Prime",
         "Grim 2",
         "Grim Reduce",
         "Grim Test",
         "NoXZ (Alt)",
         "Jump Reset (Alt)",
         "Reversal",
         "Eps Reduce",
         "Eps Delay",
         "BlocksMC (Retro)",
         "Heypixel",
         "AAC (Modern)",
         "Flag (Modern)"
      },
      "Skip Tick",
      this
   );
   private final ListValue grimMode = new ListValue("Grim Mode", new String[]{"Reduce", "Send C07"}, "Reduce", this, () -> this.mode.is("Grim"));
   private final SliderValue stuckTick = new SliderValue("Stuck Tick", 4.0F, 3.0F, 8.0F, this, () -> this.mode.is("Grim") && this.grimMode.is("Send C07"));
   private final SliderValue maxHoldTicks = new SliderValue("Max Hold Ticks", 6.0F, 2.0F, 20.0F, 1.0F, this, () -> this.mode.is("Grim") && this.grimMode.is("Send C07"));

  // ---- Combat ----
   private final LabelValue groupCombat = this.group("Combat");
  // Grim Reduce：利用 Grim 自身的 attack-slow 预测（PacketPlayerAttack + PredictionEngine.addAttackSlowToPossibilities），
  // 在受击 tick 及之后若干 tick 按目标协议的挥手/攻击顺序发包（C03 之前），客户端同步执行 motion*0.6。
  // Old：修改前的原始实现（逐字恢复，用户实测互砍时黏地）。
  // Legit：减速次数与 Grim 计数完全一致（无 KB 附魔每 tick 仅 ×0.6）。
  // Stack：同 tick 叠加多次攻击（×0.6^n），超出 Grim 预测 → 是否回弹取决于服务器 Grim 版本/配置（Knockback setback 阈值）。
   private final ListValue grimStrength = new ListValue("Reduce Strength", new String[]{"Old", "Stack", "Legit"}, "Old", this, () -> this.isGrimReduce());
   private final BoolValue safeReach = new BoolValue("Safe Reach", true, this, () -> this.isGrimReduceNew());
   private final BoolValue grimJumpReset = new BoolValue("Jump Reset", true, this, () -> this.isGrimReduceNew());
   private final BoolValue invalidEntity = new BoolValue("Attack Invalid Entity", true, this, () -> this.isGrimReduce());
   private final BoolValue forceEntity = new BoolValue("Force Entity", false, this, () -> this.isGrimReduce());
   private final BoolValue withRotation = new BoolValue(
      "Force With Rotation", false, this, () -> this.isGrimReduce() && this.forceEntity.get()
   );
   private final SliderValue attackDistance = new SliderValue(
      "Attack Distance", 3.5F, 2.5F, 6.0F, 0.1F, this, () -> this.isGrimReduce()
   );
   private final SliderValue grimStackAttacks = new SliderValue(
      "Stack Attacks", 5.0F, 2.0F, 5.0F, 1.0F, this, () -> this.isGrimReduceNew() && this.grimStrength.is("Stack")
   );
   private final SliderValue grimReduceTicks = new SliderValue("Reduce Window", 8.0F, 1.0F, 15.0F, 1.0F, this, () -> this.isGrimReduceNew());
   private final SliderValue grimAttacksPerTick = new SliderValue(
      "KB Attacks Per Tick", 4.0F, 1.0F, 4.0F, 1.0F, this, () -> this.isGrimReduceNew() && this.grimStrength.is("Legit")
   );

  // ---- Timing ----
   private final LabelValue groupTiming = this.group("Timing");
   private final ListValue jumpResetMode = new ListValue(
      "Jump Reset Mode", new String[]{"Legit", "Packet", "Advanced", "Hurt Time"}, "Packet", this, () -> this.mode.is("Jump Reset")
   );
   private final BoolValue onGround = new BoolValue("On Ground", true, this, () -> this.mode.is("Jump Reset"));
   private final SliderValue jumpResetHurtTime = new SliderValue(
      "Jump Reset Hurt Time",
      9.0F,
      1.0F,
      10.0F,
      1.0F,
      this,
      () -> this.mode.is("Jump Reset") && (this.jumpResetMode.is("Hurt Time") || this.jumpResetMode.is("Advanced"))
   );
   private final SliderValue jumpResetChance = new SliderValue(
      "Jump Reset Chance",
      100.0F,
      0.0F,
      100.0F,
      1.0F,
      this,
      () -> this.mode.is("Jump Reset") && (this.jumpResetMode.is("Legit") || this.jumpResetMode.is("Advanced"))
   );
   private final SliderValue hitsUntilJump = new SliderValue(
      "Hits Until Jump", 2.0F, 1.0F, 10.0F, 1.0F, this, () -> this.mode.is("Jump Reset") && this.jumpResetMode.is("Advanced")
   );
   private final SliderValue ticksUntilJump = new SliderValue(
      "Ticks Until Jump", 2.0F, 1.0F, 20.0F, 1.0F, this, () -> this.mode.is("Jump Reset") && this.jumpResetMode.is("Advanced")
   );
   private final SliderValue reduceHurtTime = new SliderValue("Reduce Hurt Time", 9.0F, 1.0F, 10.0F, 1.0F, this, () -> this.mode.is("Reduce"));
   private final SliderValue reduceFactor = new SliderValue("Reduce Factor", 0.6F, 0.0F, 1.0F, 0.05F, this, () -> this.mode.is("Reduce"));

  // ---- Movement ----
   private final LabelValue groupMovement = this.group("Movement");
   private final SliderValue vertical = new SliderValue("Vertical", 0.0F, -1.0F, 1.0F, 0.1F, this, () -> this.mode.is("Cancel"));
   private final SliderValue horizontal = new SliderValue("Horizontal", 0.0F, -1.0F, 1.0F, 0.1F, this, () -> this.mode.is("Cancel"));
   private final SliderValue reverseTick = new SliderValue("Boost Tick", 1.0F, 1.0F, 5.0F, 1.0F, this, () -> this.mode.is("Boost"));
   private final SliderValue reverseStrength = new SliderValue("Boost Strength", 1.0F, 0.1F, 1.0F, 0.01F, this, () -> this.mode.is("Boost"));
   private final SliderValue skipTicks = new SliderValue("Skip Ticks", 1.0F, 1.0F, 20.0F, 1.0F, this, () -> this.mode.is("Skip Tick"));
   private final SliderValue skipChance = new SliderValue("Skip Chance", 100.0F, 0.0F, 100.0F, 1.0F, this, () -> this.mode.is("Skip Tick"));

  // ---- Advanced ----
   private final LabelValue groupAdvanced = this.group("Advanced");
   private final BoolValue grimRaycast = new BoolValue("Require Raycast", true, this, () -> this.isGrimReduceNew());
  // Grim 系的聊天调试统一在 Misc > Debug 的 Velocity Grim（这里不再自带设置）
   public final BoolValue onSwing = new BoolValue("On Swing", false, this, () -> this.riseModes.isAnySelected() && !this.mode.is("Heypixel"));

  // PrimeGrim 子模式（须声明在所有自有设置之后）；onSwing 对应 Prime Velocity 的同名父设置，仅 Prime 子模式可见
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimVelocity("Grim Prime", this));
      this.riseModes.add(new Grim2Velocity("Grim 2", this));
      this.riseModes.add(new GrimReduceVelocity("Grim Reduce", this));
      this.riseModes.add(new GrimTestVelocity("Grim Test", this));
      this.riseModes.add(new wtf.moonlight.module.impl.combat.velocity.AltNoXZVelocity("NoXZ (Alt)", this));
      this.riseModes.add(new wtf.moonlight.module.impl.combat.velocity.AltJumpResetVelocity("Jump Reset (Alt)", this));
  //  (CCBlueX) VelocityReversal（Vulcan）
      this.riseModes.add(new wtf.moonlight.module.impl.combat.velocity.ReversalVelocity("Reversal", this));
  // （Epsilon）Velocity Reduce / Delay
      this.riseModes.add(new wtf.moonlight.module.impl.combat.velocity.EpsReduceVelocity("Eps Reduce", this));
      this.riseModes.add(new wtf.moonlight.module.impl.combat.velocity.EpsDelayVelocity("Eps Delay", this));
  // Retro 2.7 Velocity BlocksMC
      this.riseModes.add(new wtf.moonlight.module.impl.combat.velocity.RetroVelocity("BlocksMC (Retro)", this));
      this.riseModes.add(new HeypixelVelocity("Heypixel", this));
  // Modern 1.8 Velocity AAC / FLAG
      this.riseModes.add(new wtf.moonlight.module.impl.combat.velocity.ModernAacVelocity("AAC (Modern)", this));
      this.riseModes.add(new wtf.moonlight.module.impl.combat.velocity.ModernFlagVelocity("Flag (Modern)", this));
   }
   private Entity target;
   private long lastAttackTime;
   private int idk = 0;
   private int hitsCount = 0;
   private int ticksCount = 0;
   private int skipTickCounter = 0;
   private int cancelTick = -2;
   private int cooldownTick = 0;
   private int reduceTick;
   private int reduceDamageTick;
   boolean enable;
   private boolean attacked;
   private boolean reducing;
   private boolean isFallDamage;
   public boolean shouldVelocity;
   public boolean shouldRotation;
   private boolean veloPacket = false;
   public static boolean jump = false;
   private boolean canCancel;
   private final Random random = new Random();
   public static List<Packet<PacketListener>> storedPackets = new CopyOnWriteArrayList<>();
  // ---- Grim Reduce 状态（全部在主线程读写）----
   private boolean grimPending;
   private String grimSource = "";
   private int grimTicksLeft;
   private boolean grimFirstTick;
   private boolean grimJumpPending;
   private long grimLastReduceTime;
  // ---- Grim SendC07 状态 ----
   private int sendC07HoldTicks;

   private boolean isGrimReduce() {
      return this.mode.is("Grim") && this.grimMode.is("Reduce");
   }

  /** Grim Reduce 且不是 Old：走新实现（TickEvent 攻击）。 */
   private boolean isGrimReduceNew() {
      return this.isGrimReduce() && !this.grimStrength.is("Old");
   }

   private boolean isGrimReduceOld() {
      return this.isGrimReduce() && this.grimStrength.is("Old");
   }

   private boolean isGrimSendC07() {
      return this.mode.is("Grim") && this.grimMode.is("Send C07");
   }

   private void resetGrim() {
      this.grimPending = false;
      this.grimTicksLeft = 0;
      this.grimFirstTick = false;
      this.grimJumpPending = false;
      this.cancelTick = -2;
      this.canCancel = false;
      this.cooldownTick = 0;
      this.sendC07HoldTicks = 0;
      this.reset();
   }

   private void grimDebug(String message) {
      if (Debug.on(Debug.Channel.VELOCITY) && mc.player != null) {
         DebugUtil.sendMessage("[Velocity/Grim] " + message);
      }
   }

   @Override
   public void onEnable() {
      this.ticksCount = 0;
      this.reducing = false;
      this.veloPacket = false;
      this.skipTickCounter = 0;
      this.resetGrim();
      storedPackets.clear();
      super.onEnable();
   }

   @Override
   public void onDisable() {
      this.ticksCount = 0;
      this.veloPacket = false;
      this.skipTickCounter = 0;
      this.resetGrim();
      if (this.mode.is("Jump Reset") && this.jumpResetMode.is("Legit")) {
         mc.options.keyJump.setDown(false);
         mc.options.keyUp.setDown(false);
      }

      storedPackets.clear();
      super.onDisable();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
  // 只清 Grim 自有状态，其他模式不受影响（原先 SendC07 的 cancelTick/canCancel 跨世界残留）
      this.resetGrim();

      if (this.mode.is("Jump Reset") && this.jumpResetMode.is("Legit")) {
         mc.options.keyJump.setDown(false);
         mc.options.keyUp.setDown(false);
      }
   }

   private void reset() {
      this.shouldVelocity = false;
      this.shouldRotation = false;
      this.target = null;
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      if (!this.getModule(LongJump.class).isEnabled()) {
         if (this.mode.is("Skip Tick") && this.skipTickCounter > 0) {
            this.skipTickCounter--;
         } else {
            if (this.isGrimReduceOld() && this.shouldRotation && this.target != null) {
               Vec3 vec = RotationUtil.getBestHitVec(this.target);
               RotationUtil.setRotation(RotationUtil.getRotations(vec), MovementCorrection.SILENT);
               this.shouldRotation = false;
            }

            if (this.mode.is("Reduce")) {
               if (!this.veloPacket) {
                  return;
               }

               this.reduceTick++;
               if (mc.player.hurtTime == 2) {
                  this.reduceDamageTick++;
                  if (mc.player.onGround() && this.reduceTick % 2 == 0 && this.reduceDamageTick <= 10) {
                     mc.player.jumpFromGround();
                     this.reduceTick = 0;
                  }

                  this.veloPacket = false;
               }
            }

            if (this.mode.is("Jump Reset")) {
               if (this.jumpResetMode.is("Advanced")) {
                  if (mc.player.hurtTime == 9) {
                     this.hitsCount++;
                  }

                  this.ticksCount++;
               }

               if (this.jumpResetMode.is("Legit") && mc.gui.screen() == null && Client.INSTANCE.getModuleManager().getModule(KillAura.class).target != null) {
                  if (mc.player.hurtTime == 10) {
                     this.enable = new Random().nextDouble() <= this.jumpResetChance.getValue().doubleValue();
                  }

                  if (this.enable && this.getModule(KillAura.class).isEnabled()) {
                     if (mc.player.hurtTime >= 8) {
                        mc.options.keyJump.setDown(true);
                     }

                     if (mc.player.hurtTime >= 7) {
                        mc.options.keyUp.setDown(true);
                        return;
                     }

                     if (mc.player.hurtTime >= 4) {
                        mc.options.keyJump.setDown(false);
                        mc.options.keyUp.setDown(false);
                     } else if (mc.player.hurtTime > 1) {
                        mc.options.keyUp.setDown(Keys.isPhysicallyDown(mc.options.keyUp));
                        mc.options.keyJump.setDown(Keys.isPhysicallyDown(mc.options.keyJump));
                     }
                  }
               }
            }
         }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
  // incoming packets arrive on Netty; mc.player is null while joining / switching worlds
      if (mc.player == null) {
         return;
      }
      if (!this.getModule(LongJump.class).isEnabled()) {
         if (packet instanceof ClientboundSetEntityMotionPacket velocity && velocity.id() == mc.player.getId()) {
            String var4 = this.mode.getValue();
            switch (var4) {
               case "Cancel":
                  if (this.horizontal.getValue() == 0.0F && this.vertical.getValue() == 0.0F) {
                     event.setCancelled(true);
                  } else {
                     Vec3 motion = velocity.movement();
                     event.setPacket(new ClientboundSetEntityMotionPacket(velocity.id(),
                        new Vec3(motion.x, (int)(motion.y * 8000.0 * this.vertical.getValue()) / 8000.0, motion.z)));
                  }
               case "Reduce":
                  this.veloPacket = true;
                  break;
               case "Skip Tick":
                  if (this.random.nextInt(100) < this.skipChance.getValue()) {
                     this.skipTickCounter = this.skipTicks.getValue().intValue();
                  }
                  break;
               case "Boost":
                  if (mc.player.onGround()) {
                     event.setPacket(new ClientboundSetEntityMotionPacket(velocity.id(), mc.player.getDeltaMovement()));
                  } else {
                     this.veloPacket = true;
                  }
                  break;
               case "Polar Under Block":
                  AABB axisAlignedBB = mc.player.getBoundingBox().move(0.0, 1.0, 0.0);
                  if (mc.level.getBlockCollisions(mc.player, axisAlignedBB).iterator().hasNext()) {
                     event.setCancelled(true);
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, velocity.movement().y, mc.player.getDeltaMovement().z);
                  }
                  break;
               case "Matrix Reverse":
                  if (mc.player.hurtTime > 0) {
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (-0.3), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (-0.3));
                  }
                  break;
               case "Matrix Semi":
                  if (mc.player.hurtTime > 0) {
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (0.6), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (0.6));
                  }
                  break;
               case "Legit":
                  if (mc.gui.screen() == null) {
                     mc.options.keySprint.setDown(true);
                     mc.options.keyUp.setDown(true);
                     mc.options.keyJump.setDown(true);
                     mc.options.keyDown.setDown(false);
                     this.reducing = true;
                  }
                  break;
               case "Polar":
                  if (mc.player.swinging) {
                     this.attacked = true;
                  }

                  if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY && mc.player.hurtTime > 0 && !this.attacked) {
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (0.45), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (0.45));
                     mc.player.setSprinting(false);
                  }

                  this.attacked = false;
                  break;
               case "Intave":
                  if (mc.player.swinging) {
                     this.attacked = true;
                  }

                  if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY && mc.player.hurtTime > 0 && !this.attacked) {
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (0.6), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (0.6));
                     mc.player.setSprinting(false);
                  }

                  this.attacked = false;
                  break;
               case "Jump Reset":
                  if (this.jumpResetMode.is("Packet")) {
                     this.veloPacket = true;
                  } else if (this.jumpResetMode.is("Advanced")) {
                     double velocityX = velocity.movement().x;
                     double velocityY = velocity.movement().y;
                     double velocityZ = velocity.movement().z;
                     this.isFallDamage = velocityX == 0.0 && velocityZ == 0.0 && velocityY < 0.0;
                  }
                  break;
               case "Grim":
  // Reduce：网络线程不再做任何决策/发包（原实现在这里置 shouldVelocity，没目标时标志会残留到下一次无关的 S12），
  // 改由主线程 onVelocity → onTick 处理，保证攻击包排在本 tick 的 C03 之前、交易回包之后。
                  if (this.grimMode.is("Reduce") && this.grimStrength.is("Old")) {
  // Old：原始实现，网络线程置标志
                     if (!mc.player.onClimbable() && !mc.player.isInWeb()) {
                        this.shouldVelocity = true;
                        if (this.withRotation.get()) {
                           this.shouldRotation = true;
                        }
                     }
                  } else if (this.grimMode.is("Send C07")) {
                     if (this.cancelTick == -2) {
                        this.canCancel = false;
                     } else {
                        this.canCancel = true;
                        this.cancelTick = 2;
                        this.sendC07HoldTicks = 0;
                        event.setCancelled(true);
                     }
                  }
            }
         }

         if (this.isGrimSendC07()) {
            if (this.canCancel && event.getPacket() instanceof ServerboundPongPacket) {
               event.setCancelled(true);
            }

            if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
               this.cancelTick = -2;
            }
         }

  // 调试：减击退后 1.5s 内收到 S08 回弹，大概率是预测不一致（模拟/Knockback 检测）导致的 setback
         if (this.isGrimReduce() && Debug.on(Debug.Channel.VELOCITY) && event.getPacket() instanceof ClientboundPlayerPositionPacket
            && System.currentTimeMillis() - this.grimLastReduceTime < 1500L) {
            long since = System.currentTimeMillis() - this.grimLastReduceTime;
            mc.execute(() -> this.grimDebug("§c收到 S08 回弹（距上次减击退 " + since + "ms），请检查 Grim 告警"));
         }
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (this.isGrimReduceNew()) {
         this.grimReduceTick();
      } else {
         this.grimPending = false;
         this.grimTicksLeft = 0;
         this.grimJumpPending = false;
      }

      if (!this.isGrimSendC07()) {
  // 状态机只属于 SendC07；切到其他模式时清掉，避免残留的 canCancel 继续吞 C0F / cooldownTick 继续冻结移动
         this.cancelTick = -2;
         this.canCancel = false;
         this.cooldownTick = 0;
         this.sendC07HoldTicks = 0;
         return;
      }

      if (this.cancelTick > 0 && (this.cancelTick != 1 || mc.player.onGround())) {
         this.cancelTick--;
      }

  // 原逻辑只在落地时释放，若一直不落地（击飞出边缘/水中）会无限吞 C0F → Grim 交易超时踢出。超时后放弃本次。
      if (this.canCancel && ++this.sendC07HoldTicks > this.maxHoldTicks.getValue().intValue()) {
         this.grimDebug("SendC07 等待落地超时（" + this.sendC07HoldTicks + " tick），停止吞交易包");
         this.canCancel = false;
         this.cancelTick = -1;
         this.sendC07HoldTicks = 0;
      }

      if (this.cancelTick == 0 && mc.player.onGround()) {
         double posY = mc.player.getY() == (int)mc.player.getY() ? mc.player.getY() - 1.0 : Math.floor(mc.player.getY());
         BlockPos blockPos = BlockPos.containing(mc.player.getX(), posY, mc.player.getZ());
         this.sendPacketNoEvent(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, blockPos, Direction.DOWN));
         this.cooldownTick = this.stuckTick.getValue().intValue();
         this.canCancel = false;
         this.cancelTick = -1;
         this.sendC07HoldTicks = 0;
         this.grimDebug("SendC07 发送 C07，冻结 " + this.cooldownTick + " tick");
      }

      if (this.cancelTick == -2) {
         this.cancelTick = -1;
      }
   }

   @EventTarget
   public void onMoveMath(MoveMathEvent event) {
      if (this.cooldownTick > 0 && this.isGrimSendC07()) {
         this.cooldownTick--;
         event.setCancelled(true);
         mc.player.setSprinting(false);
      }
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (this.mode.is("Reduce")) {
         if (mc.player.hurtTime == this.reduceHurtTime.getValue() && System.currentTimeMillis() - this.lastAttackTime <= 8000L) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * this.reduceFactor.getValue().floatValue(), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * this.reduceFactor.getValue().floatValue());
         }

         this.lastAttackTime = System.currentTimeMillis();
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!this.getModule(LongJump.class).isEnabled()) {
         if (this.mode.is("Boost")) {
            if (this.veloPacket) {
               this.idk++;
            }

            if (this.idk == this.reverseTick.getValue()) {
               MovementUtil.strafe(
                  MovementUtil.getSpeed() * this.reverseStrength.getValue().floatValue(),
                  RotationUtil.currentRotation != null ? RotationUtil.currentRotation[0] : MovementUtil.getDirection()
               );
               this.veloPacket = false;
               this.idk = 0;
            }
         }

         if (this.mode.is("Legit 2") && this.reducing) {
            if (mc.gui.screen() == null) {
               resetKeybindings(mc.options.keySprint, mc.options.keyUp, mc.options.keyJump, mc.options.keyDown);
            }

            this.reducing = false;
         }
      }
   }

  /**
  * Old：只发攻击/挥手包，不在客户端执行攻击。之前换成了 gameMode.attack（原版客户端攻击）：每次都会本地 ×0.6、
  * 停疾跑、重置攻击冷却，5 次连击后客户端运动和疾跑状态都和 Grim 的预测对不上（约三成减击退后被 S08 拉回），
  * KillAura 的 Attack Cooldown 也被清零、要等满一轮才能再打。
  */
   private boolean rawAttack(Entity target) {
      if (!this.canGrimAttack(target)) return false;
      AutoGapple gapple = this.getModule(AutoGapple.class);
      boolean eating = gapple.isEnabled() && gapple.eating;
      if (BlinkComponent.blinking || eating && !gapple.alwaysAttack.get()) return false;
      if (eating && target instanceof LivingEntity && !gapple.prepareDirectAttack(target)) return false;
      mc.gameMode.ensureHasSentCarriedItem();
  // Velocity owns these immediate attacks. Tagging them as Aura re-applied Aura's range/click/weapon/target
  // policy whenever Aura was enabled, disabling Old's reduction and rejecting non-living fallback targets.
      var attack = new ServerboundAttackPacket(target.getId());
      var swing = new ServerboundSwingPacket(InteractionHand.MAIN_HAND);
      boolean swingFirst = ProtocolUtil.isOlderThanOrEqual1_8();
      if (swingFirst && !PacketUtils.trySendPacket(swing, eating)) return false;
      if (!PacketUtils.trySendPacket(attack, eating)) return false;
      if (!swingFirst) PacketUtils.trySendPacket(swing, eating);
      mc.player.swing(InteractionHand.MAIN_HAND, false);
      return true;
   }

   private boolean canGrimAttack(Entity entity) {
      if (mc.player == null || mc.level == null || BlinkComponent.blinking
         || entity == null || entity == mc.player || entity.isRemoved()
         || wtf.moonlight.util.ClientVisualEntities.isVisual(entity)
         || mc.player.isSpectator() || !mc.player.isAlive()
         || entity instanceof LivingEntity living && !living.isAlive()
         || entity instanceof RemotePlayer player && Client.INSTANCE.getFriendManager().isFriend(player)
         || wtf.moonlight.module.impl.misc.IRC.blocksAttack(entity)
         || mc.player.distanceTo(entity) > this.attackDistance.getValue()) return false;
  // Vanilla servers reject attacks on arrows, dropped items and experience orbs.
      if (!(entity instanceof LivingEntity || entity instanceof Snowball || entity instanceof ThrownEgg
         || entity instanceof PrimedTnt || entity instanceof FishingHook)) return false;
      if (!wtf.moonlight.util.LegacyCombat.isLegacyServer() && mc.player.isUsingItem()) return false;
      KillAura aura = this.getModule(KillAura.class);
      return !aura.isEnabled() || aura.target == null || aura.target == entity;
   }

   @EventTarget
   public void onVelocity(VelocityEvent event) {
      if (mc.player != null) {
         if (this.mode.is("Cancel")) {
            event.setReduceAmount(this.horizontal.getValue().floatValue());
         }

  // 主线程、S12 即将 setVelocity 之前。这里只登记，真正的攻击放到下一个 TickEvent（runTick 开头，
  // 晚于本批计划任务里的交易回包、早于 clickMouse/onUpdate/C03），与 vanilla 点击攻击处在同一时序位置。
         if (this.isGrimReduceNew() && !this.isEnabled(LongJump.class)) {
            this.grimPending = true;
            this.grimSource = "S12";
         }

  // ---- Old：保留五次攻击减速；条件由 Velocity 自己检查，提交成功后才计数。 ----
         if (this.shouldVelocity && this.isGrimReduceOld()) {
            this.shouldVelocity = false;
            KillAura aura = this.getModule(KillAura.class);
            this.target = aura.isEnabled() ? aura.target : null;
            if (this.target == null) {
               this.target = this.getNearTarget();
            }

            if (!this.canGrimAttack(this.target)) {
               this.reset();
               return;
            }

  // ArmorBreaker 先按 KillAura 强制击换好武器（这 5 个 C02 拿着手里那把结算）
            if (this.isEnabled(NewArmorBreaker.class)) {
               this.getModule(NewArmorBreaker.class).beforeExternalHits(this.target);
            }
            if (!this.canGrimAttack(this.target)) return;

            if (!mc.player.wasSprinting) {
               PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
               mc.player.setSprinting(true);
            }

            int sent = 0;
            for (int i = 0; i < 5; i++) {
               if (this.rawAttack(this.target)) sent++;
            }

            if (sent > 0) event.setReduceAmount(Math.pow(0.6, sent));
            if (!mc.player.wasSprinting) {
               PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
            }

            this.grimLastReduceTime = System.currentTimeMillis();
            this.grimDebug("[Old] 目标=" + this.target.getName().getString() + " 攻击x" + sent + " ×" + Math.pow(0.6, sent));
         }
      }
   }

   private Entity getNearTarget() {
      Entity target = null;
      KillAura aura = this.getModule(KillAura.class);
      LivingEntity clientTarget = aura.isEnabled() ? aura.target : null;
      if (clientTarget != null && !wtf.moonlight.util.ClientVisualEntities.isVisual(clientTarget)) {
         return clientTarget;
      } else {
         for (Entity entity : mc.level.entitiesForRendering()) {
            if (!entity.equals(mc.player) && !entity.isRemoved() && !wtf.moonlight.util.ClientVisualEntities.isVisual(entity)) {
               if (this.forceEntity.get() && entity instanceof RemotePlayer) {
                  target = entity;
               }

               if (this.invalidEntity.get()) {
                  if (entity instanceof AbstractArrow entityArrow && entityArrow.getDeltaMovement().lengthSqr() > 0.0) {
                     target = entityArrow;
                  }

                  if (entity instanceof Snowball) {
                     target = entity;
                  }

                  if (entity instanceof ThrownEgg) {
                     target = entity;
                  }

                  if (entity instanceof PrimedTnt) {
                     target = entity;
                  }

                  if (entity instanceof FishingHook) {
                     target = entity;
                  }
               }
            }
         }

         return target;
      }
   }

   @EventTarget
   public void onExplosionVelocity(ExplosionVelocityEvent event) {
      if (this.isGrimReduceNew() && !this.isEnabled(LongJump.class)
         && event.getMotionX() * event.getMotionX() + event.getMotionZ() * event.getMotionZ() > 1.0E-4) {
         this.grimPending = true;
         this.grimSource = "S27";
      }
   }

  /*
  * Grim Reduce 机制依据（GrimAC master，2026-10）：
  * - PacketPlayerAttack.onAttack：目标为玩家/非生物实体/画时，若 player.lastSprinting（上一个 C03 结算后的冲刺状态）
  *  或手持击退附魔，则 min/maxAttackSlow++；无击退附魔时钳为 1（同 tick 只能被减速一次）。对 1.8 客户端攻击普通生物不计入。
  * - PredictionEngine.addAttackSlowToPossibilities：min>0 时对本 tick 起始速度（含刚到的击退）强制乘 0.6（最多 5 次）。
  *  因此客户端必须恰好乘 0.6^n，多乘（原实现固定 0.6^5）或少乘都会产生 offset → Knockback/Simulation 告警 + 回弹。
  * - PacketOrderB：1.8 每个 C02 前必须紧跟一个 C0A；PacketOrderF / BadPacketsX：同 tick 冲刺包后攻击 / 两个冲刺包 → 取消或回弹，
  *  所以不能临时补发 START/STOP_SPRINTING（原实现的主要失效原因）。
  * - Post：C03 之后、下一个交易回包之前发的攻击包会被标记，所以攻击必须在 C03 之前发。
  * - Reach/Hitboxes：生存 3.0 格（+0.1 1.8 碰撞边），1.8 用下一个 C03 的视角做射线；非生物实体不查 Reach。
  * - vanilla 服务端攻击 AbstractArrow/ItemEntity/ExperienceOrb 直接踢出（NetHandlerPlayServer.processUseEntity）。
  */
   private void grimReduceTick() {
      if (this.grimPending) {
         this.grimPending = false;
         double horizontal = Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z);
         if (horizontal < 0.1) {
  // 摔落/火焰等无水平分量的 S12 不处理
            this.grimTicksLeft = 0;
            return;
         }

         this.grimTicksLeft = this.grimReduceTicks.getValue().intValue();
         this.grimFirstTick = true;
         this.grimJumpPending = this.grimJumpReset.get();
         this.grimDebug(this.grimSource + " 击退 h=" + String.format("%.3f", horizontal) + "，窗口 " + this.grimTicksLeft + " tick");
      }

      if (this.grimTicksLeft <= 0) {
         return;
      }

      this.grimTicksLeft--;
      boolean first = this.grimFirstTick;
      this.grimFirstTick = false;
      if (Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z) < 0.03) {
         this.grimTicksLeft = 0;
         return;
      }

      String blocked = this.grimBlockReason();
      if (blocked != null) {
         if (first) {
            this.grimDebug("跳过：" + blocked);
         }

         return;
      }

  // 与 Grim 相同的判定输入：1.8 击退等级取手持物品附魔（EnchantmentHelper 同源），冲刺取服务器已知状态
      int kbLevel = wtf.moonlight.util.player.InventoryUtil.enchantLevel(mc.player.getMainHandItem(), net.minecraft.world.item.enchantment.Enchantments.KNOCKBACK);
      boolean serverSprinting = mc.player.wasSprinting;
      boolean stack = this.grimStrength.is("Stack");
      if (!stack && !serverSprinting && kbLevel <= 0) {
         if (first) {
            this.grimDebug("跳过：服务器端未冲刺且无击退附魔，Grim 不会预测 attack-slow");
         }

         return;
      }

      Entity target = this.findGrimTarget(first);
      if (target == null) {
         if (first) {
            this.grimDebug("跳过：范围内没有可用目标");
         }

         return;
      }

      if (!this.canGrimAttack(target)) return;

  // 有击退附魔：每次攻击都减速（Grim 上限 5，给 KillAura 同 tick 的攻击留 1 次）；否则同 tick 只有第一次生效，只打 1 次
  // Stack：受击首 tick 一次打满 n 下（×0.6^n，n=5 时剩 7.8%），后续 tick 每 tick 1 下把残余速度继续压低
      int attacks = stack
         ? (first ? this.grimStackAttacks.getValue().intValue() : 1)
         : (kbLevel > 0 ? this.grimAttacksPerTick.getValue().intValue() : 1);
      double beforeX = mc.player.getDeltaMovement().x;
      double beforeZ = mc.player.getDeltaMovement().z;
      int slows = 0;
  // 通知 InvManager 本 tick 发生了攻击（暂停整理），避免同 tick 的点击/切槽触发 PacketOrderE/G。
  // 不广播 AttackEvent：TargetESP 等监听者会把目标强转为 LivingEntity，非生物目标会崩溃。
  // ArmorBreaker 先按 KillAura 强制击换好武器（换手 C0E 要在 InvManager 暂停整理之前、C02 之前）
      if (this.isEnabled(NewArmorBreaker.class)) {
         this.getModule(NewArmorBreaker.class).beforeExternalHits(target);
      }
      if (!this.canGrimAttack(target)) return;

      InvManager invManager = this.getModule(InvManager.class);
      if (invManager != null) {
         invManager.onAttack(new AttackEvent(target));
      }

      for (int i = 0; i < attacks; i++) {
         if (!this.rawAttack(target)) break;
  // 与 Grim 的 min/maxAttackSlow 一一对应：KB>0 每次都减；否则仅当（上一 C03 的）冲刺状态为真时第一次减
         if (stack || kbLevel > 0 || i == 0) {
            Vec3 motion = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(motion.x * 0.6, motion.y, motion.z * 0.6);
            slows++;
         }
      }

  // vanilla 攻击后客户端 setSprinting(false)；若冲刺键仍按着，本 tick onLivingUpdate 会恢复冲刺，不产生额外冲刺包
      if (slows > 0) mc.player.setSprinting(false);
      this.grimLastReduceTime = System.currentTimeMillis();
      this.grimDebug(
         (stack ? "[Stack] " : "[Legit] ")
            + (first ? "首 tick" : "续 tick")
            + " 目标=" + target.getName()
            + " KB=" + kbLevel
            + " sprint=" + serverSprinting
            + (mc.player.isBlocking() || this.isEnabled(KillAura.class) && this.getModule(KillAura.class).isBlocking ? " 格挡中" : "")
            + " 攻击x" + attacks
            + " slow=0.6^" + slows
            + " h " + String.format("%.3f", Math.hypot(beforeX, beforeZ))
            + "→" + String.format("%.3f", Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z))
      );
   }

  /** 与其他模块冲突或 vanilla 不可能攻击的状态；返回 null 表示可以攻击。 */
   private String grimBlockReason() {
      if (mc.gui.screen() instanceof AbstractContainerScreen) {
         return "打开了容器界面";
      } else if (mc.player.isUsingItem() && !mc.player.isBlocking()) {
  // 剑格挡（含 KillAura AutoBlock）不跳过；只跳过吃喝/拉弓等
         return "正在使用物品";
      } else if (this.isEnabled(AutoGapple.class) && this.getModule(AutoGapple.class).eating) {
         return "AutoGapple 进食中";
      } else if (BlinkComponent.blinking) {
         return "Blink 缓存包中";
      } else if (this.isEnabled(Scaffold.class)) {
         return "Scaffold 开启（MultiActionsF / 旋转冲突）";
      } else if (Clutch.isWorking()) {
         return "Clutch 工作中";
      } else if (this.isEnabled(InvManager.class) && this.getModule(InvManager.class).isOpen()) {
         return "InvManager 背包操作中";
      } else if (mc.gameMode.getIsHittingBlock()) {
         return "正在挖方块（PacketOrderI / MultiActionsF）";
      } else if (mc.player.onClimbable() || mc.player.isInWeb()) {
         return "梯子/蜘蛛网";
      } else {
         return mc.player.isPassenger() ? "骑乘中" : null;
      }
   }

   private Entity findGrimTarget(boolean first) {
      KillAura aura = this.getModule(KillAura.class);
      LivingEntity auraTarget = aura != null && aura.isEnabled() ? aura.target : null;
      if (auraTarget != null) {
  // KillAura 本 tick 很可能也攻击它；打别的实体会触发 MultiInteractA（同 tick 交互不同实体）。
  // 1.8 攻击普通生物 Grim 不计 attack-slow（vanilla 客户端 attackEntityFrom 返回 false），此时直接放弃。
         return auraTarget instanceof RemotePlayer && this.isValidGrimTarget(auraTarget, first) ? auraTarget : null;
      }

      Entity best = null;
      double bestDist = Double.MAX_VALUE;

      for (Entity entity : mc.level.entitiesForRendering()) {
         if (entity == mc.player || entity.isRemoved()) {
            continue;
         }

         boolean candidate = this.forceEntity.get()
               && entity instanceof RemotePlayer player
               && !Client.INSTANCE.getFriendManager().isFriend(player)
  // 不含箭：vanilla 服务端攻击箭/物品/经验球会直接踢出
            || this.invalidEntity.get() && (entity instanceof Snowball || entity instanceof ThrownEgg || entity instanceof PrimedTnt || entity instanceof FishingHook);
         if (candidate && this.isValidGrimTarget(entity, first)) {
            double dist = mc.player.distanceToSqr(entity);
            if (dist < bestDist) {
               bestDist = dist;
               best = entity;
            }
         }
      }

      return best;
   }

   private boolean isValidGrimTarget(Entity entity, boolean first) {
      if (wtf.moonlight.util.ClientVisualEntities.isVisual(entity)
         || entity.isRemoved() || entity instanceof LivingEntity living && living.getHealth() <= 0.0F) {
         return false;
      }

      double maxReach = this.safeReach.get() ? Math.min(this.attackDistance.getValue(), 3.0) : this.attackDistance.getValue();
      Vec3 eyes = mc.player.getEyePosition(1.0F);
      float border = entity.getPickRadius();
      AABB box = entity.getBoundingBox().inflate(border, border, border);
      if (!(entity instanceof LivingEntity)) {
  // 非生物实体 Grim 不查 Reach/Hitboxes；按 vanilla 服务端（距离² < 36，看不见时 < 9）保守处理
         return mc.player.hasLineOfSight(entity) && mc.player.distanceTo(entity) <= maxReach;
      }

      double dx = Mth.clamp(eyes.x, box.minX, box.maxX) - eyes.x;
      double dy = Mth.clamp(eyes.y, box.minY, box.maxY) - eyes.y;
      double dz = Mth.clamp(eyes.z, box.minZ, box.maxZ) - eyes.z;
      if (Math.sqrt(dx * dx + dy * dy + dz * dz) > maxReach) {
         return false;
      }

      if (!this.grimRaycast.get()) {
         return true;
      }

      float[] rotation = RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      if (this.rayHits(eyes, rotation, box, maxReach)) {
         return true;
      }

  // 仅在 KillAura 没有接管旋转、且是受击首 tick 时强制转头；下一个 C03 带上该视角，Grim 1.8 的延迟射线检测用的正是它
      if (first && this.withRotation.get() && this.forceEntity.get() && RotationUtil.currentRotation == null) {
         float[] aim = RotationUtil.getRotations(RotationUtil.getBestHitVec(entity));
         if (this.rayHits(eyes, aim, box, maxReach)) {
            RotationUtil.setRotation(aim, MovementCorrection.SILENT, 2);
            return true;
         }
      }

      return false;
   }

   private boolean rayHits(Vec3 eyes, float[] rotation, AABB box, double reach) {
      if (box.contains(eyes)) {
         return true;
      }

      Vec3 look = mc.player.getLookCustom(rotation[0], rotation[1]);
      Vec3 end = eyes.add(look.x * reach, look.y * reach, look.z * reach);
      java.util.Optional<Vec3> hit = box.clip(eyes, end);
      if (hit.isEmpty()) {
         return false;
      }

  // vanilla 鼠标射线会先命中方块；方块在实体前面时人类打不到，跳过
      HitResult block = mc.level.clip(new net.minecraft.world.level.ClipContext(
         eyes, end, net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.ANY, mc.player
      ));
      return block.getType() != HitResult.Type.BLOCK || block.getLocation().distanceTo(eyes) >= hit.get().distanceTo(eyes);
   }

   private Entity getNearPlayer() {
      Entity minEntity = null;
      double minDistance = 5.0;

      for (Entity entity : mc.level.entitiesForRendering()) {
         if (entity instanceof LocalPlayer) {
            double distance = mc.player.distanceTo(entity);
            if (distance < minDistance) {
               minDistance = distance;
               minEntity = entity;
            }
         }
      }

      return minEntity;
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (!this.getModule(LongJump.class).isEnabled()) {
         if (this.mode.is("Jump Reset")) {
            boolean shouldJump = false;
            if (this.onGround.get() && !mc.player.onGround()) {
               return;
            }

            if (this.jumpResetMode.is("Packet") && this.veloPacket) {
               shouldJump = true;
            } else if (this.jumpResetMode.is("Hurt Time") && mc.player.hurtTime >= this.jumpResetHurtTime.getValue()) {
               shouldJump = true;
            } else if (this.jumpResetMode.is("Advanced")) {
               if (this.random.nextInt(100) > this.jumpResetChance.getValue()) {
                  return;
               }

               boolean hitsCondition = this.hitsCount >= this.hitsUntilJump.getValue();
               boolean ticksCondition = this.ticksCount >= this.ticksUntilJump.getValue();
               shouldJump = mc.player.hurtTime == 9 && mc.player.isSprinting() && !this.isFallDamage && (hitsCondition || ticksCondition);
            }

            if (shouldJump && mc.player.onGround() && !mc.options.keyJump.isDown() && !this.checks()) {
               mc.player.jumpFromGround();
               this.veloPacket = false;
               this.hitsCount = 0;
               this.ticksCount = 0;
            }
         }
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.cooldownTick > 0 && this.isGrimSendC07()) {
         event.setJumping(false);
      }

  // Grim Jump Reset：受击 tick 的 onLivingUpdate 里起跳（vanilla 合法输入，Grim 把跳跃作为击退之后的候选向量预测，无专门检测）。
  // 仅在冲刺前进时有意义：疾跑跳会朝视角方向 +0.2，抵消部分水平击退。
      if (this.grimJumpPending) {
         this.grimJumpPending = false;
         if (this.isGrimReduceNew()
            && this.grimJumpReset.get()
            && mc.player.onGround()
            && mc.gui.screen() == null
            && event.getForward() > 0.0F
            && !event.isSneaking()
            && !event.isJumping()
            && !mc.player.onClimbable()
            && !this.checks()
            && !this.isEnabled(Scaffold.class)
            && !this.isEnabled(LongJump.class)
            && !Clutch.isWorking()) {
            event.setJumping(true);
            this.grimDebug("Jump Reset");
         }
      }

      if (!this.getModule(LongJump.class).isEnabled()) {
         if (this.mode.is("Legit") && this.getModule(KillAura.class).target != null && mc.player.hurtTime > 0) {
            ArrayList<Vec3> vec3s = new ArrayList<>();
            HashMap<Vec3, Integer> map = new HashMap<>();
            Vec3 playerPos = new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ());
            Vec3 onlyForward = PlayerUtil.getPredictedPos(1.0F, 0.0F).add(playerPos);
            Vec3 strafeLeft = PlayerUtil.getPredictedPos(1.0F, 1.0F).add(playerPos);
            Vec3 strafeRight = PlayerUtil.getPredictedPos(1.0F, -1.0F).add(playerPos);
            map.put(onlyForward, 0);
            map.put(strafeLeft, 1);
            map.put(strafeRight, -1);
            vec3s.add(onlyForward);
            vec3s.add(strafeLeft);
            vec3s.add(strafeRight);
            Vec3 targetVec = new Vec3(
               this.getModule(KillAura.class).target.getX(), this.getModule(KillAura.class).target.getY(), this.getModule(KillAura.class).target.getZ()
            );
            vec3s.sort(Comparator.comparingDouble(v -> Math.hypot(targetVec.x - v.x, targetVec.z - v.z)));
            if (!mc.player.input.keyPresses.shift()) {
               System.out.println(map.get(vec3s.get(0)));
               mc.player.input.moveVector = new net.minecraft.world.phys.Vec2(map.get(vec3s.get(0)).floatValue(), mc.player.input.getMoveVector().y);
            }
         }
      }
   }

   private boolean checks() {
      return mc.player.isInWeb() || mc.player.isInLava() || mc.player.isOnFire() || mc.player.isInWater();
   }

   public static boolean isPressed(KeyMapping key) {
      return Keyboard.isKeyDown(Keys.code(key));
   }

   public static void resetKeybinding(KeyMapping key) {
      if (mc.gui.screen() != null) {
         key.setDown(false);
      } else {
         key.setDown(isPressed(key));
      }
   }

   public static void resetKeybindings(KeyMapping... keys) {
      for (KeyMapping key : keys) {
         resetKeybinding(key);
      }
   }
}
