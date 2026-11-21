package wtf.moonlight.mixin.combat;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.module.impl.combat.CrystalOptimizer;
import wtf.moonlight.module.impl.combat.crystal.SequencedLevel;

/** CrystalOptimizer: block sequence for kept crystals, release on ack, hide kept crystals from rendering (Marlow port, MIT). */
@Mixin(ClientLevel.class)
public abstract class CrystalClientLevelMixin implements SequencedLevel {
    @Shadow @Final private BlockStatePredictionHandler blockStatePredictionHandler;

    @Override
    public int ed$blockSequence() {
        return this.blockStatePredictionHandler.currentSequence();
    }

    @Inject(method = "entitiesForRendering", at = @At("RETURN"), cancellable = true)
    private void ed$hideKeptCrystals(CallbackInfoReturnable<Iterable<Entity>> cir) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null && !module.keepRender()) {
            cir.setReturnValue(module.keptCrystals().hide(cir.getReturnValue()));
        }
    }

    @Inject(method = "handleBlockChangedAck", at = @At("HEAD"))
    private void ed$releaseKeptCrystals(int sequence, CallbackInfo ci) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null) {
            module.keptCrystals().acknowledged(sequence);
        }
    }
}
