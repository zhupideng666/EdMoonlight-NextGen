package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.module.impl.misc.IRC;
import wtf.moonlight.gui.jello.JelloTab;

/** IRC prefix ([EdMoonlight user] / [account]) in the tab list (also used by the Island tab card). */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void ed$ircPrefix(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        Component name = cir.getReturnValue();
        Component tagged = IRC.withPrefix(info.getProfile().name(), name);
        if (tagged != name) {
            cir.setReturnValue(tagged);
        }
    }

    // ---- Jello Tab List（Sigma 5 PlayerTabOverlayGui）：缩放进场 + 模糊 + 90 alpha 底 ----
    @Unique
    private boolean ed$jelloPushed;

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void ed$jelloBegin(GuiGraphicsExtractor graphics, int screenWidth, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        this.ed$jelloPushed = JelloTab.begin(graphics, screenWidth);
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void ed$jelloEnd(GuiGraphicsExtractor graphics, int screenWidth, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        if (this.ed$jelloPushed) {
            this.ed$jelloPushed = false;
            graphics.pose().popMatrix();
        }
    }

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
    private void ed$jelloFill(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color) {
        JelloTab.fill(graphics, x0, y0, x1, y1, color);
    }

    @Inject(method = "setVisible", at = @At("HEAD"))
    private void ed$jelloVisible(boolean visible, CallbackInfo ci) {
        JelloTab.visible(visible);
    }
}
