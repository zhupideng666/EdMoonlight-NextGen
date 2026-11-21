package wtf.moonlight.mixin.combat;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.module.impl.combat.AnchorOptimizer;

/** AnchorOptimizer: sees respawn anchor place / charge / explode clicks. */
@Mixin(MultiPlayerGameMode.class)
public abstract class AnchorGameModeMixin {
    @Inject(method = "useItemOn", at = @At("HEAD"))
    private void ed$anchorUseHead(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        AnchorOptimizer module = AnchorOptimizer.active();
        if (module != null) {
            module.beforeUseItemOn(hand, hit);
        }
    }

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void ed$anchorUseReturn(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        AnchorOptimizer module = AnchorOptimizer.active();
        if (module != null) {
            module.afterUseItemOn(hit, cir.getReturnValue());
        }
    }
}
