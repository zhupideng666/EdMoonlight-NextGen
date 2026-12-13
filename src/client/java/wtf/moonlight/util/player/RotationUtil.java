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
import com.google.common.base.Predicates;

public class RotationUtil implements InstanceAccess {
   public static float[] currentRotation = null;
   public static volatile float[] serverRotation = new float[0];
   public static float[] previousRotation = null;
   private static float[] returnRotationOrigin;
   private static float[] returnedRotation;
   public static MovementCorrection currentCorrection = MovementCorrection.OFF;
   private static boolean enabled;
   private static int keepLength;
   private static boolean smoothlyReset;
   private static boolean naturalReturn;
   private static float returnSpeed;
   private static float returnAcceleration;
   private static float returnYawVelocity;
   private static float returnPitchVelocity;
   private static final ThreadLocal<Integer> SERVER_CORRECTION = ThreadLocal.withInitial(() -> 0);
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
      "Slerp", "Adaptive Bezier", "Adaptive Slerp", "Sinusoidal", "Spring", "Cosine Interpolation", "Logarithmic Interpolation", "Elastic Spring", "Bezier", GrimRotation.MODE
   };

   public static boolean shouldRotate() {
      return currentRotation != null;
   }

   public static void beginServerCorrection() {
      SERVER_CORRECTION.set(SERVER_CORRECTION.get() + 1);
      resetRotation();
   }

   public static void endServerCorrection() {
      int depth = SERVER_CORRECTION.get() - 1;
      if (depth <= 0) SERVER_CORRECTION.remove();
      else SERVER_CORRECTION.set(depth);
   }

   public static boolean isServerCorrection() {
      return SERVER_CORRECTION.get() > 0;
   }

   public static void setRotation(float[] rotation) {
      setRotation(rotation, MovementCorrection.OFF);
   }

   public static void setRotation(float[] rotation, MovementCorrection correction) {
      naturalReturn = false;
      setExplicitRotation(applyGCDFix(serverRotation, rotation));
      currentCorrection = correction;
      smoothlyReset = false;
      enabled = true;
   }

   public static void setRotation(float[] rotation, MovementCorrection correction, int keepLength) {
      setRotation(rotation, correction, keepLength, true);
   }

   public static void setRotation(float[] rotation, MovementCorrection correction, int keepLength, boolean applyGCD) {
      naturalReturn = false;
      setExplicitRotation(applyGCD ? applyGCDFix(serverRotation, rotation) : rotation);
      currentCorrection = correction;
      smoothlyReset = false;
      RotationUtil.keepLength = keepLength;
      enabled = true;
   }

   public static void setRotation(float[] rotation, MovementCorrection correction, boolean applyGCD) {
      naturalReturn = false;
      setExplicitRotation(applyGCD ? applyGCDFix(serverRotation, rotation) : rotation);
      currentCorrection = correction;
      smoothlyReset = false;
      enabled = true;
   }

  /** Natural aim keeps its turn limits when it yields back to the player's camera. */
   public static void setNaturalRotation(float[] rotation, MovementCorrection correction, int keepLength,
                                         float speed, float acceleration) {
      setRotation(rotation, correction, keepLength, false);
      naturalReturn = true;
      returnSpeed = speed;
      returnAcceleration = acceleration;
      float[] base = serverRotation;
      returnYawVelocity = base.length < 2 ? 0.0F : Mth.wrapDegrees(rotation[0] - base[0]);
      returnPitchVelocity = base.length < 2 ? 0.0F : rotation[1] - base[1];
   }

   public static void releaseNaturalRotation() {
      if (naturalReturn) {
         enabled = false;
         keepLength = 0;
      }
   }

   public static void setRotation(
      float[] rotation,
      String mode,
      MovementCorrection correction,
      float minYawRotSpeed,
      float maxYawRotSpeed,
      float minPitchRotSpeed,
      float maxPitchRotSpeed,
      float bezierP0,
      float bezierP1,
      float bezierP2,
      float bezierP3,
      float bezierP4,
      float bezierP5,
      float bezierP6,
      float bezierP7,
      float elasticity,
      float dampingFactor,
      boolean smoothlyReset
   ) {
      naturalReturn = false;
      setExplicitRotation(smooth(
         serverRotation,
         rotation,
         mode,
         MathUtil.randomizeInt(minYawRotSpeed, maxYawRotSpeed),
         MathUtil.randomizeInt(minPitchRotSpeed, maxPitchRotSpeed),
         bezierP0,
         bezierP1,
         bezierP2,
         bezierP3,
         bezierP4,
         bezierP5,
         bezierP6,
         bezierP7,
         elasticity,
         dampingFactor
      ));
      currentCorrection = correction;
      RotationUtil.smoothlyReset = smoothlyReset;
      cachedMinYawRotSpeed = minYawRotSpeed;
      cachedMaxYawRotSpeed = maxYawRotSpeed;
      cachedMinPitchRotSpeed = minPitchRotSpeed;
      cachedMaxPitchRotSpeed = maxPitchRotSpeed;
      cachedMode = mode;
      RotationUtil.bezierP0 = bezierP0;
      RotationUtil.bezierP1 = bezierP1;
      RotationUtil.bezierP2 = bezierP2;
      RotationUtil.bezierP3 = bezierP3;
      RotationUtil.bezierP4 = bezierP4;
      RotationUtil.bezierP5 = bezierP5;
      RotationUtil.bezierP6 = bezierP6;
      RotationUtil.bezierP7 = bezierP7;
      RotationUtil.elasticity = elasticity;
      RotationUtil.dampingFactor = dampingFactor;
      enabled = true;
   }

   public static void setRotation(
      float[] rotation,
      String mode,
      MovementCorrection correction,
      float minYawRotSpeed,
      float maxYawRotSpeed,
      float minPitchRotSpeed,
      float maxPitchRotSpeed,
      float bezierP0,
      float bezierP1,
      float bezierP2,
      float bezierP3,
      float bezierP4,
      float bezierP5,
      float bezierP6,
      float bezierP7,
      float elasticity,
      float dampingFactor,
      int keepLength,
      boolean smoothlyReset
   ) {
      naturalReturn = false;
      setExplicitRotation(smooth(
         serverRotation,
         rotation,
         mode,
         MathUtil.randomizeInt(minYawRotSpeed, maxYawRotSpeed),
         MathUtil.randomizeInt(minPitchRotSpeed, maxPitchRotSpeed),
         bezierP0,
         bezierP1,
         bezierP2,
         bezierP3,
         bezierP4,
         bezierP5,
         bezierP6,
         bezierP7,
         elasticity,
         dampingFactor
      ));
      currentCorrection = correction;
      RotationUtil.smoothlyReset = smoothlyReset;
      cachedMinYawRotSpeed = minYawRotSpeed;
      cachedMaxYawRotSpeed = maxYawRotSpeed;
      cachedMinPitchRotSpeed = minPitchRotSpeed;
      cachedMaxPitchRotSpeed = maxPitchRotSpeed;
      cachedMode = mode;
      RotationUtil.bezierP0 = bezierP0;
      RotationUtil.bezierP1 = bezierP1;
      RotationUtil.bezierP2 = bezierP2;
      RotationUtil.bezierP3 = bezierP3;
      RotationUtil.bezierP4 = bezierP4;
      RotationUtil.bezierP5 = bezierP5;
      RotationUtil.bezierP6 = bezierP6;
      RotationUtil.bezierP7 = bezierP7;
      RotationUtil.elasticity = elasticity;
      RotationUtil.dampingFactor = dampingFactor;
      RotationUtil.keepLength = keepLength;
      enabled = true;
   }

  /**
  * 调用方自己已经按 mode 平滑好了这一 tick 的转头（还要拿它做放块射线）：原样发出去，只登记平滑参数，
  * 不再转的时候 smoothlyReset 用同一套参数转回视角（同上面那个重载的收尾）。
  */
   public static void setSmoothedRotation(
      float[] rotation,
      MovementCorrection correction,
      String mode,
      float minYawRotSpeed,
      float maxYawRotSpeed,
      float minPitchRotSpeed,
      float maxPitchRotSpeed,
      float bezierP0,
      float bezierP1,
      float bezierP2,
      float bezierP3,
      float bezierP4,
      float bezierP5,
      float bezierP6,
      float bezierP7,
      float elasticity,
      float dampingFactor,
      boolean smoothlyReset
   ) {
      naturalReturn = false;
      setExplicitRotation(rotation);
      currentCorrection = correction;
      RotationUtil.smoothlyReset = smoothlyReset;
      cachedMinYawRotSpeed = minYawRotSpeed;
      cachedMaxYawRotSpeed = maxYawRotSpeed;
      cachedMinPitchRotSpeed = minPitchRotSpeed;
      cachedMaxPitchRotSpeed = maxPitchRotSpeed;
      cachedMode = mode;
      RotationUtil.bezierP0 = bezierP0;
      RotationUtil.bezierP1 = bezierP1;
      RotationUtil.bezierP2 = bezierP2;
      RotationUtil.bezierP3 = bezierP3;
      RotationUtil.bezierP4 = bezierP4;
      RotationUtil.bezierP5 = bezierP5;
      RotationUtil.bezierP6 = bezierP6;
      RotationUtil.bezierP7 = bezierP7;
      RotationUtil.elasticity = elasticity;
      RotationUtil.dampingFactor = dampingFactor;
      enabled = true;
   }

   @EventTarget
   @EventPriority(-100)
   public void onTick(TickEvent event) {
      if (shouldRotate()) {
         keepLength--;
         if (keepLength <= 0) {
            enabled = false;
         }
      }
   }

   @EventTarget
   @EventPriority(-100)
   public void onRotationUpdate(UpdateEvent event) {
      if (naturalReturn) return; // The final UpdateEvent handler returns before input and travel.
      if (!enabled && currentRotation != null) {
         double distanceToPlayerRotation = getRotationDifference(currentRotation, new float[]{mc.player.yRot, mc.player.xRot});
         if (!smoothlyReset || distanceToPlayerRotation < 1.0) {
            resetRotation();
            return;
         }

         if (distanceToPlayerRotation > 0.0) {
            setReturningRotation(smooth(
               Objects.requireNonNullElse(currentRotation, serverRotation),
               new float[]{mc.player.yRot, mc.player.xRot},
               cachedMode,
               MathUtil.randomizeInt(cachedMinYawRotSpeed, cachedMaxYawRotSpeed),
               MathUtil.randomizeInt(cachedMinPitchRotSpeed, cachedMaxPitchRotSpeed),
               bezierP0,
               bezierP1,
               bezierP2,
               bezierP3,
               bezierP4,
               bezierP5,
               bezierP6,
               bezierP7,
               elasticity,
               dampingFactor
            ));
         }
      }
   }

   @EventTarget
   @EventPriority(Integer.MAX_VALUE)
   public void onNaturalReturn(UpdateEvent event) {
  // Choose the angle after the aim owners update, but before input, jumping and travel use it.
  // Changing it from PRE motion instead mixes old-yaw physics with new-yaw movement packets.
      movedWithRotation = false;
      if (naturalReturn && !enabled && currentRotation != null) returnNaturally();
   }

  /** Yaw that moved the player this tick (move fix / strafe), or null when the camera yaw moved it. */
   private static boolean movedWithRotation;
   private static float movedYaw;
   private static int lateChangeLogs;

  /**
  * Grim simulates this tick's movement with the yaw of this tick's movement packet. A module that changes the
  * rotation after travel (MotionEvent PRE, or two modules taking turns) would send a yaw the movement never used:
  * a Simulation setback on every turn. The yaw that moved the player is kept; the late pitch still goes out.
  * Called once from sendPosition before the rotation is read.
  */
   public static Float consumeMovementYaw() {
      if (!movedWithRotation) return null;
      movedWithRotation = false;
      float yaw = movedYaw;
      float[] current = currentRotation;
      if (current != null && current.length >= 2 && current[0] != yaw) {
         if (lateChangeLogs < 10) {
            lateChangeLogs++;
            Client.LOGGER.info("[Rotation] rotation changed after movement (moved {} -> sent {}); keeping the movement yaw",
               yaw, current[0]);
         }
  // Same owner as before: ownsRotation(old) stays true.
         setReturningRotation(new float[]{yaw, current[1]});
      }
      return yaw;
   }

   @EventTarget
   private void onMove(MoveInputEvent event) {
      if (currentCorrection == MovementCorrection.SILENT) {
         float yaw = currentRotation[0];
         MovementUtil.fixMovement(event, yaw);
      }
   }

   @EventTarget
   private void onStrafe(StrafeEvent event) {
      if (shouldRotate() && (currentCorrection == MovementCorrection.STRICT || currentCorrection == MovementCorrection.SILENT)) {
         event.setYaw(currentRotation[0]);
         movedWithRotation = true;
         movedYaw = currentRotation[0];
      }
   }

   @EventTarget
   private void onJump(JumpEvent event) {
      if (shouldRotate() && currentCorrection != MovementCorrection.OFF) {
         event.setYaw(currentRotation[0]);
      }
   }

   @EventTarget
   @EventPriority(-100)
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING && !event.isCancelled()
         && !isServerCorrection()
         && event.getPacket() instanceof ServerboundMovePlayerPacket packetPlayer) {
         if (currentRotation != null) {
  // 1.8: yaw/pitch set and rotating = true (a C04 becomes a C06). 26.2: the packet class decides what is
  // written, so a position-only / ground-only packet is replaced by its rotating variant.
            packetPlayer = withRotation(packetPlayer, currentRotation[0], currentRotation[1]);
            event.setPacket(packetPlayer);
         }
      }
   }

  /** Called after event buffers have drained: they may have changed the last submitted rotation. */
   public static net.minecraft.network.protocol.Packet<?> prepareDispatch(net.minecraft.network.protocol.Packet<?> packet) {
      float[] sent = serverRotation;
      if (!isServerCorrection() && currentRotation != null
         && packet instanceof ServerboundMovePlayerPacket move && move.hasRot && sent.length >= 2
         && move.yRot == sent[0] && move.xRot == sent[1]) {
         return move.hasPos
            ? new ServerboundMovePlayerPacket.Pos(move.x, move.y, move.z, move.onGround, move.horizontalCollision())
            : new ServerboundMovePlayerPacket.StatusOnly(move.onGround, move.horizontalCollision());
      }
      return packet;
   }

  /** Commit only the final, uncancelled packet; also covers NoEvent and buffered replay. */
   public static void onPacketDispatched(net.minecraft.network.protocol.Packet<?> packet) {
      if (packet instanceof ServerboundMovePlayerPacket move && move.hasRot) {
         GrimRotation.onRotationSent(serverRotation, move.yRot, move.xRot);
         serverRotation = new float[]{move.yRot, move.xRot};
      }
   }

   private static ServerboundMovePlayerPacket withRotation(ServerboundMovePlayerPacket packet, float yaw, float pitch) {
      if (packet.hasRot) {
         packet.yRot = yaw;
         packet.xRot = pitch;
         return packet;
      }

      if (packet.hasPos) {
         return new ServerboundMovePlayerPacket.PosRot(packet.x, packet.y, packet.z, yaw, pitch, packet.onGround, packet.horizontalCollision());
      }

      return new ServerboundMovePlayerPacket.Rot(yaw, pitch, packet.onGround, packet.horizontalCollision());
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      resetRotation();
      serverRotation = new float[0];
      GrimRotation.reset();
   }

   @EventTarget
   @EventPriority(-100)
   public void onMotion(MotionEvent event) {
      if (naturalReturn) {
         return;
      }
      if ((event.isPost() || !smoothlyReset) && currentRotation != null) {
         double distanceToPlayerRotation = getRotationDifference(currentRotation, new float[]{mc.player.yRot, mc.player.xRot});
         if (!enabled) {
            if (!smoothlyReset || distanceToPlayerRotation < 1.0) {
               resetRotation();
               return;
            }

            if (distanceToPlayerRotation > 0.0) {
               setReturningRotation(smooth(
                  Objects.requireNonNullElse(currentRotation, serverRotation),
                  new float[]{mc.player.yRot, mc.player.xRot},
                  cachedMode,
                  MathUtil.randomizeInt(cachedMinYawRotSpeed, cachedMaxYawRotSpeed),
                  MathUtil.randomizeInt(cachedMinPitchRotSpeed, cachedMaxPitchRotSpeed),
                  bezierP0,
                  bezierP1,
                  bezierP2,
                  bezierP3,
                  bezierP4,
                  bezierP5,
                  bezierP6,
                  bezierP7,
                  elasticity,
                  dampingFactor
               ));
            }
         }
      }
   }

  /** Internal return steps retain the explicit setter's owner without changing any old frame arrays. */
   public static boolean ownsRotation(float[] ownedRotation) {
      return ownedRotation != null && (currentRotation == ownedRotation
         || currentRotation == returnedRotation && returnRotationOrigin == ownedRotation);
   }

  /** Release only the caller's rotation, including its internal return; another module may have taken over. */
   public static void releaseRotation(float[] ownedRotation) {
      if (ownsRotation(ownedRotation)) resetRotation();
   }

   private static void setExplicitRotation(float[] rotation) {
      currentRotation = rotation;
      returnRotationOrigin = null;
      returnedRotation = null;
   }

   private static void setReturningRotation(float[] rotation) {
      if (currentRotation != returnedRotation) returnRotationOrigin = currentRotation;
      currentRotation = rotation;
      returnedRotation = rotation;
   }

   private static void resetRotation() {
      keepLength = 0;
      enabled = false;
      setExplicitRotation(null);
      currentCorrection = MovementCorrection.OFF;
      naturalReturn = false;
   }

   private static void returnNaturally() {
      float[] base = serverRotation.length >= 2 ? serverRotation : currentRotation;
      float yawError = Mth.wrapDegrees(mc.player.getYRot() - base[0]);
      float pitchError = mc.player.getXRot() - base[1];
      double step = sensitivityStep();
      if (Math.abs(yawError) <= step * 0.5 + 1.0E-4 && Math.abs(pitchError) <= step * 0.5 + 1.0E-4
         && Math.abs(returnYawVelocity) <= returnAcceleration && Math.abs(returnPitchVelocity) <= returnAcceleration * 0.75F) {
  // Align the camera's remaining fraction of a mouse count before releasing the spoof.
  // Keep yaw unwrapped so the next vanilla packet cannot jump by a whole revolution.
         mc.player.yRotO += base[0] - mc.player.getYRot();
         mc.player.xRotO += base[1] - mc.player.getXRot();
         mc.player.setYRot(base[0]);
         mc.player.setXRot(base[1]);
         resetRotation();
         return;
      }
      returnYawVelocity = approachTurn(returnYawVelocity, yawError, returnSpeed, returnAcceleration);
      returnPitchVelocity = approachTurn(returnPitchVelocity, pitchError, returnSpeed * 0.75F, returnAcceleration * 0.75F);
      setReturningRotation(applyGCDFix(base, new float[]{base[0] + returnYawVelocity, base[1] + returnPitchVelocity}));
  // Proportional easing can round to zero just outside the final half-count tolerance.
      if (currentRotation[0] == base[0] && Math.abs(yawError) > step * 0.5 && returnYawVelocity * yawError >= 0.0F)
         currentRotation[0] = applySensitivityCounts(base[0], yawError > 0.0F ? 1 : -1);
      if (currentRotation[1] == base[1] && Math.abs(pitchError) > step * 0.5 && returnPitchVelocity * pitchError >= 0.0F)
         currentRotation[1] = Mth.clamp(applySensitivityCounts(base[1], pitchError > 0.0F ? 1 : -1), -90.0F, 90.0F);
   }

   public static float approachTurn(float velocity, float error, float speed, float acceleration) {
      return approachTurn(velocity, error, speed, acceleration, 0.65F);
   }

   public static float approachTurn(float velocity, float error, float speed, float acceleration, float ease) {
  // Brake before reaching the target. Reversing direction must decelerate through zero;
  // resetting velocity or clipping the final step to the error bypasses the acceleration limit.
      float braking = (float)((Math.sqrt(acceleration * acceleration + 8.0 * acceleration * Math.abs(error)) - acceleration) * 0.5);
      float goal = Math.copySign(Math.min(speed, Math.min(Math.abs(error) * ease, braking)), error);
      return velocity + Mth.clamp(goal - velocity, -acceleration, acceleration);
   }

   public static float[] smooth(
      float[] currentRotation,
      float[] targetRotation,
      String mode,
      float hSpeed,
      float vSpeed,
      float bezierP0,
      float bezierP1,
      float bezierP2,
      float bezierP3,
      float bezierP4,
      float bezierP5,
      float bezierP6,
      float bezierP7,
      float elasticity,
      float dampingFactor
   ) {
      if (GrimRotation.MODE.equals(mode)) {
         return GrimRotation.step(currentRotation, targetRotation, hSpeed, vSpeed);
      }

      float[] result = new float[]{
         smooth(
            currentRotation[0],
            targetRotation[0],
            mode,
            hSpeed,
            bezierP0,
            bezierP1,
            bezierP2,
            bezierP3,
            bezierP4,
            bezierP5,
            bezierP6,
            bezierP7,
            elasticity,
            dampingFactor
         ),
         smooth(
            currentRotation[1],
            targetRotation[1],
            mode,
            vSpeed,
            bezierP0,
            bezierP1,
            bezierP2,
            bezierP3,
            bezierP4,
            bezierP5,
            bezierP6,
            bezierP7,
            elasticity,
            dampingFactor
         )
      };
      return applyGCDFix(currentRotation, result);
   }

   private static float smooth(
      float current,
      float target,
      String mode,
      float speed,
      float bezierP0,
      float bezierP1,
      float bezierP2,
      float bezierP3,
      float bezierP4,
      float bezierP5,
      float bezierP6,
      float bezierP7,
      float elasticity,
      float dampingFactor
   ) {
      speed /= 180.0F;
      switch (mode) {
         case "Slerp": {
            float delta = Mth.wrapDegrees(target - current);
            return current + delta * speed;
         }
         case "Adaptive Bezier": {
            float factor = (float)(
               Math.pow(1.0F - speed, 7.0) * bezierP0
                  + 7.0 * Math.pow(1.0F - speed, 6.0) * speed * bezierP1
                  + 21.0 * Math.pow(1.0F - speed, 5.0) * Math.pow(speed, 2.0) * bezierP2
                  + 35.0 * Math.pow(1.0F - speed, 4.0) * Math.pow(speed, 3.0) * bezierP3
                  + 35.0 * Math.pow(1.0F - speed, 3.0) * Math.pow(speed, 4.0) * bezierP4
                  + 21.0 * Math.pow(1.0F - speed, 2.0) * Math.pow(speed, 5.0) * bezierP5
                  + 7.0F * (1.0F - speed) * Math.pow(speed, 6.0) * bezierP6
                  + Math.pow(speed, 7.0) * bezierP7
            );
            float delta = Mth.wrapDegrees(target - current);
            float distance = Math.abs(delta);
            float deltaTime = Math.min(distance, factor);
            return current + deltaTime * Math.signum(delta);
         }
         case "Adaptive Slerp": {
            float delta = Mth.wrapDegrees(target - current);
            float distance = Math.abs(delta);
            double smoothFactor = Math.pow(distance, 2.0);
            float deltaTime = Math.min((float)smoothFactor * speed, distance);
            return current + deltaTime * Math.signum(delta);
         }
         case "Sinusoidal": {
            float delta = Mth.wrapDegrees(target - current);
            float factor = (float)Math.sin(speed * Math.PI / 2.0);
            return current + delta * factor;
         }
         case "Cosine Interpolation": {
            float delta = Mth.wrapDegrees(target - current);
            float factor = (float)((1.0 - Math.cos(Math.PI * speed)) * 0.5);
            return current + delta * factor;
         }
         case "Logarithmic Interpolation": {
            float delta = Mth.wrapDegrees(target - current);
            float factor = (float)Math.log(1.0F + speed);
            return current + delta * factor;
         }
         case "Elastic Spring": {
            float delta = Mth.wrapDegrees(target - current);
            float factor = (float)(Math.exp(-elasticity * speed) * Math.cos(dampingFactor * speed * Math.PI));
            return current + delta * factor;
         }
         case "Bezier": {
            float factor = (float)(
               Math.pow(1.0F - speed, 7.0) * bezierP0
                  + 7.0 * Math.pow(1.0F - speed, 6.0) * speed * bezierP1
                  + 21.0 * Math.pow(1.0F - speed, 5.0) * Math.pow(speed, 2.0) * bezierP2
                  + 35.0 * Math.pow(1.0F - speed, 4.0) * Math.pow(speed, 3.0) * bezierP3
                  + 35.0 * Math.pow(1.0F - speed, 3.0) * Math.pow(speed, 4.0) * bezierP4
                  + 21.0 * Math.pow(1.0F - speed, 2.0) * Math.pow(speed, 5.0) * bezierP5
                  + 7.0F * (1.0F - speed) * Math.pow(speed, 6.0) * bezierP6
                  + Math.pow(speed, 7.0) * bezierP7
            );
            return current + Mth.wrapDegrees(target - current) * factor;
         }
         default:
            return target;
      }
   }

   public static float[] applyGCDFix(float[] prevRotation, float[] currentRotation) {
      if (!validRotation(prevRotation)) {
         prevRotation = mc.player == null ? null : new float[]{mc.player.getYRot(), mc.player.getXRot()};
         if (!validRotation(prevRotation)) prevRotation = new float[]{0.0F, 0.0F};
      }
      float baseYaw = prevRotation[0];
      float basePitch = Mth.clamp(prevRotation[1], -90.0F, 90.0F);
      if (!validRotation(currentRotation)) return new float[]{baseYaw, basePitch};
      double gcd = sensitivityStep();
      if (!Double.isFinite(gcd) || gcd <= 0.0) return new float[]{baseYaw, basePitch};
  // Keep the sent yaw continuous across +/-180 and quantize the shortest turn.
      double yawDelta = Mth.wrapDegrees((double)currentRotation[0] - baseYaw);
      float targetPitch = Mth.clamp(currentRotation[1], -90.0F, 90.0F);
      float yaw = applySensitivityCounts(baseYaw, (int)Math.round(yawDelta / gcd));
      float pitch = applySensitivityCounts(basePitch, (int)Math.round((targetPitch - basePitch) / gcd));
      return new float[]{yaw, Mth.clamp(pitch, -90.0F, 90.0F)};
   }

   private static boolean validRotation(float[] rotation) {
      return rotation != null && rotation.length >= 2 && Float.isFinite(rotation[0]) && Float.isFinite(rotation[1]);
   }

   public static double sensitivityStep() {
      double f = mc.options.sensitivity().get() * 0.6F + 0.2F;
      return f * f * f * 8.0 * 0.15F;
   }

  /** Match MouseHandler.turnPlayer -> Entity.turn, including both float conversions. */
   public static float applySensitivityCounts(float angle, int counts) {
      double f = mc.options.sensitivity().get() * 0.6F + 0.2F;
      return angle + (float)(counts * (f * f * f * 8.0)) * 0.15F;
   }

   public static float getAngleDifference(float a, float b) {
      return Mth.wrapDegrees(a - b);
   }

   public static float[] getAngles(Entity entity) {
      if (entity == null) {
         return null;
      } else {
         LocalPlayer player = mc.player;
         double diffX = entity.getX() - player.getX();
         double diffY = entity.getY() + entity.getEyeHeight() / 5.0F * 3.0F - (player.getY() + player.getEyeHeight());
         double diffZ = entity.getZ() - player.getZ();
         double dist = (float)Math.sqrt(diffX * diffX + diffZ * diffZ);
         float yaw = (float)(Math.atan2(diffZ, diffX) * 180.0 / Math.PI) - 90.0F;
         float pitch = (float)(-(Math.atan2(diffY, dist) * 180.0 / Math.PI));
         return new float[]{
            player.yRot + Mth.wrapDegrees(yaw - player.yRot),
            player.xRot + Mth.wrapDegrees(pitch - player.xRot)
         };
      }
   }

   public static float oppositeYaw(float yaw) {
      Vector2f from = new Vector2f((float)mc.player.xOld, (float)mc.player.zOld);
      Vector2f to = new Vector2f((float)mc.player.getX(), (float)mc.player.getZ());
      Vector2f difference = new Vector2f(to.x - from.x, to.y - from.y);
      float x = difference.x;
      float z = difference.y;
      if (x != 0.0F && z != 0.0F) {
         yaw = (float)Math.toDegrees((Math.atan2(-x, z) + (Math.PI * 2.0)) % (Math.PI * 2.0));
      }

      return yaw - 180.0F;
   }

   public static float i(double n, double n2) {
      return (float)(Math.atan2(n - mc.player.getX(), n2 - mc.player.getZ()) * (float) (180.0 / Math.PI) * -1.0);
   }

   public static double distanceFromYaw(Entity entity) {
      return Math.abs(Mth.wrapDegrees(i(entity.getX(), entity.getZ()) - mc.player.yRot));
   }

   public static double getRotationDifference(float[] e) {
      return getRotationDifference(serverRotation, e);
   }

   public static double getRotationDifference(Vec3 e) {
      float[] entityRotation = getRotations(e.x, e.y, e.z);
      return getRotationDifference(entityRotation);
   }

   public static float getRotationDifference(Entity entity) {
      float[] target = getRotations(entity.getX(), entity.getY() + entity.getEyeHeight(), entity.getZ());
      return (float)Math.hypot(Math.abs(getAngleDifference(target[0], mc.player.yRot)), Math.abs(target[1] - mc.player.xRot));
   }

   public static float getRotationDifference(Entity entity, Entity entity2) {
      float[] target = getRotations(entity.getX(), entity.getY() + entity.getEyeHeight(), entity.getZ());
      float[] target2 = getRotations(entity2.getX(), entity2.getY() + entity2.getEyeHeight(), entity2.getZ());
      return (float)Math.hypot(Math.abs(getAngleDifference(target[0], target2[0])), Math.abs(target[1] - target2[1]));
   }

   public static float getRotationDifference(float[] a, float[] b) {
      return (float)Math.hypot(Math.abs(getAngleDifference(a[0], b[0])), Math.abs(a[1] - b[1]));
   }

   public static Vector2f calculate(Vec3 to) {
      return calculate(new Vector3d(mc.player.getX(), mc.player.getY(), mc.player.getZ()).add(0.0, mc.player.getEyeHeight(), 0.0), new Vector3d(to.x, to.y, to.z));
   }

   public static Vector2f calculate(Vector3d to) {
      return calculate(new Vector3d(mc.player.getX(), mc.player.getY(), mc.player.getZ()).add(0.0, mc.player.getEyeHeight(), 0.0), to);
   }

   public static Vector2f calculate(Vector3d position, Direction enumFacing) {
      double x = position.getX() + 0.5;
      double y = position.getY() + 0.5;
      double z = position.getZ() + 0.5;
      x += enumFacing.getStepX() * 0.5;
      y += enumFacing.getStepY() * 0.5;
      z += enumFacing.getStepZ() * 0.5;
      return calculate(new Vector3d(x, y, z));
   }

   public static Vector2f calculate(Vector3d from, Vector3d to) {
      Vector3d diff = to.subtract(from);
      double distance = Math.hypot(diff.getX(), diff.getZ());
      float yaw = (float)(Mth.atan2(diff.getZ(), diff.getX()) * 180.0F / (float)Math.PI) - 90.0F;
      float pitch = (float)(-(Mth.atan2(diff.getY(), distance) * 180.0F / (float)Math.PI));
      return new Vector2f(yaw, pitch);
   }

   public static HitResult rayTrace(float[] rot, double blockReachDistance, float partialTicks) {
      Vec3 vec3 = mc.player.getEyePosition(partialTicks);
      Vec3 vec31 = mc.player.getLookCustom(rot[0], rot[1]);
      Vec3 vec32 = vec3.add(vec31.x * blockReachDistance, vec31.y * blockReachDistance, vec31.z * blockReachDistance);
  // 1.8 returned null on a miss (callers then threw an NPE inside the event); 26.2 returns the MISS result
      return WorldUtil.rayTraceBlocks(mc.level, vec3, vec32, false, false, true);
   }

   public static HitResult rayTrace(double blockReachDistance, float partialTicks) {
      Vec3 vec3 = mc.player.getEyePosition(partialTicks);
      Vec3 vec31 = mc.player.getLookCustom(serverRotation[0], serverRotation[1]);
      Vec3 vec32 = vec3.add(vec31.x * blockReachDistance, vec31.y * blockReachDistance, vec31.z * blockReachDistance);
  // 1.8 returned null on a miss (callers then threw an NPE inside the event); 26.2 returns the MISS result
      return WorldUtil.rayTraceBlocks(mc.level, vec3, vec32, false, false, true);
   }

   public static float[] getRotations(double rotX, double rotY, double rotZ, double startX, double startY, double startZ) {
      double x = rotX - startX;
      double y = rotY - startY;
      double z = rotZ - startZ;
      double dist = (float)Math.sqrt(x * x + z * z);
      float yaw = (float)(Math.atan2(z, x) * 180.0 / Math.PI) - 90.0F;
      float pitch = (float)(-(Math.atan2(y, dist) * 180.0 / Math.PI));
      return new float[]{yaw, pitch};
   }

   public static float[] getRotations(double posX, double posY, double posZ) {
      return getRotations(posX, posY, posZ, mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(), mc.player.getZ());
   }

   public static float[] getRotations(Vec3 vec) {
      return getRotations(vec.x, vec.y, vec.z);
   }

   public static float[] getRotations(BlockPos blockPos) {
      return getRotations(
         blockPos.getX() + 0.5,
         blockPos.getY() + 0.5,
         blockPos.getZ() + 0.5,
         mc.player.getX(),
         mc.player.getY() + mc.player.getEyeHeight(),
         mc.player.getZ()
      );
   }

   public static Vec3 getNearestPointBB(Vec3 eye, AABB box) {
      double[] origin = new double[]{eye.x, eye.y, eye.z};
      double[] destMins = new double[]{box.minX, box.minY, box.minZ};
      double[] destMaxs = new double[]{box.maxX, box.maxY, box.maxZ};

      for (int i = 0; i < 3; i++) {
         if (origin[i] > destMaxs[i]) {
            origin[i] = destMaxs[i];
         } else if (origin[i] < destMins[i]) {
            origin[i] = destMins[i];
         }
      }

      return new Vec3(origin[0], origin[1], origin[2]);
   }

   public static Vec3 getBestHitVec(Entity entity) {
      Vec3 positionEyes = mc.player.getEyePosition(1.0F);
      AABB entityBoundingBox = entity.getBoundingBox();
      double ex = Mth.clamp(positionEyes.x, entityBoundingBox.minX, entityBoundingBox.maxX);
      double ey = Mth.clamp(positionEyes.y, entityBoundingBox.minY, entityBoundingBox.maxY);
      double ez = Mth.clamp(positionEyes.z, entityBoundingBox.minZ, entityBoundingBox.maxZ);
      return new Vec3(ex, ey, ez);
   }

   public static float getYaw(@NotNull BlockPos pos) {
      return getYaw(new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
   }

   public static float getYaw(@NotNull AbstractClientPlayer from, @NotNull Vec3 pos) {
      return from.yRot
         + Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(pos.z - from.getZ(), pos.x - from.getX())) - 90.0F - from.yRot);
   }

   public static float getYaw(@NotNull Vec3 pos) {
      return getYaw(mc.player, pos);
   }

   public static float getPitch(@NotNull BlockPos pos) {
      return getPitch(new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
   }

   public static float getPitch(@NotNull AbstractClientPlayer from, @NotNull Vec3 pos) {
      double diffX = pos.x - from.getX();
      double diffY = pos.y - (from.getY() + from.getEyeHeight());
      double diffZ = pos.z - from.getZ();
      double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);
      return from.xRot + Mth.wrapDegrees((float)(-Math.toDegrees(Math.atan2(diffY, diffXZ))) - from.xRot);
   }

   public static float getPitch(@NotNull Vec3 pos) {
      return getPitch(mc.player, pos);
   }

   public static HitResult rayCast(float[] rotation, double range) {
      return rayCast(rotation, range, MathUtil.partialTicks());
   }

   public static boolean isLookingAtEntity(float[] rotation, double range) {
      HitResult result = rayCast(rotation, range);
      return isLookingAtEntity(result == null ? null : result.getEntity(), rotation, range);
   }

   public static boolean isLookingAtEntity(Entity target, double range) {
      return isLookingAtEntity(target, serverRotation, range);
   }

   public static boolean isLookingAtEntity(Entity target, float[] rotations, double range) {
      return CombatRaycast.hitsTarget(target, rotations, range, false);
   }

   public static HitResult rayCast(float[] rots, double range, float partialTicks) {
      HitResult objectMouseOver = null;
      Entity entity = mc.getCameraEntity();
      if (entity != null && mc.level != null) {
         Entity pointedEntity = null;
  // 1.8 PlayerControllerMP.getBlockReachDistance: 4.5 (5 in creative)
         double d0 = mc.player.blockInteractionRange();
         objectMouseOver = rayTraceCustom(entity, d0, partialTicks, rots[0], rots[1]);
         double d1 = d0;
         Vec3 vec3 = entity.getEyePosition(partialTicks);
         boolean flag = false;
         MouseOverEvent mouseOverEvent = new MouseOverEvent(range);
         Client.INSTANCE.getEventManager().call(mouseOverEvent);
         double i = mouseOverEvent.getRange();
         if (mc.gameMode.getPlayerMode().isCreative()) {
            d0 = 6.0;
            d1 = 6.0;
         } else if (d0 > (ProtocolUtil.isOlderThanOrEqual1_8() ? 3.0 : 2.9)) {
            flag = true;
         }

         if (objectMouseOver != null) {
            d1 = objectMouseOver.getLocation().distanceTo(vec3);
         }

         Vec3 vec31 = entity.getLookCustom(serverRotation[0], serverRotation[1]);
         Vec3 vec32 = vec3.add(vec31.x * d0, vec31.y * d0, vec31.z * d0);
         Vec3 vec33 = null;
         float f = 1.0F;
         List<Entity> list = mc.level
            .getEntities(
               entity,
               entity.getBoundingBox().expandTowards(vec31.x * d0, vec31.y * d0, vec31.z * d0).inflate(f, f, f),
               candidate -> !candidate.isSpectator() && candidate.isPickable()
            );
         double d2 = d1;

         for (Entity entity1 : list) {
            float f1 = entity1.getPickRadius();
            AABB axisalignedbb = entity1.getBoundingBox().inflate(f1, f1, f1);
            java.util.Optional<Vec3> movingobjectposition = axisalignedbb.clip(vec3, vec32);
            if (axisalignedbb.contains(vec3)) {
               if (d2 >= 0.0) {
                  pointedEntity = entity1;
                  vec33 = movingobjectposition.orElse(vec3);
                  d2 = 0.0;
               }
            } else if (movingobjectposition.isPresent()) {
               double d3 = vec3.distanceTo(movingobjectposition.get());
               if (d3 < d2 || d2 == 0.0) {
                  if (entity1 != entity.getVehicle()) {
                     pointedEntity = entity1;
                     vec33 = movingobjectposition.get();
                     d2 = d3;
                  } else if (d2 == 0.0) {
                     pointedEntity = entity1;
                     vec33 = movingobjectposition.get();
                  }
               }
            }
         }

         if (pointedEntity != null && flag && vec3.distanceTo(vec33) > (ProtocolUtil.isOlderThanOrEqual1_8() ? i : i - 0.1F)) {
            pointedEntity = null;
            objectMouseOver = BlockHitResult.miss(vec33, Direction.UP, BlockPos.containing(vec33));
         }

         if (pointedEntity != null && (d2 < d1 || objectMouseOver == null)) {
            objectMouseOver = new EntityHitResult(pointedEntity, vec33);
         }
      }

      return objectMouseOver;
   }

  /** 1.8 Entity.rayTraceCustom(reach, partialTicks, yaw, pitch): rayTraceBlocks(eyes, end, false, false, true). */
   public static HitResult rayTraceCustom(Entity entity, double blockReachDistance, float partialTicks, float yaw, float pitch) {
      Vec3 vec3 = entity.getEyePosition(partialTicks);
      Vec3 vec31 = entity.getLookCustom(yaw, pitch);
      Vec3 vec32 = vec3.add(vec31.x * blockReachDistance, vec31.y * blockReachDistance, vec31.z * blockReachDistance);
      return WorldUtil.rayTraceBlocks(entity.level(), vec3, vec32, false, false, true);
   }

   public static float[] faceTrajectory(Entity target, boolean predict, float predictSize, float gravity, float velocity) {
      LocalPlayer player = mc.player;
      double posX = target.getX()
         + (predict ? (target.getX() - target.xo) * predictSize : 0.0)
         - (player.getX() + (predict ? player.getX() - player.xo : 0.0));
      double var10001 = predict ? (target.getBoundingBox().minY - target.yo) * predictSize : 0.0;
      double var10000 = target.getBoundingBox().minY + var10001 + target.getEyeHeight() - 0.15;
      double var10002 = predict ? player.getY() - player.yo : 0.0;
      double posY = var10000 - (player.getBoundingBox().minY + var10002) - player.getEyeHeight();
      double posZ = target.getZ()
         + (predict ? (target.getZ() - target.zo) * predictSize : 0.0)
         - (player.getZ() + (predict ? player.getZ() - player.zo : 0.0));
      double posSqrt = Math.sqrt(posX * posX + posZ * posZ);
      velocity = Math.min((velocity * velocity + velocity * 2.0F) / 3.0F, 1.0F);
      float gravityModifier = 0.12F * gravity;
      return new float[]{
         (float)Math.toDegrees(Math.atan2(posZ, posX)) - 90.0F,
         (float)(
            -Math.toDegrees(
               Math.atan(
                  (
                        velocity * velocity
                           - Math.sqrt(
                              velocity * velocity * velocity * velocity
                                 - gravityModifier * (gravityModifier * posSqrt * posSqrt + 2.0 * posY * velocity * velocity)
                           )
                     )
                     / (gravityModifier * posSqrt)
               )
            )
         )
      };
   }

   public static float[] faceTrajectory(Entity target, boolean predict, float predictSize) {
      float gravity = 0.03F;
      float velocity = 0.0F;
      return faceTrajectory(target, predict, predictSize, gravity, velocity);
   }

   public static Vec3 heuristics(Entity entity, Vec3 xyz) {
      double boxSize = 0.2;
      float f11 = entity.getPickRadius();
      double minX = Mth.clamp(xyz.x - boxSize, entity.getBoundingBox().minX - f11, entity.getBoundingBox().maxX + f11);
      double minY = Mth.clamp(xyz.y - boxSize, entity.getBoundingBox().minY - f11, entity.getBoundingBox().maxY + f11);
      double minZ = Mth.clamp(xyz.z - boxSize, entity.getBoundingBox().minZ - f11, entity.getBoundingBox().maxZ + f11);
      double maxX = Mth.clamp(xyz.x + boxSize, entity.getBoundingBox().minX - f11, entity.getBoundingBox().maxX + f11);
      double maxY = Mth.clamp(xyz.y + boxSize, entity.getBoundingBox().minY - f11, entity.getBoundingBox().maxY + f11);
      double maxZ = Mth.clamp(xyz.z + boxSize, entity.getBoundingBox().minZ - f11, entity.getBoundingBox().maxZ + f11);
  // 1.8 mutated xyz in place; Vec3 is immutable on 26.2, callers use the return value
      double x = Mth.clamp(xyz.x + MathUtil.randomSin(), minX, maxX);
      double y = Mth.clamp(xyz.y + MathUtil.randomSin(), minY, maxY);
      double z = Mth.clamp(xyz.z + MathUtil.randomSin(), minZ, maxZ);
      return new Vec3(x, y, z);
   }
}
