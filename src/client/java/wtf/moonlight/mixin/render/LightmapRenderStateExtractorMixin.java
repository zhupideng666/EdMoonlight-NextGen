package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.hook.Hooks;

@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapRenderStateExtractorMixin {
    @ModifyExpressionValue(method = "extract", at = @At(value = "INVOKE",
        target = "Ljava/lang/Double;floatValue()F", ordinal = 0))
    private float ed$gamma(float vanilla) {
        return Hooks.handler().gamma(vanilla);
    }
}
