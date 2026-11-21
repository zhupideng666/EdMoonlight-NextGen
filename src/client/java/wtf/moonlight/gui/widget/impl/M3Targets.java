package wtf.moonlight.gui.widget.impl;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.component.TargetBlockRate;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.m3.M3Color;
import wtf.moonlight.util.render.m3.M3Type;
import wtf.moonlight.util.render.m3.M3WavyLinear;

/**
 * Material 3 expressive card: surfaceContainerHigh, large (16) corners, a plain circular frame around the avatar and
 * a wavy linear health indicator along the bottom edge. Name, health and metadata share one left column.
 *
 * The wavy ring of the Android circular delegate is deliberately not used: at 44 px its 1.6 dp amplitude reads as a
 * frayed edge rather than an indicator, and the circular wavy delegate is an indeterminate state to begin with.
 * The wave lives on the horizontal bar, where the same travel stays legible.
 */
final class M3Targets implements InstanceAccess {
    static final String MODE = "MD3 Wavy";
    static final float HEIGHT = 68;
    private static final float PAD = 10, RING = 44, TEXT_X = PAD + RING + 8, RIGHT_PAD = 12;
    private static final float WIDTH = 176;
    // Vertical centre lines of the three text rows and of the bottom indicator, measured from the card top.
    private static final float NAME_Y = 17, HP_Y = 29.5F, META_Y = 42, BAR_Y = 56.5F;
    // The avatar frame is optically centred on the text block rather than on the card, which the bar shortens.
    private static final float CONTENT_CY = (NAME_Y + META_Y) / 2;
    private static final float HEAD = 34, FRAME = 1.5F;
    private static final String SEPARATOR = "  ·  ";
    private static final Map<Player, M3WavyLinear> BARS = new HashMap<>();

    private static FontRenderer title() {
        return M3Type.title();
    }

    private static FontRenderer body() {
        return M3Type.body();
    }

    private static FontRenderer label() {
        return M3Type.label();
    }

    static float width(Player target) {
        // Uniform cards keep all columns aligned, including long names and changing numeric values.
        return WIDTH;
    }

    /** health, " / max HP", distance, block chip text (empty when the rate is still unknown). */
    private static String[] texts(Player target, float blocked) {
        return new String[] {
            String.format(Locale.ROOT, "%.1f", TargetHealth.health(target)),
            String.format(Locale.ROOT, " / %.1f HP", TargetHealth.max(target)),
            distance(target),
            blocked < 0 ? "" : Math.round(blocked * 100) + "% blocked"
        };
    }

    private static String distance(Player target) {
        float meters = mc.player == null ? 0 : target.distanceTo(mc.player);
        return meters > 999.9F ? "999m+" : String.format(Locale.ROOT, "%.1fm", meters);
    }

    private static String fit(FontRenderer font, String text, float width) {
        if (font.getStringWidth(text) <= width) return text;
        int end = text.length();
        while (end > 0 && font.getStringWidth(text.substring(0, end) + "…") > width) {
            end = text.offsetByCodePoints(end, -1);
        }
        return text.substring(0, end) + "…";
    }

    static void cleanup(Set<Player> active) {
        BARS.entrySet().removeIf(entry -> {
            if (active.contains(entry.getKey())) return false;
            entry.getValue().close();
            return true;
        });
    }

    static void render(float x, float y, Player target, float open, boolean shader, Interface theme) {
        float alpha = Math.max(0, Math.min(1, open));
        float w = width(target);
        Draw2D.round(x, y, w, HEIGHT, M3Color.SHAPE_LARGE, M3Color.alpha(M3Color.SURFACE_CONTAINER_HIGH, alpha));
        if (shader) return;
        if (alpha <= 0.02F) {
            // Hidden card: replay the indicator's appear animation next time it opens.
            M3WavyLinear hidden = BARS.get(target);
            if (hidden != null) hidden.reset();
            return;
        }
        int seed = theme.color(0);
        float ratio = TargetHealth.ratio(target);
        boolean low = ratio <= 0.3F;
        int active = low ? M3Color.ERROR : M3Color.primary(seed);
        // The track stays neutral even in the error state: a dark error container reads as filled health next to a
        // short red wave, which made a 25% bar look almost full.
        int track = M3Color.secondaryContainer(seed);

        // Avatar inside a plain frame: the frame only carries the alarm state, the bar carries the amount.
        float cx = x + PAD + RING / 2, cy = y + CONTENT_CY;
        Draw2D.circleOutline(cx, cy, RING / 2, FRAME,
            M3Color.alpha(low ? M3Color.ERROR : M3Color.OUTLINE_VARIANT, alpha));
        // Hurt feedback as an error-tinted state layer on the avatar.
        float hurt = target.hurtTime / 10.0F;
        int tint = M3Color.overlay(0xFFFFFFFF, M3Color.ERROR, hurt * 0.6F);
        RenderUtil.renderPlayer2D(target, cx - HEAD / 2, cy - HEAD / 2, HEAD, HEAD / 2, M3Color.alpha(tint, alpha));

        float blocked = TargetBlockRate.rate(target);
        String[] t = texts(target, blocked);
        float tx = x + TEXT_X;
        FontRenderer name = title(), hpStrong = title(), hp = body();
        float contentWidth = w - TEXT_X - RIGHT_PAD;
        name.drawString(fit(name, target.getName().getString(), contentWidth), tx,
            M3Type.centered(name, M3Type.TITLE, y + NAME_Y), M3Color.alpha(M3Color.ON_SURFACE, alpha));
        // Different type sizes share one baseline on the health row.
        float hpY = M3Type.centered(hpStrong, M3Type.TITLE, y + HP_Y);
        hpStrong.drawString(fit(hpStrong, t[0], contentWidth), tx, hpY, M3Color.alpha(active, alpha));
        float currentWidth = hpStrong.getStringWidth(t[0]);
        float suffixWidth = contentWidth - currentWidth;
        if (suffixWidth > hp.getStringWidth("…")) {
            hp.drawString(fit(hp, t[1], suffixWidth), tx + currentWidth,
                hpY + hpStrong.baselineDrop() - hp.baselineDrop(), M3Color.alpha(M3Color.ON_SURFACE_VARIANT, alpha));
        }

        FontRenderer meta = label();
        float metaY = M3Type.centered(meta, M3Type.LABEL, y + META_Y);
        meta.drawString(t[2], tx, metaY, M3Color.alpha(M3Color.ON_SURFACE_VARIANT, alpha));
        if (!t[3].isEmpty()) {
            float sepX = tx + meta.getStringWidth(t[2]);
            float sepWidth = meta.getStringWidth(SEPARATOR);
            if (sepX + sepWidth + meta.getStringWidth(t[3]) <= tx + contentWidth) {
                meta.drawString(SEPARATOR, sepX, metaY, M3Color.alpha(M3Color.OUTLINE, alpha));
                meta.drawString(t[3], sepX + sepWidth, metaY, M3Color.alpha(M3Color.ON_SURFACE_VARIANT, alpha));
            }
        }

        M3WavyLinear bar = BARS.computeIfAbsent(target, ignored -> new M3WavyLinear());
        bar.setProgress(ratio);
        bar.draw(x + PAD, y + BAR_Y, w - PAD * 2, active, track, alpha);
    }
}
