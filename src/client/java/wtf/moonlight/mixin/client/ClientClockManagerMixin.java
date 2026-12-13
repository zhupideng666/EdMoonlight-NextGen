package wtf.moonlight.mixin.client;

import net.minecraft.client.ClientClockManager;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.WorldClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.module.impl.visual.MoonlightSky;

/** Moonlight: the client reads the overworld clock frozen at night (visual only, the server clock is untouched). */
@Mixin(ClientClockManager.class)
public abstract class ClientClockManagerMixin {
    @Inject(method = "getTotalTicks", at = @At("RETURN"), cancellable = true)
    private void ed$moonlightNight(Holder<WorldClock> definition, CallbackInfoReturnable<Long> cir) {
        long real = cir.getReturnValueJ();
        long forced = MoonlightSky.forcedTicks(definition, real);
        if (forced != real) {
            cir.setReturnValue(forced);
        }
    }
}
