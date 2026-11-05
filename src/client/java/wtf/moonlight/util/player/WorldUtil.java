package wtf.moonlight.util.player;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * 1.8 World helpers that NextGen added directly to the 1.21.11 {@code Level} class.
 * 26.2 has no source patches, so they live here as static helpers.
 */
public final class WorldUtil {
    private WorldUtil() {
    }

    /** 1.8 World.getCollidingBoundingBoxes(entity, box): block collision boxes intersecting the box. */
    public static List<AABB> getCollidingBoundingBoxes(Level level, @Nullable Entity entity, AABB box) {
        List<AABB> boxes = new ArrayList<>();
        for (VoxelShape shape : level.getBlockCollisions(entity, box)) {
            for (AABB part : shape.toAabbs()) {
                if (part.intersects(box)) {
                    boxes.add(part);
                }
            }
        }
        return boxes;
    }

    /**
     * 1.8 World.rayTraceBlocks(start, end, stopOnLiquid, ignoreBlockWithoutBoundingBox, returnLastUncollidableBlock).
     * Returns null on a miss unless returnLast is set (same as 1.8).
     */
    public static @Nullable BlockHitResult rayTraceBlocks(Level level, Vec3 start, Vec3 end, boolean stopOnLiquid, boolean ignoreNoBox, boolean returnLast) {
        BlockHitResult hit = level.clip(new ClipContext(start, end,
            ignoreNoBox ? ClipContext.Block.COLLIDER : ClipContext.Block.OUTLINE,
            stopOnLiquid ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE,
            CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS && !returnLast ? null : hit;
    }

    public static @Nullable BlockHitResult rayTraceBlocks(Level level, Vec3 start, Vec3 end) {
        return rayTraceBlocks(level, start, end, false, false, false);
    }
}
