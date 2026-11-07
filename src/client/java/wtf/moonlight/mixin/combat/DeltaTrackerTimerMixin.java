package wtf.moonlight.mixin.combat;

import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.hook.Hooks;

/** 1.8 Minecraft.timer.timerSpeed (Timer module, tick base, Blink...): scales the game ticks per real millisecond. */
@Mixin(DeltaTracker.Timer.class)
public abstract class DeltaTrackerTimerMixin {
    @Shadow private float deltaTicks;

    @Inject(method = "advanceGameTime", at = @At(value = "FIELD", target = "Lnet/minecraft/client/DeltaTracker$Timer;deltaTicks:F",
        opcode = org.objectweb.asm.Opcodes.PUTFIELD, ordinal = 0, shift = At.Shift.AFTER))
    private void ed$timerSpeed(long currentMs, CallbackInfoReturnable<Integer> cir) {
        this.deltaTicks *= Hooks.handler().timerSpeed();
    }
}
