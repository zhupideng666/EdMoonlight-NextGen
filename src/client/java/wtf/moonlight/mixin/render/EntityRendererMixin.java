package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.hook.Hooks;

/** Camera Bright Players (1.8 RenderPlayer.doRender disableLighting): players get full bright light. */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
   @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I"))
   private int ed$light(int light, Entity entity) {
      return Hooks.handler().entityLight(entity, light);
   }
}
