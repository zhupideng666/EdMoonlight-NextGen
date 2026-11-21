package wtf.moonlight.mixin.visual;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.accessory.AccessoryLayer;
import wtf.moonlight.hook.Hooks;

/** Accessories: records what AccessoryLayer needs (local player, Lunar cape, hidden helmet) on the render state. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void ed$accessories(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        AccessoryLayer.extract(entity, state, partialTicks);
    }

    @Inject(method = "getArmPose(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;", at = @At("HEAD"), cancellable = true)
    private static void ed$legacyBlockPose(Avatar avatar, ItemStack stack, InteractionHand hand,
                                           CallbackInfoReturnable<HumanoidModel.ArmPose> cir) {
        if (hand == InteractionHand.MAIN_HAND && Hooks.handler().forceBlocking(avatar, stack)) {
            cir.setReturnValue(HumanoidModel.ArmPose.BLOCK);
        }
    }

    /** Filter before the two-handed pose fallback, which otherwise restores ITEM for a hidden shield. */
    @WrapOperation(method = "getArmPose(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/world/entity/HumanoidArm;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Avatar;getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack ed$hideOffhandPose(Avatar avatar, InteractionHand hand, Operation<ItemStack> original) {
        ItemStack stack = original.call(avatar, hand);
        return hand == InteractionHand.OFF_HAND && Hooks.handler().hideSwordBlockShield(avatar, stack) ? ItemStack.EMPTY : stack;
    }
}
