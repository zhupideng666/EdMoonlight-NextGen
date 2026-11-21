package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LevelRenderer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/** Connects GlowESP to the 26.2 outline target and replaces the vanilla outline post chain. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Shadow @Final private RenderTarget entityOutlineTarget;
    @Shadow @Final private LevelRenderState levelRenderState;

    /** Keep the entity target as raw coloured silhouettes for GlowESP's own passes. */
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;hasAnyOutline()Z"))
    private boolean ed$skipVanillaOutlinePostChain(boolean hasAnyOutline) {
        return hasAnyOutline && !Hooks.handler().customEntityOutline();
    }

    /** The frame graph has finished writing the target by this point, so run GlowESP on it before vanilla blits it. */
    @Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true)
    private void ed$renderEntityOutline(CallbackInfo ci) {
        if (Hooks.handler().customEntityOutline()) {
            // render() clears LevelTargetBundle before GameRenderer calls this.
            // entityOutlineTarget() reads that temporary bundle and returns null;
            // the persistent target still owns this frame's silhouettes.
            if (this.levelRenderState.shouldShowEntityOutlines) {
                Hooks.handler().renderEntityOutline(this.entityOutlineTarget);
            }
            ci.cancel();
        }
    }
}
