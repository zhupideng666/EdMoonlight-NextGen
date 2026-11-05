package wtf.moonlight.core.ext;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;

/** 1.8 BlockPos API on {@link BlockPos} (interface injection; BlockPosMixin only adds the interface). */
public interface BlockPosExt {
    /** 1.8 {@code new BlockPos(entity)}: constructors cannot be injected. */
    static BlockPos of(Entity entity) {
        return new BlockPos(Mth.floor(entity.getX()), Mth.floor(entity.getY()), Mth.floor(entity.getZ()));
    }

    private BlockPos self() {
        return (BlockPos) this;
    }

    default BlockPos offset(Direction facing) {
        return self().relative(facing);
    }

    default BlockPos offset(Direction facing, int distance) {
        return self().relative(facing, distance);
    }

    default BlockPos down() {
        return self().below();
    }

    default BlockPos down(int distance) {
        return self().below(distance);
    }

    default BlockPos up() {
        return self().above();
    }

    default BlockPos up(int distance) {
        return self().above(distance);
    }

    default boolean equalsBlockPos(BlockPos other) {
        BlockPos s = self();
        return other != null && s.getX() == other.getX() && s.getY() == other.getY() && s.getZ() == other.getZ();
    }

    default Block getBlock() {
        return Minecraft.getInstance().level.getBlockState(self()).getBlock();
    }

    /** 1.8 BlockPos.add(double, double, double). */
    default BlockPos add(double x, double y, double z) {
        BlockPos s = self();
        return BlockPos.containing(s.getX() + x, s.getY() + y, s.getZ() + z);
    }

    default BlockPos add(int x, int y, int z) {
        return self().offset(x, y, z);
    }
}
