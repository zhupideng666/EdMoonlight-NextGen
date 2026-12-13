package wtf.moonlight.util.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import wtf.moonlight.util.render.engine.RenderContext;

/** 1.8 {@code Potion.potionTypes[id]} lookups (name, duration string, liquid color, status icon) on 1.21 effect holders. */
public final class EffectUtil {
    private EffectUtil() {
    }

  /** Translated effect name, as 1.8 {@code I18n.format(potion.getName())}. */
    public static String name(MobEffectInstance effect) {
        return effect.getEffect().value().getDisplayName().getString();
    }

  /** 1.8 {@code Potion.getDurationString}: m:ss, or "**:**" for infinite effects. */
    public static String duration(MobEffectInstance effect) {
        if (effect.isInfiniteDuration()) {
            return "**:**";
        }
        Minecraft mc = Minecraft.getInstance();
        float rate = mc.level == null ? 20.0F : mc.level.tickRateManager().tickrate();
        return MobEffectUtil.formatDuration(effect, 1.0F, rate).getString();
    }

    public static int color(MobEffectInstance effect) {
        return effect.getEffect().value().getColor() | 0xFF000000;
    }

  /** Status icon at (x, y) in the current GUI pose, 1.8 drew 18×18 from the inventory texture. */
    public static void drawIcon(MobEffectInstance effect, float x, float y, int size) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null) {
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, net.minecraft.client.gui.Hud.getMobEffectSprite(effect.getEffect()), 0, 0, size, size);
        g.pose().popMatrix();
    }

  /** 带透明度的状态图标（ARGB 颜色乘到贴图上）。 */
    public static void drawIcon(MobEffectInstance effect, float x, float y, int size, float alpha) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null || alpha <= 0.0F) {
            return;
        }
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, net.minecraft.client.gui.Hud.getMobEffectSprite(effect.getEffect()), 0, 0, size, size, (a << 24) | 0xFFFFFF);
        g.pose().popMatrix();
    }
}
