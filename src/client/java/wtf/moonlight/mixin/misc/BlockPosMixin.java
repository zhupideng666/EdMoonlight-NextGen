package wtf.moonlight.mixin.misc;

import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import wtf.moonlight.core.ext.BlockPosExt;

/** {@link BlockPosExt} is all default methods: this mixin only adds the interface at runtime. */
@Mixin(BlockPos.class)
public abstract class BlockPosMixin implements BlockPosExt {
}
