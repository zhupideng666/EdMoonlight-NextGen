package wtf.moonlight.core.ext;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;

/**
 * 1.8 client members on {@link Entity} (injected into the game class by Loom interface injection,
 * implemented by {@code wtf.moonlight.mixin.entity.EntityMixin}).
 * Mixins cannot add fields that are visible at compile time, so per-entity state lives in {@link Data} ({@code ed()}).
 */
public interface EntityExt {
    /** Per-entity client state (1.8 Entity / EntityLivingBase fields). */
    final class Data {
        /** Client-created visual effect; never a gameplay or combat target. */
        public boolean clientVisual;
        public double lastLastTickPosX, lastLastTickPosY, lastLastTickPosZ;
        // tick counters of the 1.8 client (Entity / World.updateEntity)
        public int ticksSinceVelocity, ticksSincePlayerVelocity, ticksSinceTeleport;
        public int offGroundTicks, onGroundTicks;
        // head pitch used for rendering (silent rotations show the server-side pitch)
        public float rotationPitchHead, prevRotationPitchHead;
        private ContinualAnimation healthAnimation;

        /** HUD health bar animation (created on first use: most entities never show one). */
        public ContinualAnimation healthAnimation() {
            ContinualAnimation a = this.healthAnimation;
            if (a == null) {
                this.healthAnimation = a = new ContinualAnimation();
            }
            return a;
        }
    }

    default Data ed() {
        throw new AssertionError("EntityMixin not applied");
    }

    /** 1.8 getLookCustom(yaw, pitch). */
    default Vec3 getLookCustom(float yaw, float pitch) {
        return ((Entity) this).calculateViewVector(pitch, yaw);
    }

    /** 1.8 rayTraceCustom(range, yaw, pitch): block ray from the eyes. */
    default HitResult rayTraceCustom(double range, float yaw, float pitch) {
        Entity self = (Entity) this;
        Vec3 eye = self.getEyePosition(1.0F);
        Vec3 look = this.getLookCustom(yaw, pitch);
        Vec3 end = eye.add(look.x * range, look.y * range, look.z * range);
        return self.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, self));
    }

    /** 1.8 Entity.isInWeb (cobweb and other blocks that slow movement this tick). */
    default boolean isInWeb() {
        return ((Entity) this).stuckSpeedMultiplier.lengthSqr() > 1.0E-7;
    }

    /** 1.8 "isInWeb = false" (NoWeb). */
    default void setInWeb(boolean inWeb) {
        if (!inWeb) {
            ((Entity) this).stuckSpeedMultiplier = Vec3.ZERO;
        }
    }

    /** 1.8 "stepHeight = h" (step height is an attribute since 1.20.5). */
    default void setStepHeight(float height) {
        if (this instanceof net.minecraft.world.entity.LivingEntity living) {
            var attribute = living.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT);
            if (attribute != null) {
                attribute.setBaseValue(height);
            }
        }
    }
}
