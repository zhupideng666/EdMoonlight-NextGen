package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.hook.Hooks;

@Mixin(ArmedEntityRenderState.class)
public abstract class ArmedEntityRenderStateMixin {
    @WrapOperation(method = "extractArmedEntityRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getItemHeldByArm(Lnet/minecraft/world/entity/HumanoidArm;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack ed$hideOffhandShield(LivingEntity entity, HumanoidArm arm, Operation<ItemStack> original,
                                                   @Local(argsOnly = true) ArmedEntityRenderState state) {
        ItemStack stack = original.call(entity, arm);
        if (arm != state.mainArm && Hooks.handler().hideSwordBlockShield(entity, stack)) {
            return ItemStack.EMPTY;
        }
        return stack;
    }
}
