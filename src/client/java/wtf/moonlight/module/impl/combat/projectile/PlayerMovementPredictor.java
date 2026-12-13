package wtf.moonlight.module.impl.combat.projectile;

import java.util.Objects;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.Environment;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.State;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.Surface;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.Vector;

/** Builds movement seeds from network observations without changing the observed player. */
public final class PlayerMovementPredictor {
   private PlayerMovementPredictor() {
   }

   public static PlayerMovementSimulation fromTrack(MotionTracker.Track track, int maxStall, Environment environment) {
      return create(track, maxStall, environment, null);
   }

   public static PlayerMovementSimulation forPlayer(Player player, MotionTracker.Track track, int maxStall,
                                                    MinecraftMovementEnvironment environment) {
      return create(track, maxStall, environment, Objects.requireNonNull(player, "player"));
   }

   private static PlayerMovementSimulation create(MotionTracker.Track track, int maxStall, Environment environment, Player player) {
      Objects.requireNonNull(track, "track");
      Environment world = environment == null ? PlayerMovementSimulation.FREE_SPACE : environment;
      double[] position = track.pos();
      Vector feet = new Vector(position[0], position[1], position[2]);
      Segment recent = segment(track, track.latestPositionBack());
      int overdue = Math.max(0, track.positionAgeTicks - (track.updateInterval() - 1));
  // On the ground an overdue update means the player stopped: friction halves speed every tick and
  // 1.8 servers skip moves under 0.125 blocks, so the last steps before a stop never arrive. Coasting
  // on the old velocity here aimed ahead of players who were standing still. Airborne stays extrapolated.
      boolean stopped = track.positionAgeTicks > Math.max(0, maxStall) || overdue > 0 && track.onGround();
      boolean coasting = overdue > 0;
      double fade = coasting ? Math.pow(0.95, Math.min(overdue, Math.max(0, maxStall))) : 1.0;
  // The trailing stall starts at the latest real packet endpoint. A fixed four-tick
  // average can span a different number of batched packets and inflate this seed.
      Vector observed = stopped ? Vector.ZERO : coasting
         ? new Vector(recent.velocity.x() * fade, recent.velocity.y(), recent.velocity.z() * fade) : recent.velocity;
  // A landing can update the ground flag without changing the packet position.
  // Do not carry the old falling/jumping phase into an explicitly grounded stall.
      if (track.onGround() && track.positionAgeTicks > 0) observed = new Vector(observed.x(), 0.0, observed.z());
      boolean grounded = track.onGround() && observed.y() <= 0.03;
      if (environment instanceof MinecraftMovementEnvironment minecraft) {
         grounded = observed.y() <= 0.03 && minecraft.grounded(feet);
         if (grounded) feet = minecraft.snapToSupport(feet);
      }
      State observation = new State(feet, observed, grounded);
      Surface surface = world.surface(observation);
      double retention = retention(surface, grounded);
      double dy = observed.y();
      boolean changedPosition = Math.abs(dy) > 1.0E-5 || Math.hypot(recent.velocity.x(), recent.velocity.z()) > 1.0E-5;
      if (!stopped && !grounded && !surface.fluid() && !surface.flying() && recent.ticks > 1 && changedPosition) {
  // A batched packet contains the mean of several falling/jumping displacements.
  // Reconstruct the final displacement before applying the next tick's gravity.
         double drag = surface.verticalDrag();
         double n = recent.ticks;
         if (drag > 0.0 && drag < 0.999999) {
            double geometric = (1.0 - Math.pow(drag, n)) / (1.0 - drag);
            double fallOffset = surface.gravity() * drag / (1.0 - drag);
            dy = (dy + fallOffset) * n * Math.pow(drag, n - 1.0) / geometric - fallOffset;
         }
      }
      double nextY = grounded ? verticalAfterMove(0.0, surface) : verticalAfterMove(dy, surface);
      Vector velocity = new Vector(observed.x() * retention, nextY, observed.z() * retention);
      Vector acceleration = Vector.ZERO;
  // A normal two/three-tick packet interval is not evidence that input was released.
  // Once an update is actually overdue, retain only friction-decayed momentum.
      if (!stopped && !coasting && track.hurtTime < 8) {
         Segment previous = segment(track, recent.previousBack);
         double elapsed = Math.max(1.0, (recent.ticks + previous.ticks) * 0.5);
         double ax = (observed.x() - previous.velocity.x()) / elapsed;
         double az = (observed.z() - previous.velocity.z()) / elapsed;
         if (previous.ticks == 0 || track.positionAgeTicks > 0) {
            ax = 0.0;
            az = 0.0;
         }
  // Infer input independently of retained velocity. A large knockback therefore decays,
  // rather than becoming an unlimited movement command for the entire prediction.
         double ix = observed.x() * (1.0 - retention) + ax * retention;
         double iz = observed.z() * (1.0 - retention) + az * retention;
         double limit = inputLimit(player, surface, grounded);
         double length = Math.hypot(ix, iz);
         double scale = length > limit ? limit / length : 1.0;
         acceleration = new Vector(ix * scale, 0.0, iz * scale);
      }
      return new PlayerMovementSimulation(new State(feet, velocity, grounded), acceleration, world);
   }

  /** Local velocity is already after travel; use actual input when it is available. */
   public static PlayerMovementSimulation local(Player player) {
      Objects.requireNonNull(player, "player");
      MinecraftMovementEnvironment world = new MinecraftMovementEnvironment(player);
      Vector feet = new Vector(player.getX(), player.getY(), player.getZ());
      Vec3 delta = player.getDeltaMovement();
      Vector velocity = finite(delta) ? new Vector(delta.x, delta.y, delta.z) : Vector.ZERO;
      boolean grounded = player.onGround() && velocity.y() <= 0.0 && world.grounded(feet);
      if (grounded) feet = world.snapToSupport(feet);
      State initial = new State(feet, velocity, grounded);
      Surface surface = world.surface(initial);
      double inputX;
      double inputZ;
      boolean jump = false;
      if (player instanceof LocalPlayer local && local.input != null) {
         Vec2 movement = local.input.getMoveVector();
         double strafe = movement.x;
         double forward = movement.y;
         double magnitude = Math.hypot(strafe, forward);
         if (magnitude > 1.0) {
            strafe /= magnitude;
            forward /= magnitude;
         }
         double speed = inputLimit(player, surface, grounded) * 0.98;
         if (player.isUsingItem()) speed *= 0.2;
         if (player.isCrouching()) speed *= 0.3;
         double yaw = Math.toRadians(player.getYRot());
         inputX = (strafe * Math.cos(yaw) - forward * Math.sin(yaw)) * speed;
         inputZ = (forward * Math.cos(yaw) + strafe * Math.sin(yaw)) * speed;
         jump = local.input.keyPresses.jump() && grounded && !surface.fluid() && !surface.flying();
      } else {
  // Fallback for detached players: compare the observed displacement to retained motion.
         inputX = (player.getX() - player.xo) - velocity.x();
         inputZ = (player.getZ() - player.zo) - velocity.z();
         double length = Math.hypot(inputX, inputZ);
         double limit = inputLimit(player, surface, grounded);
         if (length > limit) {
            inputX *= limit / length;
            inputZ *= limit / length;
         }
      }
      if (jump) {
         double jumpPower = player.getAttributeValue(Attributes.JUMP_STRENGTH) + player.getJumpBoostPower();
         double vx = velocity.x();
         double vz = velocity.z();
         if (player.isSprinting()) {
            double yaw = Math.toRadians(player.getYRot());
            vx -= Math.sin(yaw) * 0.2;
            vz += Math.cos(yaw) * 0.2;
         }
         velocity = new Vector(vx, Math.max(velocity.y(), jumpPower), vz);
  // The pending jump starts at supported feet. The first travel uses ground friction;
  // collision movement then clears support and subsequent ticks use air input scaling.
         initial = new State(feet, velocity, true);
      }
      return new PlayerMovementSimulation(initial, new Vector(inputX, 0.0, inputZ), world);
   }

   private static double inputLimit(Player player, Surface surface, boolean grounded) {
      if (surface.fluid()) return 0.02;
      if (surface.flying()) return player == null ? 0.1 : player.getAbilities().getFlyingSpeed() * 2.0;
      if (!grounded) return player != null && player.isSprinting() ? 0.026 : 0.02;
      double movementSpeed = player == null ? 0.13 : Math.max(0.0, player.getAttributeValue(Attributes.MOVEMENT_SPEED));
  // Vanilla's friction-influenced input is proportional to 0.216 / slipperiness^3.
      return movementSpeed * 0.21600002 / Math.max(0.001, Math.pow(surface.friction(), 3.0));
   }

   private static double retention(Surface surface, boolean grounded) {
      return grounded && !surface.fluid() && !surface.flying() ? surface.friction() * 0.91 : surface.horizontalDrag();
   }

   private static double verticalAfterMove(double displacement, Surface surface) {
      if (surface.flying()) return displacement * surface.verticalDrag();
      return surface.fluid() ? displacement * surface.verticalDrag() - surface.gravity()
         : (displacement - surface.gravity()) * surface.verticalDrag();
   }

   private record Segment(Vector velocity, long ticks, int previousBack) {
   }

   private static Segment segment(MotionTracker.Track track, int back) {
      if (back < 0 || back + 1 >= track.size()) return new Segment(Vector.ZERO, 0, track.size());
      int current = index(track, back);
      int previousBack = back + 1;
      int previous = index(track, previousBack);
  // Skip repeated position snapshots preceding a batched movement packet, using their
  // earliest observation as the preceding endpoint rather than treating the burst as one tick.
      while (previousBack + 1 < track.size() && previousBack - back < 5) {
         int older = index(track, previousBack + 1);
         if (track.x[older] != track.x[previous] || track.y[older] != track.y[previous] || track.z[older] != track.z[previous]) break;
         previous = older;
         previousBack++;
      }
      long ticks = Math.max(1L, track.when[current] - track.when[previous]);
      return new Segment(new Vector((track.x[current] - track.x[previous]) / ticks,
         (track.y[current] - track.y[previous]) / ticks, (track.z[current] - track.z[previous]) / ticks), ticks, previousBack);
   }

   private static int index(MotionTracker.Track track, int back) {
      return Math.floorMod(track.head - back, MotionTracker.Track.CAP);
   }

   private static boolean finite(Vec3 vector) {
      return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
   }
}
