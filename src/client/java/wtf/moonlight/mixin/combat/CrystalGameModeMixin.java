package wtf.moonlight.mixin.combat;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.module.impl.combat.CrystalOptimizer;

/** CrystalOptimizer: keep a crystal once our hit breaks it (Marlow port, MIT); track crystal places. */
@Mixin(MultiPlayerGameMode.class)
public abstract class CrystalGameModeMixin {
    /** A hit on a crystal we already broke does nothing on the server: no attack packet for it. */
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void ed$crystalSkipKept(Player player, Entity entity, CallbackInfo ci) {
        if (entity instanceof EndCrystal) {
            CrystalOptimizer module = CrystalOptimizer.active();
            if (module != null && (module.keptCrystals().isHidden(entity) || module.blockManualHit())) {
                ci.cancel();
            }
        }
    }
    /** With crystals in hand, a click on obsidian / bedrock is a crystal click, not mining. */
    @Inject(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At("HEAD"), cancellable = true)
    private void ed$crystalNoBaseMining(net.minecraft.core.BlockPos pos, net.minecraft.core.Direction direction, CallbackInfoReturnable<Boolean> cir) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null && module.blockBaseMining(pos)) {
            cir.setReturnValue(false);
        }
    }
    @Inject(method = "attack", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/player/Player;attack(Lnet/minecraft/world/entity/Entity;)V", shift = At.Shift.AFTER))
    private void ed$crystalAttacked(Player player, Entity entity, CallbackInfo ci) {
        if (entity instanceof EndCrystal crystal) {
            CrystalOptimizer module = CrystalOptimizer.active();
            if (module != null) {
                module.onCrystalAttacked(crystal);
            }
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void ed$crystalUseHead(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null && module.blockUseItemOn(hand, hit)) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void ed$crystalUseReturn(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        CrystalOptimizer module = CrystalOptimizer.active();
        if (module != null) {
            module.onUseItemOn(hand, hit, cir.getReturnValue());
        }
    }
}
