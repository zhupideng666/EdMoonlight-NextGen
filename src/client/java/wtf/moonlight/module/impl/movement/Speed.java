// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import com.cubk.EventTarget;
import java.util.Objects;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PostStrafeEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.speed.Grim2Speed;
import wtf.moonlight.module.impl.movement.speed.GrimSpeed;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.impl.combat.AutoGapple;
import wtf.moonlight.module.impl.combat.Critical;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "Speed",
   category = Categor.Movement,
   key = 47
)
public class Speed extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
  /**
  * 所有加速实现共用一个下拉框：Watchdog 的三种子模式直接展开成独立条目，
  * 不再有单独的 Watchdog Mode 选择器。
  */
   public final ListValue mode = new ListValue(
      "Mode",
      new String[]{
         "Vanilla",
         "Watchdog Fast",
         "Watchdog Glide",
         "Watchdog Ground Test",
         "Entity Collide",
         "BlocksMC",
         "Intave",
         "NCP",
         "Miniblox",
         "Grim",
         "Grim 2",
         "Grim Hop",
         "Grim Hop (Legacy)",
         "Vulcan",
         "NCP (Legacy)",
         "Vulcan 2.8.6",
         "Vulcan 2.8.8",
         "Vulcan Ground 2.8.6",
         "Retro"
      },
      "Watchdog Fast",
      this
   );
   public final BoolValue noBob = new BoolValue("No Bob", true, this);
   private final BoolValue forceStop = new BoolValue("Force Stop", true, this);

  // ---- Timing ----
   private final LabelValue groupTiming = this.group("Timing");
   private final BoolValue fastFall = new BoolValue("Fast Fall", true, this, () -> this.watchdog() && this.watchdogFast());
   private final BoolValue hurtTimeCheck = new BoolValue(
      "Hurt Time Check", false, this, () -> this.watchdog() && (this.watchdogFast() || this.fastFall.canDisplay() && this.fastFall.get())
   );
   private final BoolValue disableWhileScaffold = new BoolValue("Disable While Scaffold", true, this, () -> this.watchdog() && this.watchdogFast());
   private final BoolValue frictionOverride = new BoolValue("Friction Override", true, this, () -> this.watchdog() && this.watchdogFast());
   private final BoolValue extraStrafe = new BoolValue("Extra Strafe", true, this, () -> this.watchdog() && this.watchdogFast());
   private final ListValue wdFastFallMode = new ListValue(
      "Fast Fall Mode",
      new String[]{"7 Tick", "8 Tick Strafe", "8 Tick Fast", "9 Tick"},
      "7 Tick",
      this,
      () -> this.watchdog() && this.fastFall.canDisplay() && this.fastFall.get()
   );

  // ---- Modes ----
   private final LabelValue groupModes = this.group("Modes");
   private final BoolValue pullDown = new BoolValue("Pull Down", true, this, () -> Objects.equals(this.mode.getValue(), "NCP"));
   private final SliderValue onTick = new SliderValue(
      "On Tick", 5.0F, 1.0F, 10.0F, 1.0F, this, () -> Objects.equals(this.mode.getValue(), "NCP") && this.pullDown.get()
   );
   private final BoolValue onHurt = new BoolValue("On Hurt", true, this, () -> Objects.equals(this.mode.getValue(), "NCP") && this.pullDown.get());
   private final BoolValue airBoost = new BoolValue("Air Boost", true, this, () -> Objects.equals(this.mode.getValue(), "NCP"));
   private final BoolValue damageBoost = new BoolValue("Damage Boost", false, this, () -> Objects.equals(this.mode.getValue(), "NCP"));
   private final BoolValue expand = new BoolValue("More Expand", false, this, () -> Objects.equals(this.mode.getValue(), "Entity Collide"));
   private final BoolValue ignoreDamage = new BoolValue("Ignore Damage", true, this, () -> Objects.equals(this.mode.getValue(), "Entity Collide"));
   private final SliderValue mTicks = new SliderValue("Ticks", 5.0F, 1.0F, 6.0F, 1.0F, this, () -> Objects.equals(this.mode.getValue(), "Miniblox"));
   private final BoolValue vanillaPullDown = new BoolValue("Pull Down", true, this, () -> this.mode.is("Vanilla"));
   private final SliderValue vanilla = new SliderValue("Vanilla Speed", 0.5F, 0.05F, 2.0F, 0.05F, this, () -> Objects.equals(this.mode.getValue(), "Vanilla"));
   private final SliderValue vanillaPullDownAmount = new SliderValue(
      "Vanilla Pull Down", 0.5F, 0.05F, 2.0F, 0.05F, this, () -> Objects.equals(this.mode.getValue(), "Vanilla") && this.vanillaPullDown.get()
   );

  // ---- Advanced ----
   private final LabelValue groupAdvanced = this.group("Advanced");
   private final BoolValue lagBackCheck = new BoolValue("Lag Back Check", true, this);
   private final BoolValue liquidCheck = new BoolValue("Liquid Check", true, this);
   private final BoolValue guiCheck = new BoolValue("Gui Check", true, this);

  // PrimeGrim 子模式（须声明在所有自有设置之后）
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimSpeed("Grim", this));
      this.riseModes.add(new Grim2Speed("Grim 2", this));
  // Moonlight 1.8 Speed 的 GrimHop：旧版 Grim 的空位置包 + 击退加成（old grim 绕过）
      this.riseModes.add(new wtf.moonlight.module.impl.movement.speed.OldGrimSpeed("Grim Hop", this));
  // Moonlight 1.8.9 Speed 的 GrimHop 原样移植：每 tick 多发空 C03 + 击退加成
      this.riseModes.add(new wtf.moonlight.module.impl.movement.speed.GrimHopSpeed("Grim Hop (Legacy)", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.speed.VulcanSpeed("Vulcan", this));
  // Legacy Client Speed NCP 类型（10 个子模式）
      this.riseModes.add(new wtf.moonlight.module.impl.movement.speed.LegacyNCPSpeed("NCP (Legacy)", this));
  //  (CCBlueX) Vulcan 模式
      this.riseModes.add(new wtf.moonlight.module.impl.movement.speed.Vulcan286Speed("Vulcan 2.8.6", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.speed.Vulcan288Speed("Vulcan 2.8.8", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.speed.VulcanGround286Speed("Vulcan Ground 2.8.6", this));
  // Retro 2.7 Speed 低跳 + GroundSpeed
      this.riseModes.add(new wtf.moonlight.module.impl.movement.speed.RetroSpeed("Retro", this));
   }
   private boolean disable;
   private boolean disable3;
   private int boostTicks;
   private boolean recentlyCollided;
   private boolean slab;
   private boolean stopVelocity;
   public boolean couldStrafe;
   private double speed;
   private int ticksSinceTeleport;
   private boolean valued;

   @Override
   public void onEnable() {
      if (this.watchdog()) {
         if (this.watchdogGlide()) {
            this.speed = 0.28;
         }

         this.slab = false;
         this.disable3 = false;
         if (mc.player.ed().offGroundTicks > 2) {
            this.disable = true;
         }

         this.valued = false;
      }
   }

   @Override
   public void onDisable() {
      this.disable = false;
      this.couldStrafe = false;
  // Prime Speed.onDisable 会重置 timer；仅对 Prime 子模式重置
      if (this.riseModes.isAnySelected()) {
         GameTimer.setSpeed(1.0F);
      }

  // Prime 的 "Stop on Disable" 默认关闭；关模块瞬间清零水平速度会被 Grim Simulation 判定，Prime 子模式下不执行
      if (this.forceStop.get() && !this.riseModes.isAnySelected()) {
         MovementUtil.stopXZ();
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.scaffoldOwnsMotion()) {
         return;
      }
      this.setTag(this.mode.getValue());
      this.ticksSinceTeleport++;
      if ((!this.liquidCheck.get() || !mc.player.isInWater() && !mc.player.isInLava())
         && (!this.guiCheck.get() || !(mc.gui.screen() instanceof AbstractContainerScreen))
         && (!this.isEnabled(Scaffold.class) || !this.getModule(Scaffold.class).towerMoveNoSpeed.get() || !this.getModule(Scaffold.class).towerMoving())) {
         if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.SPEED)) {
            DebugUtil.sendMessage(mc.player.ed().offGroundTicks + "Tick");
         }

         String var2 = this.mode.getValue();
         switch (var2) {
            case "Miniblox":
               if (mc.player.onGround() && MovementUtil.isMoving()) {
                  mc.player.jumpFromGround();
               }

               switch (mc.player.ed().offGroundTicks) {
                  case 1:
                     switch (this.mTicks.getValue().intValue()) {
                        case 1:
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.76), mc.player.getDeltaMovement().z);
                           return;
                        case 2:
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.52), mc.player.getDeltaMovement().z);
                           return;
                        case 3:
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.452335182447), mc.player.getDeltaMovement().z);
                           return;
                        case 4:
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.322335182447), mc.player.getDeltaMovement().z);
                           return;
                        case 5:
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.232335182447), mc.player.getDeltaMovement().z);
                           return;
                        case 6:
                           mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.162335182447), mc.player.getDeltaMovement().z);
                           return;
                        default:
                           return;
                     }
                  case 3:
                     mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.1523351824467155), mc.player.getDeltaMovement().z);
                     return;
                  default:
                     return;
               }
            case "NCP":
               if (mc.player.ed().offGroundTicks == this.onTick.getValue() && this.pullDown.get()) {
                  MovementUtil.strafe();
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.1523351824467155), mc.player.getDeltaMovement().z);
               }

               if (this.onHurt.get() && mc.player.hurtTime >= 5 && mc.player.getDeltaMovement().y >= 0.0) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.1), mc.player.getDeltaMovement().z);
               }

               if (this.airBoost.get() && MovementUtil.isMoving()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (1.00718), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (1.00718));
               }

               if (this.damageBoost.get() && mc.player.hurtTime > 0) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (1.018 - Math.random() / 100.0), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (1.018 - Math.random() / 100.0));
               }
               break;
            case "Vanilla":
               MovementUtil.strafe(1.0F * this.vanilla.getValue());
               this.couldStrafe = true;
               if (this.vanillaPullDown.get()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -this.vanillaPullDownAmount.getValue(), mc.player.getDeltaMovement().z);
               }
               break;
            case "Intave":
               if (mc.player.onGround() && MovementUtil.isMoving()) {
                  mc.player.jumpFromGround();
               }

               if (mc.player.getDeltaMovement().y > 0.03 && mc.player.isSprinting()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (1.003), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (1.003));
               }
               break;
            case "Entity Collide":
               this.couldStrafe = false;
               if (mc.player.hurtTime <= 1) {
                  this.stopVelocity = false;
               }

               if (this.stopVelocity && !this.ignoreDamage.get()) {
                  return;
               }

               if (!MovementUtil.isMoving()) {
                  return;
               }

               if (this.isEnabled(AutoGapple.class)) {
                  return;
               }

               if (Critical.stuckWorking) {
                  return;
               }

               int collisions = 0;
               AABB box = this.expand.get()
                  ? mc.player.getBoundingBox().inflate(1.0, 1.0, 1.0)
                  : mc.player.getBoundingBox().inflate(0.8, 0.8, 0.8);

               for (Entity entity : mc.level.entitiesForRendering()) {
                  AABB entityBox = entity.getBoundingBox();
                  if (this.canCauseSpeed(entity) && box.intersects(entityBox)) {
                     collisions++;
                  }
               }

               double yaw = Math.toRadians(RotationUtil.shouldRotate() ? RotationUtil.currentRotation[0] : mc.player.yRot);
               double boost = 0.078 * collisions;
               mc.player.push(-Math.sin(yaw) * boost, 0.0, Math.cos(yaw) * boost);
               break;
            case "Watchdog Fast":
                case "Watchdog Glide":
                case "Watchdog Ground Test":
               if (this.watchdogFast() && mc.player.onGround() && MovementUtil.isMoving()) {
                  mc.player.jumpFromGround();
                  if (!this.isEnabled(Scaffold.class)) {
                     MovementUtil.strafe(0.47 + MovementUtil.getSpeedEffect() * 0.042);
                  }

                  this.couldStrafe = true;
               }
         }
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (this.scaffoldOwnsMotion()) {
         return;
      }
      if ((!this.liquidCheck.get() || !mc.player.isInWater() && !mc.player.isInLava())
         && (!this.guiCheck.get() || !(mc.gui.screen() instanceof AbstractContainerScreen))) {
         if (!this.isEnabled(Scaffold.class) || !this.getModule(Scaffold.class).towering() && !this.getModule(Scaffold.class).towerMoving()) {
            String var2 = this.mode.getValue();
            switch (var2) {
               case "Miniblox":
                  if (MovementUtil.isMoving()) {
                     if (mc.player.onGround()) {
                        switch (this.mTicks.getValue().intValue()) {
                           case 1:
                              MovementUtil.strafe(0.07);
                              break;
                           case 2:
                              MovementUtil.strafe(0.08);
                              break;
                           case 3:
                              MovementUtil.strafe(0.09);
                              break;
                           case 4:
                              MovementUtil.strafe(0.1);
                              break;
                           case 5:
                              MovementUtil.strafe(0.115);
                              break;
                           case 6:
                              MovementUtil.strafe(0.13);
                        }
                     } else {
                        MovementUtil.strafe(0.35F);
                     }
                  }
                  break;
               case "NCP":
                  if (MovementUtil.isMoving()) {
                     this.couldStrafe = true;
                     MovementUtil.strafe();
                     if (mc.player.onGround()) {
                        mc.player.jumpFromGround();
                        MovementUtil.strafe(0.48 + MovementUtil.getSpeedEffect() * 0.07);
                     }
                  }
                  break;
               case "Vanilla":
                  if (MovementUtil.isMoving()) {
                     this.couldStrafe = true;
                     MovementUtil.strafe();
                     if (mc.player.onGround()) {
                        mc.player.jumpFromGround();
                     }
                  }
                  break;
               case "Watchdog Fast":
                case "Watchdog Glide":
                case "Watchdog Ground Test":
                  if (event.isPre()) {
                     if (this.fastFall.get()) {
                        if (mc.player.horizontalCollision || this.ticksSinceTeleport < 2) {
                           this.recentlyCollided = true;
                           this.boostTicks = mc.player.tickCount + 9;
                        }

                        if (!mc.player.horizontalCollision && mc.player.tickCount > this.boostTicks) {
                           this.recentlyCollided = false;
                        }

                        if (mc.player.onGround()) {
                           this.disable3 = false;
                        }

                        if (PlayerUtil.blockRelativeToPlayer(0.0, mc.player.getDeltaMovement().y, 0.0) != Blocks.AIR) {
                           this.disable = false;
                        }

                        if (mc.player.verticalCollision && !mc.player.onGround() && PlayerUtil.isBlockOver(2.0)) {
                           this.disable = true;
                        }

                        double posY = event.getY();
                        if (Math.abs(posY - Math.round(posY)) > 0.03 && mc.player.onGround()) {
                           this.slab = true;
                        } else if (mc.player.onGround()) {
                           this.slab = false;
                        }
                     }

                     if (this.fastFall.canDisplay() && this.fastFall.get()) {
                        if (mc.player.isInWater()
                           || mc.player.isInWeb()
                           || mc.player.isInLava()
                           || this.hurtTimeCheck.get() && mc.player.hurtTime > 0) {
                           this.disable = true;
                           return;
                        }

                        if (PlayerUtil.blockRelativeToPlayer(0.0, mc.player.getDeltaMovement().y, 0.0) != Blocks.AIR) {
                           this.disable = false;
                        }

                        if (mc.player.verticalCollision && !mc.player.onGround() && PlayerUtil.isBlockOver(2.0)) {
                           this.disable = true;
                        }
                     }

                     if (this.watchdogGroundTest() && this.valued && mc.player.onGround()) {
                        event.setY(event.getY() + 1.0E-13F);
                        mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (1.14 - MovementUtil.getSpeedEffect() * 0.01), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                        mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (1.14 - MovementUtil.getSpeedEffect() * 0.01));
                        MovementUtil.strafe();
                        this.couldStrafe = true;
                     }
                  }
            }
         }
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (this.scaffoldOwnsMotion()) {
         return;
      }
      if ((!this.liquidCheck.get() || !mc.player.isInWater() && !mc.player.isInLava())
         && (!this.guiCheck.get() || !(mc.gui.screen() instanceof AbstractContainerScreen))) {
         if (!this.watchdogFast()
            || !mc.player.isInWater() && !mc.player.isInWeb() && !mc.player.isInLava()) {
            if (this.watchdog()) {
               String var2 = this.watchdogGlide() ? "Glide" : this.watchdogFast() ? "Fast" : "Ground Test";
               switch (var2) {
                  case "Glide":
                     if (MovementUtil.isMoving() && mc.player.onGround()) {
                        MovementUtil.strafe(MovementUtil.getAllowedHorizontalDistance());
                        mc.player.jumpFromGround();
                     }

                     if (mc.player.onGround()) {
                        this.speed = 1.0;
                     }

                     int[] allowedAirTicks = new int[]{10, 11, 13, 14, 16, 17, 19, 20, 22, 23, 25, 26, 28, 29};
                     if (!(mc.level.getBlockState(mc.player.blockPosition().add(0.0, -0.25, 0.0)).getBlock() instanceof AirBlock)) {
                        for (int allowedAirTick : allowedAirTicks) {
                           if (mc.player.ed().offGroundTicks == allowedAirTick && allowedAirTick <= 11) {
                              mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
                              MovementUtil.strafe(MovementUtil.getAllowedHorizontalDistance() * this.speed);
                              this.couldStrafe = true;
                              this.speed *= 0.98F;
                           }
                        }
                     }
                     break;
                  case "Fast":
                     if (!this.disable
                        && this.fastFall.get()
                        && (this.disableWhileScaffold.get() && !this.isEnabled(Scaffold.class) || !this.disableWhileScaffold.get())) {
                        String speed2 = this.wdFastFallMode.getValue();
                        label146:
                        switch (speed2) {
                           case "7 Tick":
                           case "8 Tick Strafe":
                              switch (mc.player.ed().offGroundTicks) {
                                 case 1:
                                    mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y + (0.057F), mc.player.getDeltaMovement().z);
                                 case 2:
                                 default:
                                    break label146;
                                 case 3:
                                    mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.1309F), mc.player.getDeltaMovement().z);
                                    break label146;
                                 case 4:
                                    mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.2), mc.player.getDeltaMovement().z);
                                    break label146;
                              }
                           case "8 Tick Fast":
                              switch (mc.player.ed().offGroundTicks) {
                                 case 3:
                                    mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.02483), mc.player.getDeltaMovement().z);
                                    break label146;
                                 case 5:
                                    mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.1913), mc.player.getDeltaMovement().z);
                                 default:
                                    break label146;
                              }
                           case "9 Tick":
                              switch (mc.player.ed().offGroundTicks) {
                                 case 3:
                                    mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.02483), mc.player.getDeltaMovement().z);
                                    break;
                                 case 5:
                                    mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.16874), mc.player.getDeltaMovement().z);
                              }
                        }
                     }

                     if (mc.player.ed().offGroundTicks == 1 && !this.disable) {
                        if (this.isEnabled(Scaffold.class)) {
                           if (this.getModule(Scaffold.class).towerMoving()) {
                              MovementUtil.strafe(0.3);
                           }
                        } else {
                           MovementUtil.strafe(Math.max(MovementUtil.getSpeed(), 0.33F + MovementUtil.getSpeedEffect() * 0.075));
                           this.couldStrafe = true;
                        }
                     }

                     if (mc.player.ed().offGroundTicks == 2 && !this.disable && this.extraStrafe.get()) {
                        double motionX3 = mc.player.getDeltaMovement().x;
                        double motionZ3 = mc.player.getDeltaMovement().z;
                        mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, (mc.player.getDeltaMovement().z * 1.0 + motionZ3 * 2.0) / 3.0);
                        mc.player.setDeltaMovement((mc.player.getDeltaMovement().x * 1.0 + motionX3 * 2.0) / 3.0, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                     }

                     if (mc.player.ed().offGroundTicks == 6
                        && this.wdFastFallMode.is("8 Tick Strafe")
                        && !this.disable
                        && PlayerUtil.blockRelativeToPlayer(0.0, mc.player.getDeltaMovement().y * 3.0, 0.0) != Blocks.AIR
                        && PlayerUtil.blockRelativeToPlayer(0.0, mc.player.getDeltaMovement().y * 3.0, 0.0).defaultBlockState().isCollisionShapeFullBlock(mc.level, mc.player.blockPosition())
                        && (this.disableWhileScaffold.get() && !this.isEnabled(Scaffold.class) || !this.disableWhileScaffold.get())) {
                        mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y + (0.0754), mc.player.getDeltaMovement().z);
                        MovementUtil.strafe();
                        this.couldStrafe = true;
                     }

                     if ((mc.player.getDeltaMovement().x == 0.0 || mc.player.getDeltaMovement().z == 0.0)
                        && !this.disable
                        && !this.recentlyCollided
                        && mc.player.hasEffect(MobEffects.SPEED)
                        && !this.getModule(Scaffold.class).isEnabled()) {
                        MovementUtil.strafe();
                        this.couldStrafe = true;
                     }

                     if (mc.player.ed().offGroundTicks < 7
                        && PlayerUtil.blockRelativeToPlayer(0.0, mc.player.getDeltaMovement().y, 0.0) != Blocks.AIR
                        && mc.player.hasEffect(MobEffects.SPEED)
                        && !this.slab) {
                        this.boostTicks = mc.player.tickCount + 9;
                        this.recentlyCollided = true;
                     }

                     if (mc.player.ed().offGroundTicks == 7
                        && !this.disable
                        && PlayerUtil.blockRelativeToPlayer(0.0, mc.player.getDeltaMovement().y * 2.0, 0.0) != Blocks.AIR
                        && !this.getModule(Scaffold.class).isEnabled()) {
                        MovementUtil.strafe(MovementUtil.getSpeed());
                        this.couldStrafe = true;
                     }

                     if (PlayerUtil.blockRelativeToPlayer(0.0, mc.player.getDeltaMovement().y, 0.0) != Blocks.AIR && mc.player.ed().offGroundTicks > 5 && !this.disable3) {
                        MovementUtil.strafe();
                        this.couldStrafe = true;
                        this.disable3 = true;
                     }

                     double speed2 = Math.hypot(
                        mc.player.getDeltaMovement().x - (mc.player.xOld - mc.player.ed().lastLastTickPosX),
                        mc.player.getDeltaMovement().z - (mc.player.zOld - mc.player.ed().lastLastTickPosZ)
                     );
                     if (speed2 < 0.0125 && this.frictionOverride.get()) {
                        MovementUtil.strafe();
                        this.couldStrafe = true;
                     }
                     break;
                  case "Ground Test":
                     if (!this.valued && mc.player.onGround()) {
                        mc.player.jumpFromGround();
                        this.valued = true;
                     }
               }
            }
         } else {
            this.disable = true;
         }
      }
   }

   @EventTarget
   public void onPostStrafe(PostStrafeEvent event) {
      if (this.scaffoldOwnsMotion()) {
         return;
      }
      if (this.watchdog() && this.watchdogFast() && this.extraStrafe.get()) {
         double attempt_angle = Mth.wrapDegrees(Math.toDegrees(MovementUtil.getDirection()));
         double movement_angle = Mth.wrapDegrees(Math.toDegrees(Math.atan2(mc.player.getDeltaMovement().z, mc.player.getDeltaMovement().x)) - 90.0);
         if (MathUtil.wrappedDifference(attempt_angle, movement_angle) > 90.0) {
            MovementUtil.strafe(MovementUtil.getSpeed(), (float)movement_angle - 180.0F);
         }
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      if (!this.liquidCheck.get() || !mc.player.isInWater() && !mc.player.isInLava()) {
         this.guiCheck.get();
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         this.ticksSinceTeleport = 0;
  // Prime 的 "Disable on Teleport" 默认关闭，Grim 2 Speed 会自行处理拉回
         if (this.lagBackCheck.get() && !this.riseModes.isAnySelected()) {
            this.toggle();
         }
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (this.scaffoldOwnsMotion()) {
         return;
      }
  // Prime Speed 父模块没有“地面禁跳”，Prime 子模式按原版跳跃输入工作
      if (!this.mode.is("Entity Collide") && !this.riseModes.isAnySelected() && mc.player.onGround() && MovementUtil.isMoving()) {
         event.setJumping(false);
      }
   }

  /** 对应 Prime {@code speed.getMode().getValue()}：当前选中的 Prime 子模式（非 Prime 模式时为 null）。 */
   public wtf.moonlight.module.submode.Mode<?> getRiseMode() {
      return this.riseModes.getSelected();
   }

  /**
  * NeoBrisk: Bhop/Speed stand down while Scaffold is active, and Brisk's Fast Scaffold (Keep Y / Jump) does the jumping
  * and strafing itself. Speed's own jumps and strafes on top of it fought Brisk's state machine (Watchdog Speed left on
  * = the bridge barely moves forward after tapping space).
  */
  /** Watchdog 的三种子模式在 Mode 里是三个独立条目。 */
   private boolean watchdog() {
      return this.watchdogFast() || this.watchdogGlide() || this.watchdogGroundTest();
   }

   private boolean watchdogFast() {
      return this.mode.is("Watchdog Fast");
   }

   private boolean watchdogGlide() {
      return this.mode.is("Watchdog Glide");
   }

   private boolean watchdogGroundTest() {
      return this.mode.is("Watchdog Ground Test");
   }

  /** Scaffold 的塔（2 Tick / 3 Tick / 4 Tick / Hypixel）正在接管上升和水平速度时 Speed 暂停，两边不叠加。 */
  /** 原版 Speed 的 Liquid Check / Gui Check：水里或开着容器界面时整个模式停手（子模式自己判断）。 */
   public boolean blockedByChecks() {
      return this.liquidCheck.get() && (mc.player.isInWater() || mc.player.isInLava())
         || this.guiCheck.get() && mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
   }

   private boolean scaffoldOwnsMotion() {
      Scaffold scaffold = this.getModule(Scaffold.class);
      return scaffold != null && scaffold.isEnabled() && scaffold.ownsMotion();
   }

   private boolean canCauseSpeed(Entity entity) {
      return entity != mc.player && entity instanceof LivingEntity && !(entity instanceof ArmorStand);
   }
}
