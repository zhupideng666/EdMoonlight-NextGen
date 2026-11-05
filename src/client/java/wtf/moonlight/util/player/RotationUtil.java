package wtf.moonlight.util.player;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector2f;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.MouseOverEvent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.JumpEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.vector.Vector3d;

public class RotationUtil implements InstanceAccess {
   public static float[] currentRotation = null;
   public static float[] serverRotation = new float[0];
   public static float[] previousRotation = null;
   public static MovementCorrection currentCorrection = MovementCorrection.OFF;
   private static boolean enabled;
   private static int keepLength;
   private static boolean smoothlyReset;
   public static String cachedMode;
   public static float cachedMinYawRotSpeed;
   public static float cachedMaxYawRotSpeed;
   public static float cachedMinPitchRotSpeed;
   public static float cachedMaxPitchRotSpeed;
   public static float elasticity;
   public static float dampingFactor;
   public static float bezierP0;
   public static float bezierP1;
   public static float bezierP2;
   public static float bezierP3;
   public static float bezierP4;
   public static float bezierP5;
   public static float bezierP6;
   public static float bezierP7;
   public static String[] smoothModes = new String[]{
      "Slerp", "Adaptive Bezier", "Adaptive Slerp", "Sinusoidal", "Spring", "Cosine Interpolation", "Logarithmic Interpolation", "Elastic Spring", "Bezier"
   };

   public static boolean shouldRotate() {
      return currentRotation != null;
   }

   public static void setRotation(float[] rotation) {
      setRotation(rotation, MovementCorrection.OFF);
   }

   public static void setRotation(float[] rotation, MovementCorrection correction) {
      currentRotation = applyGCDFix(serverRotation, rotation);
      currentCorrection = correction;
      smoothlyReset = false;
      enabled = true;
   }

   public static void setRotation(float[] rotation, MovementCorrection correction, int keepLength) {
      currentRotation = applyGCDFix(serverRotation, rotation);
      currentCorrection = correction;
      smoothlyReset = false;
      RotationUtil.keepLength = keepLength;
      enabled = true;
   }

   public static void setRotation(float[] rotation, MovementCorrection correction, boolean applyGCD) {
      currentRotation = applyGCD ? applyGCDFix(serverRotation, rotation) : rotation;
      currentCorrection = correction;
      smoothlyReset = false;
      enabled = true;
   }

   public static void setRotation(float[] rotation, String mode, MovementCorrection correction, float minYawRotSpeed, float maxYawRotSpeed,
      float minPitchRotSpeed, float maxPitchRotSpeed, float bezierP0, float bezierP1, float bezierP2, float bezierP3,
      float bezierP4, float bezierP5, float bezierP6, float bezierP7, float elasticity, float dampingFactor, boolean smoothlyReset) {
      setSmoothRotation(rotation, mode, correction, minYawRotSpeed, maxYawRotSpeed, minPitchRotSpeed, maxPitchRotSpeed,
         bezierP0, bezierP1, bezierP2, bezierP3, bezierP4, bezierP5, bezierP6, bezierP7, elasticity, dampingFactor, 0, smoothlyReset);
   }

   public static void setRotation(float[] rotation, String mode, MovementCorrection correction, float minYawRotSpeed, float maxYawRotSpeed,
      float minPitchRotSpeed, float maxPitchRotSpeed, float bezierP0, float bezierP1, float bezierP2, float bezierP3,
      float bezierP4, float bezierP5, float bezierP6, float bezierP7, float elasticity, float dampingFactor, int keepLength, boolean smoothlyReset) {
      setSmoothRotation(rotation, mode, correction, minYawRotSpeed, maxYawRotSpeed, minPitchRotSpeed, maxPitchRotSpeed,
         bezierP0, bezierP1, bezierP2, bezierP3, bezierP4, bezierP5, bezierP6, bezierP7, elasticity, dampingFactor, keepLength, smoothlyReset);
   }

   private static void setSmoothRotation(float[] rotation, String mode, MovementCorrection correction, float minYawRotSpeed, float maxYawRotSpeed,
      float minPitchRotSpeed, float maxPitchRotSpeed, float p0, float p1, float p2, float p3, float p4, float p5, float p6, float p7,
      float elasticity, float dampingFactor, int keepLength, boolean smoothlyReset) {
      currentRotation = smooth(serverRotation, rotation, mode, MathUtil.randomizeInt(minYawRotSpeed, maxYawRotSpeed),
         MathUtil.randomizeInt(minPitchRotSpeed, maxPitchRotSpeed), p0, p1, p2, p3, p4, p5, p6, p7, elasticity, dampingFactor);
      currentCorrection = correction;
      RotationUtil.smoothlyReset = smoothlyReset;
      cachedMinYawRotSpeed = minYawRotSpeed;
      cachedMaxYawRotSpeed = maxYawRotSpeed;
      cachedMinPitchRotSpeed = minPitchRotSpeed;
      cachedMaxPitchRotSpeed = maxPitchRotSpeed;
      cachedMode = mode;
      bezierP0 = p0;
      bezierP1 = p1;
      bezierP2 = p2;
      bezierP3 = p3;
      bezierP4 = p4;
      bezierP5 = p5;
      bezierP6 = p6;
      bezierP7 = p7;
      RotationUtil.elasticity = elasticity;
      RotationUtil.dampingFactor = dampingFactor;
      RotationUtil.keepLength = keepLength;
      enabled = true;
   }

   @EventTarget
   @EventPriority(-100)
   public void onTick(TickEvent event) {
      if (shouldRotate()) {
         keepLength--;
         if (keepLength <= 0) enabled = false;
      }
   }

   @EventTarget
   @EventPriority(-100)
   public void onRotationUpdate(UpdateEvent event) {
      updateReset(false);
   }

   @EventTarget
   private void onMove(MoveInputEvent event) {
      if (currentCorrection == MovementCorrection.SILENT && currentRotation != null) {
         MovementUtil.fixMovement(event, currentRotation[0]);
      }
   }

   @EventTarget
   private void onStrafe(StrafeEvent event) {
      if (shouldRotate() && (currentCorrection == MovementCorrection.STRICT || currentCorrection == MovementCorrection.SILENT)) {
         event.setYaw(currentRotation[0]);
      }
   }

   @EventTarget
   private void onJump(JumpEvent event) {
      if (shouldRotate() && currentCorrection != MovementCorrection.OFF) event.setYaw(currentRotation[0]);
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getPacket() instanceof ServerboundMovePlayerPacket packet && event.getState() == PacketEvent.State.OUTGOING) {
         float yaw = packet.getYRot(mc.player.getYRot());
         float pitch = packet.getXRot(mc.player.getXRot());
         if (currentRotation != null && (currentRotation[0] != serverRotation[0] || currentRotation[1] != serverRotation[1])) {
            yaw = currentRotation[0];
            pitch = currentRotation[1];
            event.setPacket(withRotation(packet, yaw, pitch));
         }
         if (packet.hasRotation() || currentRotation != null) serverRotation = new float[]{yaw, pitch};
      }
   }

   private static ServerboundMovePlayerPacket withRotation(ServerboundMovePlayerPacket packet, float yaw, float pitch) {
      if (packet.hasPosition()) {
         return new ServerboundMovePlayerPacket.PosRot(packet.getX(0.0), packet.getY(0.0), packet.getZ(0.0), yaw, pitch, packet.isOnGround(), packet.horizontalCollision());
      }
      return new ServerboundMovePlayerPacket.Rot(yaw, pitch, packet.isOnGround(), packet.horizontalCollision());
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      resetRotation();
   }

   @EventTarget
   @EventPriority(-100)
   public void onMotion(MotionEvent event) {
      if (event.isPost() || !smoothlyReset) updateReset(true);
   }

   private static void updateReset(boolean fromMotion) {
      if (!enabled && currentRotation != null) {
         double distance = getRotationDifference(currentRotation, new float[]{mc.player.getYRot(), mc.player.getXRot()});
         if (!smoothlyReset || distance < 1.0) {
            resetRotation();
            return;
         }
         if (distance > 0.0) {
            currentRotation = smooth(Objects.requireNonNullElse(currentRotation, serverRotation), new float[]{mc.player.getYRot(), mc.player.getXRot()},
               cachedMode, MathUtil.randomizeInt(cachedMinYawRotSpeed, cachedMaxYawRotSpeed), MathUtil.randomizeInt(cachedMinPitchRotSpeed, cachedMaxPitchRotSpeed),
               bezierP0, bezierP1, bezierP2, bezierP3, bezierP4, bezierP5, bezierP6, bezierP7, elasticity, dampingFactor);
         }
      }
   }

   private static void resetRotation() {
      keepLength = 0;
      enabled = false;
      currentRotation = null;
      currentCorrection = MovementCorrection.OFF;
   }

   public static float[] smooth(float[] currentRotation, float[] targetRotation, String mode, float hSpeed, float vSpeed,
      float bezierP0, float bezierP1, float bezierP2, float bezierP3, float bezierP4, float bezierP5, float bezierP6, float bezierP7,
      float elasticity, float dampingFactor) {
      float[] result = new float[]{
         smooth(currentRotation[0], targetRotation[0], mode, hSpeed, bezierP0, bezierP1, bezierP2, bezierP3, bezierP4, bezierP5, bezierP6, bezierP7, elasticity, dampingFactor),
         smooth(currentRotation[1], targetRotation[1], mode, vSpeed, bezierP0, bezierP1, bezierP2, bezierP3, bezierP4, bezierP5, bezierP6, bezierP7, elasticity, dampingFactor)
      };
      return applyGCDFix(currentRotation, result);
   }

   private static float smooth(float current, float target, String mode, float speed, float p0, float p1, float p2, float p3,
      float p4, float p5, float p6, float p7, float elasticity, float dampingFactor) {
      speed /= 180.0F;
      switch (mode) {
         case "Slerp": {
            return current + Mth.wrapDegrees(target - current) * speed;
         }
         case "Adaptive Bezier": {
            float factor = bezier(speed, p0, p1, p2, p3, p4, p5, p6, p7);
            float delta = Mth.wrapDegrees(target - current);
            float deltaTime = Math.min(Math.abs(delta), factor);
            return current + deltaTime * Math.signum(delta);
         }
         case "Adaptive Slerp": {
            float delta = Mth.wrapDegrees(target - current);
            float distance = Math.abs(delta);
            float deltaTime = Math.min((float)Math.pow(distance, 2.0) * speed, distance);
            return current + deltaTime * Math.signum(delta);
         }
         case "Sinusoidal": return current + Mth.wrapDegrees(target - current) * (float)Math.sin(speed * Math.PI / 2.0);
         case "Cosine Interpolation": return current + Mth.wrapDegrees(target - current) * (float)((1.0 - Math.cos(Math.PI * speed)) * 0.5);
         case "Logarithmic Interpolation": return current + Mth.wrapDegrees(target - current) * (float)Math.log(1.0F + speed);
         case "Elastic Spring": return current + Mth.wrapDegrees(target - current) * (float)(Math.exp(-elasticity * speed) * Math.cos(dampingFactor * speed * Math.PI));
         case "Bezier": return current + Mth.wrapDegrees(target - current) * bezier(speed, p0, p1, p2, p3, p4, p5, p6, p7);
         default: return target;
      }
   }

   private static float bezier(float speed, float p0, float p1, float p2, float p3, float p4, float p5, float p6, float p7) {
      return (float)(Math.pow(1.0F - speed, 7.0) * p0 + 7.0 * Math.pow(1.0F - speed, 6.0) * speed * p1
         + 21.0 * Math.pow(1.0F - speed, 5.0) * Math.pow(speed, 2.0) * p2 + 35.0 * Math.pow(1.0F - speed, 4.0) * Math.pow(speed, 3.0) * p3
         + 35.0 * Math.pow(1.0F - speed, 3.0) * Math.pow(speed, 4.0) * p4 + 21.0 * Math.pow(1.0F - speed, 2.0) * Math.pow(speed, 5.0) * p5
         + 7.0F * (1.0F - speed) * Math.pow(speed, 6.0) * p6 + Math.pow(speed, 7.0) * p7);
   }

   public static float[] applyGCDFix(float[] prevRotation, float[] currentRotation) {
      float f = (float)(mc.options.sensitivity().get() * (1.0 + Math.random() / 100000.0) * 0.6F + 0.2F);
      double gcd = f * f * f * 8.0F * 0.15;
      float yaw = prevRotation[0] + (float)(Math.round((currentRotation[0] - prevRotation[0]) / gcd) * gcd);
      float pitch = prevRotation[1] + (float)(Math.round((currentRotation[1] - prevRotation[1]) / gcd) * gcd);
      return new float[]{yaw, pitch};
   }

   public static float getAngleDifference(float a, float b) {
      return Mth.wrapDegrees(a - b);
   }

   public static float[] getAngles(Entity entity) {
      if (entity == null) return null;
      LocalPlayer player = mc.player;
      double diffX = entity.getX() - player.getX();
      double diffY = entity.getY() + entity.getEyeHeight() / 5.0F * 3.0F - (player.getY() + player.getEyeHeight());
      double diffZ = entity.getZ() - player.getZ();
      double dist = Math.sqrt(diffX * diffX + diffZ * diffZ);
      float yaw = (float)(Math.atan2(diffZ, diffX) * 180.0 / Math.PI) - 90.0F;
      float pitch = (float)(-(Math.atan2(diffY, dist) * 180.0 / Math.PI));
      return new float[]{player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()), player.getXRot() + Mth.wrapDegrees(pitch - player.getXRot())};
   }

   public static float oppositeYaw(float yaw) {
      Vector2f from = new Vector2f((float)mc.player.xOld, (float)mc.player.zOld);
      Vector2f to = new Vector2f((float)mc.player.getX(), (float)mc.player.getZ());
      float x = to.x - from.x;
      float z = to.y - from.y;
      if (x != 0.0F && z != 0.0F) yaw = (float)Math.toDegrees((Math.atan2(-x, z) + Math.PI * 2) % (Math.PI * 2));
      return yaw - 180.0F;
   }

   public static float i(double n, double n2) {
      return (float)(Math.atan2(n - mc.player.getX(), n2 - mc.player.getZ()) * (180.0 / Math.PI) * -1.0);
   }

   public static double distanceFromYaw(Entity entity) {
      return Math.abs(Mth.wrapDegrees(i(entity.getX(), entity.getZ()) - mc.player.getYRot()));
   }

   public static double getRotationDifference(float[] e) {
      return getRotationDifference(serverRotation, e);
   }

   public static double getRotationDifference(Vec3 e) {
      return getRotationDifference(getRotations(e.x, e.y, e.z));
   }

   public static float getRotationDifference(Entity entity) {
      float[] target = getRotations(entity.getX(), entity.getY() + entity.getEyeHeight(), entity.getZ());
      return (float)Math.hypot(Math.abs(getAngleDifference(target[0], mc.player.getYRot())), Math.abs(target[1] - mc.player.getXRot()));
   }

   public static float getRotationDifference(Entity entity, Entity entity2) {
      float[] target = getRotations(entity.getX(), entity.getY() + entity.getEyeHeight(), entity.getZ());
      float[] target2 = getRotations(entity2.getX(), entity2.getY() + entity2.getEyeHeight(), entity2.getZ());
      return (float)Math.hypot(Math.abs(getAngleDifference(target[0], target2[0])), Math.abs(target[1] - target2[1]));
   }

   public static double getRotationDifference(float[] a, float[] b) {
      return Math.hypot(Math.abs(getAngleDifference(a[0], b[0])), Math.abs(a[1] - b[1]));
   }

   public static Vector2f calculate(Vec3 to) {
      return calculate(new Vector3d(mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(), mc.player.getZ()), new Vector3d(to.x, to.y, to.z));
   }

   public static Vector2f calculate(Vector3d to) {
      return calculate(new Vector3d(mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(), mc.player.getZ()), to);
   }

   public static Vector2f calculate(Vector3d position, Direction enumFacing) {
      double x = position.getX() + 0.5 + enumFacing.getStepX() * 0.5;
      double y = position.getY() + 0.5 + enumFacing.getStepY() * 0.5;
      double z = position.getZ() + 0.5 + enumFacing.getStepZ() * 0.5;
      return calculate(new Vector3d(x, y, z));
   }

   public static Vector2f calculate(Vector3d from, Vector3d to) {
      Vector3d diff = to.subtract(from);
      double distance = Math.hypot(diff.getX(), diff.getZ());
      float yaw = (float)(Math.atan2(diff.getZ(), diff.getX()) * 180.0F / Math.PI) - 90.0F;
      float pitch = (float)(-(Math.atan2(diff.getY(), distance) * 180.0F / Math.PI));
      return new Vector2f(yaw, pitch);
   }

   public static HitResult rayTrace(float[] rot, double blockReachDistance, float partialTicks) {
      Vec3 eyes = mc.player.getEyePosition(partialTicks);
      Vec3 look = mc.player.calculateViewVector(rot[1], rot[0]);
      return clip(eyes, eyes.add(look.scale(blockReachDistance)));
   }

   public static HitResult rayTrace(double blockReachDistance, float partialTicks) {
      Vec3 eyes = mc.player.getEyePosition(partialTicks);
      Vec3 look = mc.player.calculateViewVector(serverRotation[1], serverRotation[0]);
      return clip(eyes, eyes.add(look.scale(blockReachDistance)));
   }

   private static BlockHitResult clip(Vec3 start, Vec3 end) {
      return mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
   }

   public static float[] getRotations(double rotX, double rotY, double rotZ, double startX, double startY, double startZ) {
      double x = rotX - startX;
      double y = rotY - startY;
      double z = rotZ - startZ;
      double dist = Math.sqrt(x * x + z * z);
      return new float[]{(float)(Math.atan2(z, x) * 180.0 / Math.PI) - 90.0F, (float)(-(Math.atan2(y, dist) * 180.0 / Math.PI))};
   }

   public static float[] getRotations(double posX, double posY, double posZ) {
      return getRotations(posX, posY, posZ, mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(), mc.player.getZ());
   }

   public static float[] getRotations(Vec3 vec) {
      return getRotations(vec.x, vec.y, vec.z);
   }

   public static float[] getRotations(BlockPos blockPos) {
      return getRotations(blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5);
   }

   public static Vec3 getNearestPointBB(Vec3 eye, AABB box) {
      return new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
   }

   public static Vec3 getBestHitVec(Entity entity) {
      return getNearestPointBB(mc.player.getEyePosition(1.0F), entity.getBoundingBox());
   }

   public static float getYaw(@NotNull BlockPos pos) {
      return getYaw(Vec3.atCenterOf(pos));
   }

   public static float getYaw(@NotNull AbstractClientPlayer from, @NotNull Vec3 pos) {
      return from.getYRot() + Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(pos.z - from.getZ(), pos.x - from.getX())) - 90.0F - from.getYRot());
   }

   public static float getYaw(@NotNull Vec3 pos) {
      return getYaw(mc.player, pos);
   }

   public static float getPitch(@NotNull BlockPos pos) {
      return getPitch(Vec3.atCenterOf(pos));
   }

   public static float getPitch(@NotNull AbstractClientPlayer from, @NotNull Vec3 pos) {
      double diffX = pos.x - from.getX();
      double diffY = pos.y - (from.getY() + from.getEyeHeight());
      double diffZ = pos.z - from.getZ();
      double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);
      return from.getXRot() + Mth.wrapDegrees((float)(-Math.toDegrees(Math.atan2(diffY, diffXZ))) - from.getXRot());
   }

   public static float getPitch(@NotNull Vec3 pos) {
      return getPitch(mc.player, pos);
   }

   public static HitResult rayCast(float[] rotation, double range) {
      return rayCast(rotation, range, MathUtil.partialTicks());
   }

   public static boolean isLookingAtEntity(float[] rotation, double range) {
      HitResult result = rayCast(rotation, range);
      return result instanceof EntityHitResult entityHit && isLookingAtEntity(entityHit.getEntity(), rotation, range);
   }

   public static boolean isLookingAtEntity(Entity target, double range) {
      return isLookingAtEntity(target, serverRotation, range);
   }

   public static boolean isLookingAtEntity(Entity target, float[] rotations, double range) {
      Vec3 src = mc.player.getEyePosition(1.0F);
      Vec3 rotationVec = mc.player.calculateViewVector(rotations[1], rotations[0]);
      Vec3 dest = src.add(rotationVec.scale(range));
      HitResult obj = clip(src, dest);
      return obj.getType() != HitResult.Type.MISS && target.getBoundingBox().inflate(target.getPickRadius()).clip(src, dest).isPresent();
   }

   public static HitResult rayCast(float[] rots, double range, float partialTicks) {
      Entity entity = mc.getCameraEntity();
      if (entity == null || mc.level == null) return null;
      double blockRange = mc.player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
      Vec3 eyes = entity.getEyePosition(partialTicks);
      Vec3 blockLook = entity.calculateViewVector(rots[1], rots[0]);
      HitResult objectMouseOver = clip(eyes, eyes.add(blockLook.scale(blockRange)));
      double d1 = objectMouseOver.getType() == HitResult.Type.MISS ? blockRange : objectMouseOver.getLocation().distanceTo(eyes);
      MouseOverEvent mouseOverEvent = new MouseOverEvent(range);
      Client.INSTANCE.getEventManager().call(mouseOverEvent);
      double i = mouseOverEvent.getRange();
      boolean extended = blockRange > (ProtocolUtil.isOlderThanOrEqual1_8() ? 3.0 : 2.9);
      double entityRange = extended ? Math.max(blockRange, 6.0) : blockRange;
      Vec3 look = entity.calculateViewVector(rots[1], rots[0]);
      Vec3 end = eyes.add(look.scale(entityRange));
      Entity pointedEntity = null;
      Vec3 hitVec = null;
      double d2 = d1;
      List<Entity> list = mc.level.getEntities(entity, entity.getBoundingBox().expandTowards(look.scale(entityRange)).inflate(1.0),
         candidate -> !candidate.isSpectator() && candidate.isPickable());
      for (Entity candidate : list) {
         AABB box = candidate.getBoundingBox().inflate(candidate.getPickRadius());
         var intercept = box.clip(eyes, end);
         if (box.contains(eyes)) {
            if (d2 >= 0.0) {
               pointedEntity = candidate;
               hitVec = intercept.orElse(eyes);
               d2 = 0.0;
            }
         } else if (intercept.isPresent()) {
            double distance = eyes.distanceTo(intercept.get());
            if (distance < d2 || d2 == 0.0) {
               if (candidate != entity.getVehicle()) {
                  pointedEntity = candidate;
                  hitVec = intercept.get();
                  d2 = distance;
               } else if (d2 == 0.0) {
                  pointedEntity = candidate;
                  hitVec = intercept.get();
               }
            }
         }
      }
      if (pointedEntity != null && extended && eyes.distanceTo(hitVec) > (ProtocolUtil.isOlderThanOrEqual1_8() ? i : i - 0.1F)) {
         return BlockHitResult.miss(hitVec, Direction.UP, BlockPos.containing(hitVec));
      }
      if (pointedEntity != null && (d2 < d1 || objectMouseOver.getType() == HitResult.Type.MISS)) return new EntityHitResult(pointedEntity, hitVec);
      return objectMouseOver;
   }

   public static float[] faceTrajectory(Entity target, boolean predict, float predictSize, float gravity, float velocity) {
      LocalPlayer player = mc.player;
      double posX = target.getX() + (predict ? (target.getX() - target.xo) * predictSize : 0.0) - (player.getX() + (predict ? player.getX() - player.xo : 0.0));
      double posY = target.getBoundingBox().minY + (predict ? (target.getBoundingBox().minY - target.yo) * predictSize : 0.0)
         + target.getEyeHeight() - 0.15 - (player.getBoundingBox().minY + (predict ? player.getY() - player.yo : 0.0)) - player.getEyeHeight();
      double posZ = target.getZ() + (predict ? (target.getZ() - target.zo) * predictSize : 0.0) - (player.getZ() + (predict ? player.getZ() - player.zo : 0.0));
      double posSqrt = Math.sqrt(posX * posX + posZ * posZ);
      velocity = Math.min((velocity * velocity + velocity * 2.0F) / 3.0F, 1.0F);
      float gravityModifier = 0.12F * gravity;
      return new float[]{(float)Math.toDegrees(Math.atan2(posZ, posX)) - 90.0F,
         (float)(-Math.toDegrees(Math.atan((velocity * velocity - Math.sqrt(velocity * velocity * velocity * velocity
            - gravityModifier * (gravityModifier * posSqrt * posSqrt + 2.0 * posY * velocity * velocity))) / (gravityModifier * posSqrt))))};
   }

   public static float[] faceTrajectory(Entity target, boolean predict, float predictSize) {
      return faceTrajectory(target, predict, predictSize, 0.03F, 0.0F);
   }

   public static Vec3 heuristics(Entity entity, Vec3 xyz) {
      double boxSize = 0.2;
      float margin = entity.getPickRadius();
      AABB box = entity.getBoundingBox();
      double minX = Mth.clamp(xyz.x - boxSize, box.minX - margin, box.maxX + margin);
      double minY = Mth.clamp(xyz.y - boxSize, box.minY - margin, box.maxY + margin);
      double minZ = Mth.clamp(xyz.z - boxSize, box.minZ - margin, box.maxZ + margin);
      double maxX = Mth.clamp(xyz.x + boxSize, box.minX - margin, box.maxX + margin);
      double maxY = Mth.clamp(xyz.y + boxSize, box.minY - margin, box.maxY + margin);
      double maxZ = Mth.clamp(xyz.z + boxSize, box.minZ - margin, box.maxZ + margin);
      return new Vec3(Mth.clamp(xyz.x + MathUtil.randomSin(), minX, maxX), Mth.clamp(xyz.y + MathUtil.randomSin(), minY, maxY), Mth.clamp(xyz.z + MathUtil.randomSin(), minZ, maxZ));
   }
}
