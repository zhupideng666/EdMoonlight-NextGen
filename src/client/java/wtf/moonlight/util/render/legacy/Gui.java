package wtf.moonlight.util.render.legacy;

import net.minecraft.client.gui.render.TextureSetup;
import wtf.moonlight.util.render.engine.Draw2D;

/** The static drawing helpers of 1.8 {@code net.minecraft.client.gui.Gui}, on {@link Draw2D} and the emulated texture. */
public final class Gui {
    private Gui() {
    }

    public static void drawRect(double left, double top, double right, double bottom, int color) {
        double l = Math.min(left, right), r = Math.max(left, right), t = Math.min(top, bottom), b = Math.max(top, bottom);
        Draw2D.rect((float) l, (float) t, (float) (r - l), (float) (b - t), color);
    }

  /** 1.8 EdMoonlight addition: rect by position and size. */
    public static void drawRect2(double x, double y, double width, double height, int color) {
        Draw2D.rect((float) x, (float) y, (float) width, (float) height, color);
    }

    public static void drawGradientRect(int left, int top, int right, int bottom, int startColor, int endColor) {
        Draw2D.gradientVertical(left, top, right - left, bottom - top, startColor, endColor);
    }

    public static void drawModalRectWithCustomSizedTexture(float x, float y, float u, float v, float width, float height, float textureWidth, float textureHeight) {
        TextureSetup texture = LegacyGL.texture();
        if (texture == null) return;
        Draw2D.texture(texture, x, y, width, height, u / textureWidth, v / textureHeight, (u + width) / textureWidth, (v + height) / textureHeight, LegacyGL.color());
    }

    public static void drawScaledCustomSizeModalRect(float x, float y, float u, float v, int uWidth, int vHeight, int width, int height, float tileWidth, float tileHeight) {
        TextureSetup texture = LegacyGL.texture();
        if (texture == null) return;
        Draw2D.texture(texture, x, y, width, height, u / tileWidth, v / tileHeight, (u + uWidth) / tileWidth, (v + vHeight) / tileHeight, LegacyGL.color());
    }

    public static void drawScaledCustomSizeModalRect(float x, float y, float u, float v, float uWidth, float vHeight, float width, float height, float tileWidth, float tileHeight) {
        TextureSetup texture = LegacyGL.texture();
        if (texture == null) return;
        Draw2D.texture(texture, x, y, width, height, u / tileWidth, v / tileHeight, (u + uWidth) / tileWidth, (v + vHeight) / tileHeight, LegacyGL.color());
    }

  /** 1.8 drawTexturedModalRect assumed a 256×256 texture. */
    public static void drawTexturedModalRect(float x, float y, int textureX, int textureY, int width, int height) {
        drawModalRectWithCustomSizedTexture(x, y, textureX, textureY, width, height, 256.0F, 256.0F);
    }
}
