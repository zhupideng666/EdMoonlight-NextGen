package wtf.moonlight.mixin.combat;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.module.impl.combat.HitFlick;

/** HitFlick: marks attacks made by a click (manual, AimAssist, AutoClicker) apart from other gameMode.attack callers. */
@Mixin(Minecraft.class)
public abstract class HitFlickMinecraftMixin {
    @Inject(method = "startAttack", at = @At("HEAD"))
    private void ed$hitFlickAttackStart(CallbackInfoReturnable<Boolean> cir) {
        HitFlick.manualAttack++;
    }

    @Inject(method = "startAttack", at = @At("RETURN"))
    private void ed$hitFlickAttackEnd(CallbackInfoReturnable<Boolean> cir) {
        HitFlick.manualAttack = Math.max(0, HitFlick.manualAttack - 1);
    }
}
