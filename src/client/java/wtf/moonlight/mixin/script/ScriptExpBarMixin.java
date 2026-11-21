package wtf.moonlight.mixin.script;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.contextualbar.ExperienceBar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.script.ScriptVanillaHud;

/** hud.vanilla("exp", false)：经验条（26.2 是 ContextualBar 之一）。 */
@Mixin(ExperienceBar.class)
public abstract class ScriptExpBarMixin {
    @Inject(method = {"extractBackground", "extractRenderState"}, at = @At("HEAD"), cancellable = true)
    private void ed$scriptExp(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.EXP)) ci.cancel();
    }
}
