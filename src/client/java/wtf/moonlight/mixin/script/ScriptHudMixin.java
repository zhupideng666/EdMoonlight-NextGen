package wtf.moonlight.mixin.script;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.script.ScriptVanillaHud;

/** hud.vanilla(part, false)：脚本隐藏的原版 HUD 部分。 */
@Mixin(Hud.class)
public abstract class ScriptHudMixin {
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void ed$scriptCrosshair(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.CROSSHAIR)) ci.cancel();
    }

    @Inject(method = "extractItemHotbar", at = @At("HEAD"), cancellable = true)
    private void ed$scriptHotbar(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.HOTBAR)) ci.cancel();
    }

    @Inject(method = "extractPlayerHealth", at = @At("HEAD"), cancellable = true)
    private void ed$scriptStats(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.STATS)) ci.cancel();
    }

    @Inject(method = "extractSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void ed$scriptItemName(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.ITEM_NAME)) ci.cancel();
    }

    @Inject(method = "extractBossOverlay", at = @At("HEAD"), cancellable = true)
    private void ed$scriptBoss(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.BOSSBAR)) ci.cancel();
    }

    @Inject(method = "extractTitle", at = @At("HEAD"), cancellable = true)
    private void ed$scriptTitle(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.TITLE)) ci.cancel();
    }

    @Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void ed$scriptActionbar(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.ACTIONBAR)) ci.cancel();
    }

    @Inject(method = "extractScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void ed$scriptScoreboard(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
  // 原版侧边栏由 ScoreboardWidget 代画（可拖动），模块关闭时隐藏
        if (!ScriptVanillaHud.show(ScriptVanillaHud.SCOREBOARD) || wtf.moonlight.module.impl.display.ScoreboardMod.replacesVanilla()) ci.cancel();
    }

    @Inject(method = "extractChat", at = @At("HEAD"), cancellable = true)
    private void ed$scriptChat(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.CHAT)) ci.cancel();
    }

    @Inject(method = "extractTabList", at = @At("HEAD"), cancellable = true)
    private void ed$scriptTab(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.TABLIST)) ci.cancel();
    }

    @Inject(method = "extractVignette", at = @At("HEAD"), cancellable = true)
    private void ed$scriptVignette(GuiGraphicsExtractor g, net.minecraft.world.entity.Entity e, CallbackInfo ci) {
        if (!ScriptVanillaHud.show(ScriptVanillaHud.VIGNETTE)) ci.cancel();
    }
}
