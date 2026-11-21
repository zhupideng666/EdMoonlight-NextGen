package wtf.moonlight.module.impl.movement.speed;

import com.cubk.EventTarget;
import java.math.BigDecimal;
import java.math.RoundingMode;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.player.MovementUtil;

/**
 * NightX Client Speed "NCP" 类型的 10 个子模式（net.aspw.client...speeds.ncp）1:1 移植。
 * 1.8 事件对应：onUpdate = UpdateEvent（aiStep 开头，移动前），onMotion = MotionEvent PRE（移动后发包前），onMove = MoveEvent。
 * 1.8 里直接写 thePlayer.posY 不会移动碰撞箱（发包和移动都用碰撞箱），原版里这类写法是空操作，这里不移植；
 * jumpMovementFactor 用 StrafeEvent 的 friction 代替（只在空中生效，和 1.8 一样在下一次移动时用掉）。
 */
public class NightXNCPSpeed extends Mode<Speed> {
   private final ListValue type = this.list(
      "NightX NCP Mode", new String[]{"BHop", "FHop", "SBHop", "Hop", "SemiStrafe", "YPort", "Boost", "Frame", "MiniJump", "OnGround"}, "BHop"
   );
   private String activeType;
   // BHop / SBHop
   private int level = 1;
   private double moveSpeed = 0.2873;
   private double lastDist;
   private int timerDelay;
   // Boost
   private int motionDelay;
   private float ground;
   // Frame
   private int frameTicks;
   private int motionTicks;
   private boolean move;
   // YPort
   private int jumps;
   // jumpMovementFactor
   private float airFriction = -1.0F;

   public NightXNCPSpeed(String name, Speed parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.activeType = this.type.getValue();
      this.enableType();
   }

   @Override
   public void onDisable() {
      this.disableType();
      this.activeType = null;
   }

   private void enableType() {
      this.airFriction = -1.0F;
      switch (this.activeType) {
         case "BHop":
            this.level = this.collidesBelow() ? 1 : 4;
            break;
         case "SBHop":
            GameTimer.setSpeed(1.0F);
            this.lastDist = 0.0;
            this.moveSpeed = 0.0;
            this.level = 4;
            break;
         case "FHop":
            GameTimer.setSpeed(1.0866F);
            break;
         case "Hop":
            GameTimer.setSpeed(1.0865F);
            break;
         case "Boost":
            this.motionDelay = 0;
            this.ground = 0.0F;
            break;
         case "Frame":
            this.frameTicks = 0;
            this.motionTicks = 0;
            this.move = false;
            break;
         case "YPort":
            this.jumps = 0;
      }
   }

   private void disableType() {
      this.airFriction = -1.0F;
      if (mc.player == null || this.activeType == null) {
         return;
      }

      switch (this.activeType) {
         case "BHop":
         case "SBHop":
            this.moveSpeed = MovementUtil.getBaseMoveSpeed();
            this.level = 0;
      }

      if (this.activeType.equals("SBHop") || this.activeType.equals("FHop") || this.activeType.equals("Hop")) {
         GameTimer.setSpeed(1.0F);
      }

      // NightX 所有 NCP 子模式关闭时（没潜行、没开 Scaffold）都会清零水平速度，Boost 除外
      if (!this.activeType.equals("Boost") && !mc.player.isShiftKeyDown() && !this.getModule(Scaffold.class).isEnabled()) {
         MovementUtil.stopXZ();
      }
   }

   /** 1.8 ListValue.onChange/onChanged：切换子模式时先关旧的再开新的。 */
   private boolean active() {
      if (mc.player == null) {
         return false;
      }

      if (!this.type.getValue().equals(this.activeType)) {
         this.disableType();
         this.activeType = this.type.getValue();
         this.enableType();
      }

      return !mc.player.isShiftKeyDown();
   }

   private boolean is(String name) {
      return name.equals(this.activeType);
   }

   // ---- 1.8 Speed.onUpdate：移动时松开跳跃键（子模式自己起跳）

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (mc.player != null && !mc.player.isShiftKeyDown() && !mc.player.isInWater() && !mc.player.isInLava()
         && !mc.player.getAbilities().flying && MovementUtil.isMoving()) {
         event.setJumping(false);
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (!this.active() || !MovementUtil.isMoving()) {
         return;
      }

      if (this.is("FHop")) {
         if (mc.player.onGround()) {
            mc.player.jumpFromGround();
            this.scaleXZ(1.01);
            // jumpMovementFactor = 0.0223：起跳这一 tick 仍按地面移动，1.8 里没有效果
         }

         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, m.y - 0.00099999, m.z);
         MovementUtil.strafe();
      } else if (this.is("Hop")) {
         if (mc.player.onGround()) {
            mc.player.jumpFromGround();
         }

         MovementUtil.strafe();
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || !this.active()) {
         return;
      }

      switch (this.activeType) {
         case "BHop":
         case "SBHop":
            double xDist = mc.player.getX() - mc.player.xo;
            double zDist = mc.player.getZ() - mc.player.zo;
            this.lastDist = Math.sqrt(xDist * xDist + zDist * zDist);
            break;
         case "Boost":
            this.boost();
            break;
         case "Frame":
            this.frame();
            break;
         case "MiniJump":
            this.miniJump();
            break;
         case "OnGround":
            this.onGroundMode();
            break;
         case "SemiStrafe":
            if (!mc.player.isInWater() && MovementUtil.isMoving()) {
               if (mc.player.onGround()) {
                  this.setMotionY(0.41999998688698);
               } else {
                  MovementUtil.strafe(mc.player.hasEffect(net.minecraft.world.effect.MobEffects.SPEED) ? 0.265F : 0.165F);
                  this.airFriction = 0.13F;
               }
            }
            break;
         case "YPort":
            this.yPort();
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (this.airFriction >= 0.0F) {
         if (mc.player != null && !mc.player.onGround()) {
            event.setFriction(this.airFriction);
         }

         this.airFriction = -1.0F;
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      if (!this.active()) {
         return;
      }

      if (this.is("BHop")) {
         this.bhop(event, false);
      } else if (this.is("SBHop")) {
         this.bhop(event, true);
      }
   }

   // ---- NCPBHop / SNCPBHop

   private void bhop(MoveEvent event, boolean sbhop) {
      if (sbhop) {
         this.timerDelay = (this.timerDelay + 1) % 5;
         if (this.timerDelay != 0) {
            GameTimer.setSpeed(1.0F);
         } else if (MovementUtil.isMoving()) {
            GameTimer.setSpeed(1.3F);
            this.scaleXZ(1.0199999809265137);
         }
      } else if (MovementUtil.isMoving()) {
         this.scaleXZ(1.0199999809265137);
      }

      if (mc.player.onGround() && MovementUtil.isMoving()) {
         this.level = 2;
      }

      if (round(mc.player.getY() - (int) mc.player.getY()) == round(0.138)) {
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x, m.y - 0.08, m.z);
         event.setY(event.getY() - 0.09316090325960147);
      }

      boolean moving = mc.player.zza != 0.0F || mc.player.xxa != 0.0F;
      if (this.level == 1 && moving) {
         this.level = 2;
         this.moveSpeed = 1.35 * MovementUtil.getBaseMoveSpeed() - 0.01;
      } else if (this.level == 2) {
         this.level = 3;
         this.setMotionY(0.399399995803833);
         event.setY(0.399399995803833);
         this.moveSpeed *= 2.149;
      } else if (this.level == 3) {
         this.level = 4;
         double difference = 0.66 * (this.lastDist - MovementUtil.getBaseMoveSpeed());
         this.moveSpeed = this.lastDist - difference;
      } else if (sbhop && this.level == 88) {
         this.moveSpeed = MovementUtil.getBaseMoveSpeed();
         this.lastDist = 0.0;
         this.level = 89;
      } else if (sbhop && this.level == 89) {
         if (this.collidesBelow()) {
            this.level = 1;
         }

         this.lastDist = 0.0;
         this.moveSpeed = MovementUtil.getBaseMoveSpeed();
         return;
      } else {
         if (this.collidesBelow()) {
            if (sbhop) {
               this.moveSpeed = MovementUtil.getBaseMoveSpeed();
               this.lastDist = 0.0;
               this.level = 88;
               return;
            }

            this.level = 1;
         }

         this.moveSpeed = this.lastDist - this.lastDist / 159.0;
      }

      this.moveSpeed = Math.max(this.moveSpeed, MovementUtil.getBaseMoveSpeed());
      // 1.8 movementInput 是 ±1，26.2 的 moveVector 斜向会归一化成 0.707，这里取符号
      float forward = Math.signum(mc.player.input.getMoveVector().y);
      float strafe = Math.signum(mc.player.input.getMoveVector().x);
      float yaw = mc.player.getYRot();
      if (forward == 0.0F && strafe == 0.0F) {
         event.setX(0.0);
         event.setZ(0.0);
         return;
      }

      if (forward != 0.0F) {
         if (strafe >= 1.0F) {
            yaw += forward > 0.0F ? -45 : 45;
            strafe = 0.0F;
         } else if (strafe <= -1.0F) {
            yaw += forward > 0.0F ? 45 : -45;
            strafe = 0.0F;
         }
      }

      double mx = Math.cos(Math.toRadians(yaw + 90.0F));
      double mz = Math.sin(Math.toRadians(yaw + 90.0F));
      event.setX(forward * this.moveSpeed * mx + strafe * this.moveSpeed * mz);
      event.setZ(forward * this.moveSpeed * mz - strafe * this.moveSpeed * mx);
   }

   // ---- NCPBoost

   private void boost() {
      double speed = 3.1981;
      double offset = 4.69;
      Vec3 m = mc.player.getDeltaMovement();
      boolean shouldOffset = mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(m.x / offset, 0.0, m.z / offset));
      if (mc.player.onGround() && this.ground < 1.0F) {
         this.ground += 0.2F;
      }

      if (!mc.player.onGround()) {
         this.ground = 0.0F;
      }

      if (this.ground == 1.0F && !mc.player.isInWater() && !mc.player.onClimbable() && !mc.player.isShiftKeyDown() && MovementUtil.isMoving()) {
         if (!mc.player.isSprinting()) {
            offset += 0.8;
         }

         if (mc.player.xxa != 0.0F) {
            speed -= 0.1;
            offset += 0.5;
         }

         if (mc.player.isInWater()) {
            speed -= 0.1;
         }

         this.motionDelay++;
         switch (this.motionDelay) {
            case 1:
               this.scaleXZ(speed);
               break;
            case 2:
               this.scaleXZ(1.0 / 1.458);
               break;
            case 4:
               if (shouldOffset) {
                  m = mc.player.getDeltaMovement();
                  mc.player.setPos(mc.player.getX() + m.x / offset, mc.player.getY(), mc.player.getZ() + m.z / offset);
               }

               this.motionDelay = 0;
         }
      }
   }

   // ---- NCPFrame（只在向前/向左输入时生效，和原版一样）

   private void frame() {
      float forward = mc.player.input.getMoveVector().y;
      float strafe = mc.player.input.getMoveVector().x;
      if (forward > 0.0F || strafe > 0.0F) {
         if (mc.player.onGround()) {
            mc.player.jumpFromGround();
            if (this.motionTicks == 1) {
               this.frameTicks = 0;
               if (this.move) {
                  MovementUtil.stopXZ();
                  this.move = false;
               }

               this.motionTicks = 0;
            } else {
               this.motionTicks = 1;
            }
         } else if (!this.move && this.motionTicks == 1 && this.frameTicks >= 5) {
            this.scaleXZ(4.25);
            this.move = true;
         }

         if (!mc.player.onGround()) {
            MovementUtil.strafe();
         }

         this.frameTicks++;
      }
   }

   // ---- NCPMiniJump

   private void miniJump() {
      if (!MovementUtil.isMoving()) {
         return;
      }

      if (mc.player.onGround() && !mc.options.keyJump.isDown()) {
         Vec3 m = mc.player.getDeltaMovement();
         double mx = m.x * 1.8;
         double mz = m.z * 1.8;
         double currentSpeed = Math.sqrt(mx * mx + mz * mz);
         if (currentSpeed > 0.66) {
            mx = mx / currentSpeed * 0.66;
            mz = mz / currentSpeed * 0.66;
         }

         mc.player.setDeltaMovement(mx, m.y + 0.1, mz);
      }

      MovementUtil.strafe();
   }

   // ---- NCPOnGround（posY 写法在 1.8 是空操作，只保留 motionY）

   private void onGroundMode() {
      if (!MovementUtil.isMoving() || mc.player.fallDistance > 3.994) {
         return;
      }

      if (mc.player.isInWater() || mc.player.onClimbable() || mc.player.horizontalCollision) {
         return;
      }

      // 原版 motionY = -1000：下一 tick 直接落回地面
      this.setMotionY(-1000.0);
      if (mc.player.onGround()) {
         this.setMotionY(0.3993000090122223);
         this.scaleXZ(1.590000033378601);
      }
   }

   // ---- NCPYPort

   private void yPort() {
      if (mc.player.onClimbable() || mc.player.isInWater() || mc.player.isInLava() || mc.player.isInWeb() || !MovementUtil.isMoving()) {
         return;
      }

      if (this.jumps >= 4 && mc.player.onGround()) {
         this.jumps = 0;
      }

      if (mc.player.onGround()) {
         this.setMotionY(this.jumps <= 1 ? 0.41999998688698F : 0.4F);
         float f = mc.player.getYRot() * 0.017453292F;
         Vec3 m = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(m.x - net.minecraft.util.Mth.sin(f) * 0.2F, m.y, m.z + net.minecraft.util.Mth.cos(f) * 0.2F);
         this.jumps++;
      } else if (this.jumps <= 1) {
         this.setMotionY(-5.0);
      }

      MovementUtil.strafe();
   }

   // ---- util

   private boolean collidesBelow() {
      return !mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(0.0, mc.player.getDeltaMovement().y, 0.0)) || mc.player.verticalCollision;
   }

   private void scaleXZ(double factor) {
      Vec3 m = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(m.x * factor, m.y, m.z * factor);
   }

   private void setMotionY(double y) {
      Vec3 m = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(m.x, y, m.z);
   }

   private static double round(double value) {
      return new BigDecimal(value).setScale(3, RoundingMode.HALF_UP).doubleValue();
   }
}
