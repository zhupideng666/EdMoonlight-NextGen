package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.hook.Hooks;

/** Camera Bright Players (1.8 RenderPlayer.doRender disableLighting): players get full bright light. */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
   @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I"))
   private int ed$light(int light, Entity entity) {
      return Hooks.handler().entityLight(entity, light);
   }

   /** Supplies the per-entity colour used by the entity-outline target. */
   @Inject(method = "extractRenderState", at = @At("TAIL"))
   private void ed$outlineColor(Entity entity, net.minecraft.client.renderer.entity.state.EntityRenderState state,
                                float partialTicks, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
      state.outlineColor = Hooks.handler().entityOutlineColor(entity, state.outlineColor);
   }

   /** Apply custom-tag cancellation before adding an IRC prefix to any remaining vanilla tag. */
   @Inject(method = "getNameTag", at = @At("RETURN"), cancellable = true)
   private void ed$ircNameTag(Entity entity, CallbackInfoReturnable<net.minecraft.network.chat.Component> cir) {
      if (Hooks.call(new wtf.moonlight.events.render.RenderNameTagEvent(entity)).isCancelled()) {
         cir.setReturnValue(null);
         return;
      }
      if (entity instanceof net.minecraft.world.entity.player.Player player) {
         net.minecraft.network.chat.Component name = cir.getReturnValue();
         net.minecraft.network.chat.Component tagged = wtf.moonlight.module.impl.misc.IRC.withPrefix(player.getGameProfile().name(), name);
         if (tagged != name) {
            cir.setReturnValue(tagged);
         }
      }
   }
}
