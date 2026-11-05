package wtf.moonlight.core.ext;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * 1.8 MovingObjectPosition API on the common {@link HitResult} base.
 * BlockHitResult / EntityHitResult already declare getBlockPos/getDirection/getEntity, which override these.
 */
public interface HitResultExt {
    default BlockPos getBlockPos() {
        return BlockPos.containing(((HitResult) this).getLocation());
    }

    default Direction getDirection() {
        return Direction.UP;
    }

    default @Nullable Entity getEntity() {
        return null;
    }
}
