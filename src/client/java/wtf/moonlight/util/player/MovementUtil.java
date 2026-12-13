package wtf.moonlight.util.player;

import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.module.impl.combat.TargetStrafe;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.misc.InstanceAccess;

public class MovementUtil implements InstanceAccess {
   public static final double WALK_SPEED = 0.221;
   public static final double BUNNY_SLOPE = 0.66;
   public static final double MOD_SPRINTING = 1.3F;
   public static final double MOD_SNEAK = 0.3F;
   public static final double MOD_ICE = 2.5;
   public static final double MOD_WEB = 0.4751131221719457;
   public static final double JUMP_HEIGHT = 0.42F;
   public static final double BUNNY_FRICTION = 159.9F;
   public static final double Y_ON_GROUND_MIN = 1.0E-5;
   public static final double Y_ON_GROUND_MAX = 0.0626;
   public static final double MOD_SWIM = 0.5203620003898759;
   public static final double[] MOD_DEPTH_STRIDER = new double[]{1.0, 1.4304347400741908, 1.7347825295420372, 1.9217390955733897};
   public static final double BASE_JUMP_HEIGHT = 0.41999998688698;
   public static final double UNLOADED_CHUNK_MOTION = -0.09800000190735147;
   public static final double HEAD_HITTER_MOTION = -0.0784000015258789;

   public static float getBindsDirection(float rotationYaw) {
      int moveForward = 0;
      if (mc.options.keyUp.isDown()) moveForward++;
      if (mc.options.keyDown.isDown()) moveForward--;
      int moveStrafing = 0;
      if (mc.options.keyRight.isDown()) moveStrafing++;
      if (mc.options.keyLeft.isDown()) moveStrafing--;
      boolean reversed = moveForward < 0;
      double strafingYaw = 90.0 * (moveForward > 0 ? 0.5 : (reversed ? -0.5 : 1.0));
      if (reversed) rotationYaw += 180.0F;
      if (moveStrafing > 0) rotationYaw = (float)(rotationYaw + strafingYaw);
      else if (moveStrafing < 0) rotationYaw = (float)(rotationYaw - strafingYaw);
      return rotationYaw;
   }

   public static double predictedSumMotion(double motion, int ticks) {
      if (ticks == 0) return motion;
      double predicted = motion;
      double sum = motion;
      for (int i = 0; i < ticks; i++) {
         predicted = (predicted - 0.08) * 0.98F;
         sum += predicted;
      }
      return sum;
   }

   public static void b(double d, float f) {
      Vec3 motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(motion.x - Mth.sin((float)Math.toRadians(f)) * d, motion.y, motion.z + Mth.cos((float)Math.toRadians(f)) * d);
   }

   public static boolean isMoving() {
      return isMoving(mc.player);
   }

   public static boolean isMoving(LivingEntity player) {
      return player != null && (player.zza != 0.0F || player.xxa != 0.0F);
   }

   public static double getSpeed(Player player) {
      Vec3 motion = player.getDeltaMovement();
      return Math.sqrt(motion.x * motion.x + motion.z * motion.z);
   }

   public static double getSpeed() {
      return getSpeed(mc.player);
   }

   public static void strafe() {
      strafe(getSpeed());
   }

   public static void strafe(double speed) {
      if (isMoving()) setMotion(speed, getDirection());
   }

   public static void strafe(double speed, double yaw) {
      if (isMoving()) setMotion(speed, yaw);
   }

   private static void setMotion(double speed, double yaw) {
      Vec3 motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(-Math.sin(yaw) * speed, motion.y, Math.cos(yaw) * speed);
   }

   public static void setSpeed(double speed) {
      double forward = mc.options.keyUp.isDown() ? 1.0 : (mc.options.keyDown.isDown() ? -1.0 : 0.0);
      double strafe = mc.options.keyLeft.isDown() ? 1.0 : (mc.options.keyRight.isDown() ? -1.0 : 0.0);
      float yaw = mc.player.getYRot();
      if (isMoving()) {
         if (forward != 0.0) {
            if (strafe > 0.0) yaw += forward > 0.0 ? -45 : 45;
            else if (strafe < 0.0) yaw += forward > 0.0 ? 45 : -45;
            strafe = 0.0;
            forward = Math.signum(forward);
         }
         double cos = Math.cos(Math.toRadians(yaw + 89.5F));
         double sin = Math.sin(Math.toRadians(yaw + 89.5F));
         Vec3 motion = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(forward * speed * cos + strafe * speed * sin, motion.y, forward * speed * sin - strafe * speed * cos);
      } else {
         stopXZ();
      }
   }

   public static void strafe(MoveEvent event, double speed) {
      float direction = (float)getDirection();
      if (isMoving()) {
         double x = -Math.sin(direction) * speed;
         double z = Math.cos(direction) * speed;
         Vec3 motion = mc.player.getDeltaMovement();
         mc.player.setDeltaMovement(x, motion.y, z);
         event.setX(x);
         event.setZ(z);
      } else {
         stopXZ();
         event.setX(0.0);
         event.setZ(0.0);
      }
   }

   public static double getDirection(float moveForward, float moveStrafing, float rotationYaw) {
      if (moveForward < 0.0F) rotationYaw += 180.0F;
      float forward = moveForward < 0.0F ? -0.5F : moveForward > 0.0F ? 0.5F : 1.0F;
      if (moveStrafing > 0.0F) rotationYaw -= 70.0F * forward;
      if (moveStrafing < 0.0F) rotationYaw += 70.0F * forward;
      return Math.toRadians(rotationYaw);
   }

   public static double getDirection() {
      TargetStrafe targetStrafe = INSTANCE.getModuleManager().getModule(TargetStrafe.class);
      float rotationYaw = targetStrafe.isEnabled() && targetStrafe.active && targetStrafe.target != null ? targetStrafe.yaw : mc.player.getYRot();
      float forwardInput = mc.player.input.getMoveVector().y;
      float strafeInput = mc.player.input.getMoveVector().x;
      if (forwardInput < 0.0F) rotationYaw += 180.0F;
      float forward = forwardInput < 0.0F ? -0.5F : forwardInput > 0.0F ? 0.5F : 1.0F;
      if (strafeInput > 0.0F) rotationYaw -= 90.0F * forward;
      if (strafeInput < 0.0F) rotationYaw += 90.0F * forward;
      return Math.toRadians(rotationYaw);
   }

   public static float getRawDirectionRotation(float yaw, float pStrafe, float pForward) {
      float rotationYaw = pForward < 0.0F ? yaw + 180.0F : yaw;
      float forward = pForward < 0.0F ? -0.5F : pForward > 0.0F ? 0.5F : 1.0F;
      if (pStrafe > 0.0F) rotationYaw -= 90.0F * forward;
      if (pStrafe < 0.0F) rotationYaw += 90.0F * forward;
      return rotationYaw;
   }

   public static float getRawDirection() {
      return getRawDirectionRotation(mc.player.getYRot(), mc.player.xxa, mc.player.zza);
   }

   public static int getSpeedEffect(Player player) {
      return player.hasEffect(MobEffects.SPEED) ? player.getEffect(MobEffects.SPEED).getAmplifier() + 1 : 0;
   }

   public static int getSpeedEffect() {
      return getSpeedEffect(mc.player);
   }

   public static void stopXZ() {
      Vec3 motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(0.0, motion.y, 0.0);
   }

   public static void stop() {
      mc.player.setDeltaMovement(Vec3.ZERO);
   }

   public static double getBPS() {
      return getBPS(mc.player);
   }

   public static double getBPS(Player player) {
      return player != null && player.tickCount >= 1 ? getDistance(player.xOld, player.zOld) * (20.0F * GameTimer.getSpeed()) : 0.0;
   }

   public static double getDistance(double x, double z) {
      double xSpeed = mc.player.getX() - x;
      double zSpeed = mc.player.getZ() - z;
      return Math.sqrt(xSpeed * xSpeed + zSpeed * zSpeed);
   }

   public static boolean isMovingStraight() {
      float direction = getRawDirection() + 180.0F;
      float movingYaw = Math.round(direction / 45.0F) * 45;
      return movingYaw % 90.0F == 0.0F;
   }

   public static boolean canSprint(boolean legit) {
      return legit ? mc.player.zza >= 0.8F && !mc.player.horizontalCollision
         && (mc.player.getFoodData().getFoodLevel() > 6 || mc.player.getAbilities().mayfly)
         && !mc.player.hasEffect(MobEffects.BLINDNESS) && !mc.player.isShiftKeyDown() : enoughMovementForSprinting();
   }

   public static boolean enoughMovementForSprinting() {
      return Math.abs(mc.player.zza) >= 0.8F || Math.abs(mc.player.xxa) >= 0.8F;
   }

   public static boolean isGoingDiagonally(double amount) {
      Vec3 motion = mc.player.getDeltaMovement();
      return Math.abs(motion.x) > amount && Math.abs(motion.z) > amount;
   }

   public static double getBaseMoveSpeed(Player player) {
      double baseSpeed = 0.2873;
      if (player.hasEffect(MobEffects.SPEED)) baseSpeed *= 1.0 + 0.2 * (player.getEffect(MobEffects.SPEED).getAmplifier() + 1);
      return baseSpeed;
   }

   public static double getBaseMoveSpeed() {
      return getBaseMoveSpeed(mc.player);
   }

   public static double getJumpHeight() {
      double jumpY = 0.41999998688698;
      if (mc.player.hasEffect(MobEffects.JUMP_BOOST)) jumpY += (mc.player.getEffect(MobEffects.JUMP_BOOST).getAmplifier() + 1) * 0.1F;
      return jumpY;
   }

   public static void jump(MoveEvent event) {
      double height = getJumpHeight();
      Vec3 motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(motion.x, height, motion.z);
      event.setY(height);
   }

   public static int depthStriderLevel() {
      return mc.player == null ? 0 : InventoryUtil.enchantLevel(mc.player.getItemBySlot(EquipmentSlot.FEET), net.minecraft.world.item.enchantment.Enchantments.DEPTH_STRIDER);
   }

   public static double getAllowedHorizontalDistance() {
      boolean useBaseModifiers = false;
      double horizontalDistance;
      if (mc.player.getInBlockState().is(net.minecraft.world.level.block.Blocks.COBWEB)) {
         horizontalDistance = 0.105;
      } else if (PlayerUtil.inLiquid()) {
         horizontalDistance = 0.11500000208616258;
         int depthStriderLevel = depthStriderLevel();
         if (depthStriderLevel > 0) {
            horizontalDistance *= MOD_DEPTH_STRIDER[depthStriderLevel];
            useBaseModifiers = true;
         }
      } else if (mc.player.isShiftKeyDown()) {
         horizontalDistance = 0.0663000026345253;
      } else {
         horizontalDistance = 0.221;
         useBaseModifiers = true;
      }
      if (useBaseModifiers) {
         if (canSprint(false)) horizontalDistance *= 1.3F;
         if (mc.player.hasEffect(MobEffects.SPEED) && mc.player.getEffect(MobEffects.SPEED).getDuration() > 0) {
            horizontalDistance *= 1.0 + 0.2 * (mc.player.getEffect(MobEffects.SPEED).getAmplifier() + 1);
         }
         if (mc.player.hasEffect(MobEffects.SLOWNESS)) horizontalDistance = 0.29;
      }
      return horizontalDistance;
   }

   public static double predictedMotionY(double motion, int ticks) {
      if (ticks == 0) return motion;
      double predicted = motion;
      for (int i = 0; i < ticks; i++) predicted = (predicted - 0.08) * 0.98F;
      return predicted;
   }

   public static double direction(float rotationYaw, double moveForward, double moveStrafing) {
      if (moveForward < 0.0) rotationYaw += 180.0F;
      float forward = moveForward < 0.0 ? -0.5F : moveForward > 0.0 ? 0.5F : 1.0F;
      if (moveStrafing > 0.0) rotationYaw -= 90.0F * forward;
      if (moveStrafing < 0.0) rotationYaw += 90.0F * forward;
      return Math.toRadians(rotationYaw);
   }

   public static void boost(double increase) {
      if (isMoving()) b(increase, (float)Math.toDegrees(getDirection()));
   }

  /** Scaffold trace: last movement input, raw forward/strafe > final forward/strafe, J = jump, S = sprint key. */
   public static String traceInput = "-";

   public static void fixMovement(MoveInputEvent event, float yaw) {
      float forward = event.getForward();
      float strafe = event.getStrafe();
      double angle = Mth.wrapDegrees(Math.toDegrees(direction(mc.player.getYRot(), forward, strafe)));
      if (forward != 0.0F || strafe != 0.0F) {
         float closestForward = 0.0F;
         float closestStrafe = 0.0F;
         float closestDifference = Float.MAX_VALUE;
         for (float predictedForward = -1.0F; predictedForward <= 1.0F; predictedForward++) {
            for (float predictedStrafe = -1.0F; predictedStrafe <= 1.0F; predictedStrafe++) {
               if (predictedStrafe != 0.0F || predictedForward != 0.0F) {
                  double predictedAngle = Mth.wrapDegrees(Math.toDegrees(direction(yaw, predictedForward, predictedStrafe)));
                  double difference = Math.abs(angle - predictedAngle);
                  if (difference < closestDifference) {
                     closestDifference = (float)difference;
                     closestForward = predictedForward;
                     closestStrafe = predictedStrafe;
                  }
               }
            }
         }
         event.setForward(closestForward);
         event.setStrafe(closestStrafe);
      }
   }

   public static void moveFlying(double increase) {
      boost(increase);
   }

   private static int directionalKeyCount() {
      KeyMapping[] keys = new KeyMapping[]{mc.options.keyUp, mc.options.keyRight, mc.options.keyDown, mc.options.keyLeft};
      return (int)Arrays.stream(keys).filter(KeyMapping::isDown).count();
   }

   public static void preventDiagonalSpeed() {
      if (directionalKeyCount() != 1) moveFlying(-(mc.player.onGround() ? 0.0026000750109401644 : 5.199896488849598E-4));
   }

   public static void useDiagonalSpeed() {
      if (directionalKeyCount() == 1) moveFlying(mc.player.onGround() ? 0.0026000750109401644 : 5.199896488849598E-4);
   }

   public static double[] moveFlying(float strafe, float forward, boolean onGround, float yaw, boolean sprinting) {
      float friction = 0.02F;
  // 1.8 EntityLivingBase.getAIMoveSpeed = movement speed attribute
      float playerWalkSpeed = (float)mc.player.getAttributeValue(Attributes.MOVEMENT_SPEED);
      if (onGround) {
         friction = playerWalkSpeed / 2.0F * 0.9999998F;
      }

      if (sprinting) {
         friction = (float)(friction + (onGround ? playerWalkSpeed / 2.0F : 0.02F) * 0.3);
      }

      float f = strafe * strafe + forward * forward;
      if (f >= 1.0E-4F) {
         f = Mth.sqrt(f);
         if (f < 1.0F) f = 1.0F;
         f = friction / f;
         strafe *= f;
         forward *= f;
         float f1 = Mth.sin(yaw * (float)(Math.PI * 2) / 180.0F);
         float f2 = Mth.cos(yaw * (float)(Math.PI * 2) / 180.0F);
         return new double[]{strafe * f2 - forward * f1, forward * f2 + strafe * f1};
      }
      return null;
   }

   public static double clamp(double value, double minValue, double maxValue) {
      return Math.max(value, Math.min(minValue, maxValue));
   }

   public static float handleX(float var0) {
      return (float)(-Math.sin(Math.toRadians(var0)));
   }

   public static float handleZ(float var0) {
      return (float)Math.cos(Math.toRadians(var0));
   }
}
