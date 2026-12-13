package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.core.ext.EntityExt;
import wtf.moonlight.hook.Hooks;

/** 1.8 RendererLivingEntity.doRender: the local player's head pitch, the chams model pass and the entity's layers. */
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

  /**
  * The entity's main model. 1.8 RendererLivingEntity.renderModel submitted it itself, so Chams / Classic Chams
  * replace the vanilla submission here; Classic "Normal" only remaps the render type (polygon offset) and vanilla
  * keeps drawing the textured model with it.
  */
    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/TextureAtlasSprite;ILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"))
    private void ed$chamsModel(SubmitNodeCollector collector, Model<?> model, Object state, PoseStack poseStack, RenderType renderType,
                               int light, int overlay, int tint, TextureAtlasSprite sprite, int outlineColor,
                               ModelFeatureRenderer.CrumblingOverlay crumbling, Operation<Void> original) {
        if (!(state instanceof LivingEntityRenderState living)) {
            original.call(collector, model, state, poseStack, renderType, light, overlay, tint, sprite, outlineColor, crumbling);
            return;
        }
        if (model instanceof EntityModel<?> entityModel
            && Hooks.handler().submitEntityModel(entityModel, living, poseStack, collector, renderType, light, overlay, tint)) {
            return;
        }
        RenderType mapped = wtf.moonlight.module.impl.visual.classic.ClassicChams.renderType(living, renderType);
        original.call(collector, model, state, poseStack, mapped, light, overlay, tint, sprite, outlineColor, crumbling);
    }

  /**
  * The entity's layers (armour, held items ...), which 1.8 drew inside the same polygon-offset block: they submit
  * through the collector the client hands them, so Classic "Normal" can remap their render types too.
  */
    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/EntityRenderState;FF)V"))
    private void ed$entityLayers(RenderLayer<?, ?> layer, PoseStack poseStack, SubmitNodeCollector collector, int light,
                                 EntityRenderState state, float yRot, float xRot, Operation<Void> original) {
        SubmitNodeCollector target = state instanceof LivingEntityRenderState living
            ? Hooks.handler().entityCollector(living, collector)
            : collector;
        original.call(layer, poseStack, target, light, state, yRot, xRot);
    }
}
