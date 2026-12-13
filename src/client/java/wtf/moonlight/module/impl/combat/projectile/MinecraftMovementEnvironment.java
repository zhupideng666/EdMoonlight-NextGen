package wtf.moonlight.module.impl.combat.projectile;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.Environment;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.MoveResult;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.State;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.Surface;
import wtf.moonlight.module.impl.combat.projectile.PlayerMovementSimulation.Vector;

/** Collision and surface queries for a detached simulation; never invokes entity movement or travel. */
public final class MinecraftMovementEnvironment implements Environment {
   private static final double EPSILON = 1.0E-7;
  // Relative move packets quantize feet by 1/4096. Interpolation and translated
  // protocols can leave a slightly larger difference from the real block top.
   private static final double SUPPORT_PROBE = 1.0 / 32.0;
   private static final Vec3 PROBE_DOWN = new Vec3(0.0, -SUPPORT_PROBE, 0.0);
   private final Player player;
   private final Level level;
   private final AABB relativeBox;
   private final double stepHeight;
   private final double gravity;
   private final boolean flying;
   private final boolean slowFalling;
   private final boolean levitating;
   private final boolean crouching;
   private double quality = 1.0;

   public MinecraftMovementEnvironment(Player player) {
      this.player = player;
      this.level = player.level();
  // Preserve custom dimensions and poses rather than substituting a standing 0.6 x 1.8 box.
      AABB currentBox = player.getBoundingBox();
      this.relativeBox = new AABB(currentBox.minX - player.getX(), 0.0, currentBox.minZ - player.getZ(),
         currentBox.maxX - player.getX(), currentBox.getYsize(), currentBox.maxZ - player.getZ());
      this.stepHeight = Math.max(0.0, player.maxUpStep());
      this.gravity = Math.max(0.0, player.getGravity());
      this.flying = player.getAbilities().flying || player.isNoGravity();
      this.slowFalling = player.hasEffect(MobEffects.SLOW_FALLING);
      this.levitating = player.hasEffect(MobEffects.LEVITATION);
      this.crouching = player.isShiftKeyDown() || player.isCrouching();
      if (this.flying) this.quality = 0.6;
      if (this.levitating) this.quality = Math.min(this.quality, 0.35);
      if (player.isFallFlying()) this.quality = Math.min(this.quality, 0.2);
      if (player.isPassenger()) this.quality = Math.min(this.quality, 0.1);
   }

  /** Reduced when unsupported movement or an unloaded area is encountered during prediction. */
   public double quality() {
      return this.quality;
   }

   public boolean grounded(Vector feet) {
      AABB box = this.boxAt(feet);
      if (!this.loaded(box.expandTowards(PROBE_DOWN))) return false;
      return Double.isFinite(this.supportHeight(box, SUPPORT_PROBE));
   }

  /** Correct only a small network foot-height error against a real supporting shape. */
   public Vector snapToSupport(Vector feet) {
      AABB box = this.boxAt(feet);
      if (!this.loaded(box.expandTowards(PROBE_DOWN))) return feet;
      double top = this.supportHeight(box, SUPPORT_PROBE);
      return Double.isFinite(top) ? new Vector(feet.x(), top, feet.z()) : feet;
   }

   @Override
   public Surface surface(State state) {
      AABB box = this.boxAt(state.position());
      if (!this.loaded(box)) return PlayerMovementSimulation.NORMAL;
      BlockPos feet = BlockPos.containing(state.position().x(), state.position().y() + EPSILON, state.position().z());
      BlockPos below = BlockPos.containing(state.position().x(), state.position().y() - 0.500001, state.position().z());
      BlockState block = this.level.getBlockState(feet);
      double friction = this.level.getBlockState(below).getBlock().getFriction();
      boolean climbing = block.is(BlockTags.CLIMBABLE);
      boolean water = false;
      boolean lava = false;
  // Feet and the lower body catch shallow fluid and partial submersion at a block boundary.
      for (double dy : new double[]{0.001, Math.min(0.6, box.getYsize() * 0.5)}) {
         BlockPos sample = BlockPos.containing(state.position().x(), state.position().y() + dy, state.position().z());
         FluidState fluid = this.level.getFluidState(sample);
         if (sample.getY() + fluid.getHeight(this.level, sample) > state.position().y() + dy) {
            water |= fluid.is(FluidTags.WATER);
            lava |= fluid.is(FluidTags.LAVA);
         }
      }
      boolean noGravity = this.flying || this.levitating;
      double currentGravity = this.slowFalling && state.velocity().y() <= 0.0 ? Math.min(this.gravity, 0.01) : this.gravity;
      if (climbing) this.quality = Math.min(this.quality, 0.65);
      if (water) {
  // Currents, swim input and depth strider are not observable from remote player input.
         this.quality = Math.min(this.quality, 0.65);
         return new Surface(friction, currentGravity / 16.0, 0.8, this.player.isSprinting() ? 0.9 : 0.8, true, climbing, noGravity);
      }
      if (lava) {
         this.quality = Math.min(this.quality, 0.45);
         return new Surface(friction, currentGravity / 4.0, 0.5, 0.5, true, climbing, noGravity);
      }
      return new Surface(friction, currentGravity, 0.98, 0.91, false, climbing, noGravity);
   }

   @Override
   public MoveResult move(State state, Vector desired) {
      AABB box = this.boxAt(state.position());
      Vec3 original = new Vec3(desired.x(), desired.y(), desired.z());
      Vec3 movement = this.limitToBorder(box, original);
      AABB swept = box.expandTowards(movement).expandTowards(0.0, this.stepHeight, 0.0)
         .expandTowards(PROBE_DOWN);
      if (!this.loaded(swept)) {
  // Collision data is unavailable: freeze instead of walking through an invented empty chunk.
         return new MoveResult(Vector.ZERO, state.onGround(), desired.x() != 0.0 || desired.z() != 0.0, desired.y() != 0.0);
      }

      if (state.onGround() && original.y <= 0.0 && this.crouching && !this.flying) {
         movement = this.backOffLedge(box, movement);
      }

  // Starting a downward collision inside the floor does not clip in vanilla's
  // collider. Resolve the small packet-height error before querying movement.
      double baseY = 0.0;
      if (state.onGround() && original.y <= 0.0) {
         double support = this.supportHeight(box, SUPPORT_PROBE);
         if (Double.isFinite(support)) {
            baseY = support - box.minY;
            box = box.move(0.0, baseY, 0.0);
         }
      }

      Vec3 adjusted = this.collide(box, movement);
      boolean collidedHorizontally = differs(movement.x, adjusted.x) || differs(movement.z, adjusted.z);
      boolean collidedVertically = differs(movement.y, adjusted.y);
      boolean canStep = state.onGround() || collidedVertically && movement.y < 0.0;
      boolean stepped = false;
      if (this.stepHeight > 0.0 && canStep && collidedHorizontally) {
         Vec3 step = this.collide(box, new Vec3(movement.x, this.stepHeight, movement.z));
         Vec3 up = this.collide(box.expandTowards(movement.x, 0.0, movement.z), new Vec3(0.0, this.stepHeight, 0.0));
         Vec3 across = this.collide(box.move(up), new Vec3(movement.x, 0.0, movement.z)).add(up);
         if (up.y < this.stepHeight && across.horizontalDistanceSqr() > step.horizontalDistanceSqr()) {
            step = across;
         }
         if (step.horizontalDistanceSqr() > adjusted.horizontalDistanceSqr() + EPSILON) {
            Vec3 down = this.collide(box.move(step), new Vec3(0.0, movement.y - step.y, 0.0));
            adjusted = step.add(down);
            stepped = true;
         }
      }

      AABB destination = box.move(adjusted);
      double support = original.y <= 0.0 ? this.supportHeight(destination, SUPPORT_PROBE) : Double.NaN;
      boolean grounded = Double.isFinite(support);
      if (grounded) adjusted = adjusted.add(0.0, support - destination.minY, 0.0);
      adjusted = adjusted.add(0.0, baseY, 0.0);
      boolean horizontalCollision = differs(original.x, adjusted.x) || differs(original.z, adjusted.z);
  // A step changes foot height intentionally; it is not a ceiling hit that cancels vertical velocity.
      boolean verticalCollision = !stepped && differs(original.y, adjusted.y);
      return new MoveResult(new Vector(adjusted.x, adjusted.y, adjusted.z), grounded, horizontalCollision, verticalCollision);
   }

   private AABB boxAt(Vector feet) {
      return this.relativeBox.move(feet.x(), feet.y(), feet.z());
   }

   private Vec3 collide(AABB box, Vec3 movement) {
      return movement.lengthSqr() == 0.0 ? movement
         : Entity.collideBoundingBox(this.player, movement, box, this.level, List.of());
   }

   private double supportHeight(AABB box, double downDistance) {
      AABB feetBand = new AABB(box.minX + EPSILON, box.minY - downDistance - EPSILON, box.minZ + EPSILON,
         box.maxX - EPSILON, box.minY + SUPPORT_PROBE + EPSILON, box.maxZ - EPSILON);
      double highest = Double.NaN;
      for (VoxelShape shape : this.level.getBlockCollisions(this.player, feetBand)) {
         for (AABB part : shape.toAabbs()) {
            if (part.maxX <= feetBand.minX || part.minX >= feetBand.maxX
               || part.maxZ <= feetBand.minZ || part.minZ >= feetBand.maxZ
               || part.maxY < box.minY - downDistance - EPSILON || part.maxY > box.minY + SUPPORT_PROBE + EPSILON) continue;
            if (!Double.isFinite(highest) || part.maxY > highest) highest = part.maxY;
         }
      }
      return highest;
   }

   private Vec3 backOffLedge(AABB box, Vec3 movement) {
      double x = movement.x;
      double z = movement.z;
      double down = Math.max(SUPPORT_PROBE, this.stepHeight);
      int tries = 0;
      while (x != 0.0 && !Double.isFinite(this.supportHeight(box.move(x, 0.0, 0.0), down))) {
         x = Math.abs(x) <= 0.05 || ++tries > 128 ? 0.0 : x - Math.copySign(0.05, x);
      }
      tries = 0;
      while (z != 0.0 && !Double.isFinite(this.supportHeight(box.move(0.0, 0.0, z), down))) {
         z = Math.abs(z) <= 0.05 || ++tries > 128 ? 0.0 : z - Math.copySign(0.05, z);
      }
      tries = 0;
      while (x != 0.0 && z != 0.0 && !Double.isFinite(this.supportHeight(box.move(x, 0.0, z), down))) {
         if (++tries > 128) {
            x = 0.0;
            z = 0.0;
         } else {
            x = Math.abs(x) <= 0.05 ? 0.0 : x - Math.copySign(0.05, x);
            z = Math.abs(z) <= 0.05 ? 0.0 : z - Math.copySign(0.05, z);
         }
      }
      return new Vec3(x, movement.y, z);
   }

   private Vec3 limitToBorder(AABB box, Vec3 movement) {
      WorldBorder border = this.level.getWorldBorder();
      double x = movement.x > 0.0 ? Math.min(movement.x, Math.max(0.0, border.getMaxX() - box.maxX))
         : Math.max(movement.x, Math.min(0.0, border.getMinX() - box.minX));
      double z = movement.z > 0.0 ? Math.min(movement.z, Math.max(0.0, border.getMaxZ() - box.maxZ))
         : Math.max(movement.z, Math.min(0.0, border.getMinZ() - box.minZ));
      return new Vec3(x, movement.y, z);
   }

   private boolean loaded(AABB area) {
      int minX = ((int)Math.floor(area.minX)) >> 4;
      int maxX = ((int)Math.floor(area.maxX - EPSILON)) >> 4;
      int minZ = ((int)Math.floor(area.minZ)) >> 4;
      int maxZ = ((int)Math.floor(area.maxZ - EPSILON)) >> 4;
  // Keep malformed or extreme network motion from causing an unbounded chunk query.
      if (maxX - minX > 8 || maxZ - minZ > 8) {
         this.quality = 0.0;
         return false;
      }
      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            if (!this.level.hasChunk(x, z)) {
               this.quality = 0.0;
               return false;
            }
         }
      }
      return true;
   }

   private static boolean differs(double first, double second) {
      return Math.abs(first - second) > EPSILON;
   }
}
