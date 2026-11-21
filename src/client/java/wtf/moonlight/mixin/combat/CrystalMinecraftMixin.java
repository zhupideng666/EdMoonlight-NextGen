package wtf.moonlight.mixin.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.module.impl.combat.CrystalOptimizer;

/**
 * CrystalOptimizer: vanilla clicks on a kept crystal act on what is behind it (Marlow port, MIT), and the fill step runs
 * after vanilla handled this tick's clicks.
 */
@Mixin(Minecraft.class)
public abstract class CrystalMinecraftMixin {
    @Inject(method = "startAttack", at = @At("HEAD"))
    private void ed$crystalAttackStart(CallbackInfoReturnable<Boolean> cir) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null) {
            module.onAttackClick();
            module.pastKeptCrystal().attackStarted((Minecraft) (Object) this);
        }
    }

    @Inject(method = "startAttack", at = @At("RETURN"))
    private void ed$crystalAttackEnd(CallbackInfoReturnable<Boolean> cir) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null) {
            module.pastKeptCrystal().attackEnded((Minecraft) (Object) this);
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"))
    private void ed$crystalUseStart(CallbackInfo ci) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null) {
            module.pastKeptCrystal().useStarted((Minecraft) (Object) this);
        }
    }

    @ModifyVariable(method = "startUseItem", at = @At("STORE"), ordinal = 0)
    private ItemStack ed$crystalUseHand(ItemStack stack) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null) {
            module.pastKeptCrystal().handTried((Minecraft) (Object) this, stack);
        }
        return stack;
    }

    @Inject(method = "startUseItem", at = @At("RETURN"))
    private void ed$crystalUseEnd(CallbackInfo ci) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null) {
            module.pastKeptCrystal().useEnded((Minecraft) (Object) this);
        }
    }

    @Inject(method = "handleKeybinds", at = @At("RETURN"))
    private void ed$crystalFill(CallbackInfo ci) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null) {
            module.afterKeybinds();
        }
    }
}
