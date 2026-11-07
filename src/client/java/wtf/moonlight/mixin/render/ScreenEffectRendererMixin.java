package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.hook.Hooks;

/** Camera No Fire (1.8 ItemRenderer.renderFireInFirstPerson): the fire overlay moves down by the No Fire Value. */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
   @WrapOperation(method = "submit", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;submitFire(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"))
   private void ed$fireOffset(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, Operation<Void> original) {
      float dy = Hooks.handler().fireOffset(-0.5F) + 0.5F;
      if (dy == 0.0F) {
         original.call(poseStack, collector, sprite);
         return;
      }
      poseStack.pushPose();
      poseStack.translate(0.0F, dy, 0.0F);
      original.call(poseStack, collector, sprite);
      poseStack.popPose();
   }
}
