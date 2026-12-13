package wtf.moonlight.module.impl.combat.projectile;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Detached player movement simulation. The environment supplies surfaces and collision results;
 * no entity is moved and no game events are fired. States are cached so an interception solver
 * can revisit different flight times without repeating the same collision queries.
 */
public final class PlayerMovementSimulation {
   public static final int MAX_TICKS = 80;
   private static final double COLLISION_EPSILON = 1.0E-7;
   private static final double ZERO_SPEED = 0.003;

   public record Vector(double x, double y, double z) {
      public static final Vector ZERO = new Vector(0.0, 0.0, 0.0);

      public Vector {
         if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("Movement vectors must be finite");
         }
      }

      public Vector add(Vector other) {
         return new Vector(this.x + other.x, this.y + other.y, this.z + other.z);
      }

      public Vector scale(double scale) {
         return new Vector(this.x * scale, this.y * scale, this.z * scale);
      }

      private Vector lerp(Vector other, double fraction) {
         return new Vector(this.x + (other.x - this.x) * fraction,
            this.y + (other.y - this.y) * fraction, this.z + (other.z - this.z) * fraction);
      }
   }

  /** Velocity is the velocity before this tick's input acceleration, after the previous tick's drag. */
   public record State(Vector position, Vector velocity, boolean onGround) {
      public State {
         Objects.requireNonNull(position, "position");
         Objects.requireNonNull(velocity, "velocity");
      }
   }

  /** Ground horizontal retention is friction * 0.91; otherwise horizontalDrag is used directly. */
   public record Surface(double friction, double gravity, double verticalDrag, double horizontalDrag,
                         boolean fluid, boolean climbing, boolean flying) {
      public Surface {
         if (!Double.isFinite(friction) || friction < 0.0 || friction > 1.0
            || !Double.isFinite(gravity) || gravity < 0.0
            || !Double.isFinite(verticalDrag) || verticalDrag < 0.0 || verticalDrag > 1.0
            || !Double.isFinite(horizontalDrag) || horizontalDrag < 0.0 || horizontalDrag > 1.0) {
            throw new IllegalArgumentException("Invalid movement surface");
         }
      }
   }

   public record MoveResult(Vector movement, boolean onGround, boolean horizontalCollision, boolean verticalCollision) {
      public MoveResult {
         Objects.requireNonNull(movement, "movement");
      }
   }

   public interface Environment {
      Surface surface(State state);

  /** Resolve the supplied displacement at state.position, including support beneath stationary feet. */
      MoveResult move(State state, Vector desired);
   }

   public static final Surface NORMAL = new Surface(0.6, 0.08, 0.98, 0.91, false, false, false);
   public static final Environment FREE_SPACE = new Environment() {
      @Override
      public Surface surface(State state) {
         return NORMAL;
      }

      @Override
      public MoveResult move(State state, Vector desired) {
         return new MoveResult(desired, false, false, false);
      }
   };

  /** Explicit flat-world fallback for mathematical tests; live worlds should provide real collision shapes. */
   public static Environment flatGround(double floorY) {
      if (!Double.isFinite(floorY)) {
         throw new IllegalArgumentException("Floor must be finite");
      }
      return new Environment() {
         @Override
         public Surface surface(State state) {
            return NORMAL;
         }

         @Override
         public MoveResult move(State state, Vector desired) {
            double nextY = state.position.y + desired.y;
            boolean supported = desired.y <= 0.0 && state.position.y >= floorY - COLLISION_EPSILON
               && nextY <= floorY + COLLISION_EPSILON;
            double dy = supported ? floorY - state.position.y : desired.y;
            return new MoveResult(new Vector(desired.x, dy, desired.z), supported, false,
               Math.abs(dy - desired.y) > COLLISION_EPSILON);
         }
      };
   }

   private final List<State> states = new ArrayList<>(MAX_TICKS + 1);
   private final Vector inputAcceleration;
   private final Environment environment;
   private final double initialInputFactor;

  /**
  * Input acceleration is inferred at the initial surface. It is rescaled on surface changes;
  * for ordinary ground to air this yields approximately the vanilla 0.1 to 0.02 input ratio.
  * A null environment means free space, never an implicit floor at the player's previous height.
  */
   public PlayerMovementSimulation(State initial, Vector inputAcceleration, Environment environment) {
      this.states.add(Objects.requireNonNull(initial, "initial"));
      this.inputAcceleration = Objects.requireNonNull(inputAcceleration, "inputAcceleration");
      this.environment = environment == null ? FREE_SPACE : environment;
      this.initialInputFactor = inputFactor(this.environment.surface(initial), initial.onGround);
   }

   public State stateAt(double ticks) {
      double time = Double.isNaN(ticks) ? 0.0 : Math.max(0.0, Math.min(MAX_TICKS, ticks));
      int whole = (int)Math.floor(time);
      double fraction = time - whole;
      int required = fraction > 0.0 ? whole + 1 : whole;
      while (this.states.size() <= required) {
         this.states.add(this.step(this.states.getLast()));
      }
      State before = this.states.get(whole);
      if (fraction == 0.0) {
         return before;
      }
      State after = this.states.get(whole + 1);
      return new State(before.position.lerp(after.position, fraction), before.velocity.lerp(after.velocity, fraction),
         before.onGround && after.onGround);
   }

   public int simulatedTicks() {
      return this.states.size() - 1;
   }

   private State step(State state) {
      Surface surface = Objects.requireNonNull(this.environment.surface(state), "surface");
      double retention = horizontalRetention(surface, state.onGround);
      double inputScale = inputFactor(surface, state.onGround) / this.initialInputFactor;
      double vx = stopTiny(state.velocity.x) + this.inputAcceleration.x * inputScale;
      double vy = stopTiny(state.velocity.y) + this.inputAcceleration.y;
      double vz = stopTiny(state.velocity.z) + this.inputAcceleration.z * inputScale;
      if (surface.climbing && !surface.flying) {
         vx = clamp(vx, -0.15, 0.15);
         vz = clamp(vz, -0.15, 0.15);
         vy = Math.max(vy, -0.15);
      }

      Vector desired = new Vector(vx, vy, vz);
      MoveResult moved = Objects.requireNonNull(this.environment.move(state, desired), "movement result");
      Vector actual = moved.movement;
  // Resolve each axis independently so a wall preserves motion parallel to its face.
      if (moved.horizontalCollision) {
         if (Math.abs(actual.x - vx) > COLLISION_EPSILON) vx = 0.0;
         if (Math.abs(actual.z - vz) > COLLISION_EPSILON) vz = 0.0;
      }
      if (moved.verticalCollision || moved.onGround && vy <= 0.0) {
         vy = 0.0;
      }
      if (surface.climbing && moved.horizontalCollision && !surface.flying) {
         vy = 0.2;
      }

      double nextY;
      if (surface.flying) {
         nextY = vy * surface.verticalDrag;
      } else if (surface.fluid) {
         nextY = vy * surface.verticalDrag - surface.gravity;
      } else {
         nextY = (vy - surface.gravity) * surface.verticalDrag;
      }
      Vector nextVelocity = new Vector(vx * retention, nextY, vz * retention);
      return new State(state.position.add(actual), nextVelocity, moved.onGround);
   }

   private static double horizontalRetention(Surface surface, boolean onGround) {
      return onGround && !surface.fluid && !surface.flying ? surface.friction * 0.91 : surface.horizontalDrag;
   }

   private static double inputFactor(Surface surface, boolean onGround) {
  // Water movement normally has lower equilibrium speed than walking; do not accelerate
  // out of water at its small drag merely because the original input was inferred on land.
      return Math.max(0.001, 1.0 - horizontalRetention(surface, onGround)) * (surface.fluid ? 0.5 : 1.0);
   }

   private static double stopTiny(double value) {
      return Math.abs(value) < ZERO_SPEED ? 0.0 : value;
   }

   private static double clamp(double value, double min, double max) {
      return Math.max(min, Math.min(max, value));
   }
}
