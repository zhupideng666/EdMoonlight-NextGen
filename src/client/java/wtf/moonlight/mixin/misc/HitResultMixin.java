package wtf.moonlight.mixin.misc;

import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import wtf.moonlight.core.ext.HitResultExt;

/** {@link HitResultExt} is all default methods: this mixin only adds the interface at runtime. */
@Mixin(HitResult.class)
public abstract class HitResultMixin implements HitResultExt {
}
