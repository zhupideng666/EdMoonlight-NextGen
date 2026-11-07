package wtf.moonlight.mixin.render;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.hook.Hooks;
import wtf.moonlight.util.render.ScaledResolution;

/**
 * Render2DEvent at the place of 1.8 GuiIngame.renderGameOverlay (after hotbar and effects, before boss bars), plus the
 * HUD parts modules hide (NoRender, Island tab list).
 */
@Mixin(Hud.class)
public abstract class HudMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractBossOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
    private void ed$render2D(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        Hooks.call(new Render2DEvent(graphics, deltaTracker.getGameTimeDeltaPartialTick(false), new ScaledResolution(this.minecraft)));
    }

    /** 1.8 GuiIngame.renderTooltip: the hotbar highlight follows the visual slot during a silent switch. */
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "extractItemHotbar",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;getSelectedSlot()I"))
    private int ed$spoofedSlot(int selected) {
        return wtf.moonlight.component.SpoofSlotComponent.isSpoofing() ? wtf.moonlight.component.SpoofSlotComponent.getSpoofedSlot() : selected;
    }

    @Inject(method = "extractBossOverlay", at = @At("HEAD"), cancellable = true)
    private void ed$bossBars(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!Hooks.handler().doRender("Boss Bars")) {
            ci.cancel();
        }
    }

    @Inject(method = "extractTitle", at = @At("HEAD"), cancellable = true)
    private void ed$title(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!Hooks.handler().doRender("Title")) {
            ci.cancel();
        }
    }

    @Inject(method = "extractTabList", at = @At("HEAD"), cancellable = true)
    private void ed$tabList(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (Hooks.handler().hideTabList()) {
            ci.cancel();
        }
    }
}
