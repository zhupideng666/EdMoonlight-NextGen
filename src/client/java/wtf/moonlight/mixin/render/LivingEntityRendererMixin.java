package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.core.ext.EntityExt;

/** 1.8 RendererLivingEntity: the local player's head pitch is the sent (silent) pitch, rotationPitchHead. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @WrapOperation(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getXRot(F)F"))
    private float ed$headPitch(LivingEntity entity, float partialTicks, Operation<Float> original) {
        if (entity == Minecraft.getInstance().player) {
            EntityExt.Data d = entity.ed();
            return d.prevRotationPitchHead + (d.rotationPitchHead - d.prevRotationPitchHead) * partialTicks;
        }
        return original.call(entity, partialTicks);
    }
}
