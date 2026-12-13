package wtf.moonlight.util.render.legacy;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** Emulated GL texture names for 1.8 code that created textures with glGenTextures/glTexImage2D. */
public final class LegacyTextures {
    private static final Map<Integer, DynamicTexture> TEXTURES = new HashMap<>();
    private static int next = 100000;
    private static int bound;

    private LegacyTextures() {
    }

    public static int gen() {
        return next++;
    }

    private static final Map<Integer, java.util.function.Supplier<TextureSetup>> EXTERNAL = new HashMap<>();

  /** A texture name that refers to a texture owned elsewhere (offscreen framebuffer colour). */
    public static void external(int id, java.util.function.Supplier<TextureSetup> setup) {
        EXTERNAL.put(id, setup);
    }

    public static void bind(int id) {
        bound = id;
        java.util.function.Supplier<TextureSetup> external = EXTERNAL.get(id);
        if (external != null) {
            LegacyGL.texture(external.get());
            return;
        }
        DynamicTexture texture = TEXTURES.get(id);
        LegacyGL.texture(texture == null ? null : setup(id, texture));
    }

    public static TextureSetup setup(DynamicTexture texture) {
        return TextureSetup.singleTexture(texture.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    private static TextureSetup setup(int id, DynamicTexture texture) {
        FilterMode filter = NEAREST.contains(id) ? FilterMode.NEAREST : FilterMode.LINEAR;
        return TextureSetup.singleTexture(texture.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(filter));
    }

    private static final java.util.Set<Integer> NEAREST = new java.util.HashSet<>();

  /** glTexParameteri(MIN/MAG_FILTER): emulated textures are clamped, linear unless set to nearest here. */
    public static void setLinear(int id, boolean linear) {
        if (linear) {
            NEAREST.remove(id);
        } else {
            NEAREST.add(id);
        }
        if (id == bound) {
            bind(id);
        }
    }

  /** RGBA bytes, row 0 at the top (as the 1.8 code produced them for glTexImage2D). */
    public static void upload(int width, int height, ByteBuffer rgba) {
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = (y * width + x) * 4;
                int r = rgba.get(i) & 0xFF, g = rgba.get(i + 1) & 0xFF, b = rgba.get(i + 2) & 0xFF, a = rgba.get(i + 3) & 0xFF;
                image.setPixel(x, y, a << 24 | r << 16 | g << 8 | b);
            }
        }
        put(image);
    }

  /** Packed RGB bytes (3 per pixel, row 0 at the top). Reuses the texture when the size is unchanged (video frames). */
    public static void uploadRgb(int width, int height, ByteBuffer rgb) {
        DynamicTexture texture = TEXTURES.get(bound);
        NativeImage image = texture == null ? null : texture.getPixels();
        boolean reuse = image != null && image.getWidth() == width && image.getHeight() == height;
        if (!reuse) {
            image = new NativeImage(width, height, false);
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = (y * width + x) * 3;
                image.setPixel(x, y, 0xFF000000 | (rgb.get(i) & 0xFF) << 16 | (rgb.get(i + 1) & 0xFF) << 8 | rgb.get(i + 2) & 0xFF);
            }
        }
        if (reuse) {
            texture.upload();
            LegacyGL.texture(setup(bound, texture));
        } else {
            put(image);
        }
    }

    public static void uploadArgb(int width, int height, IntBuffer argb) {
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setPixel(x, y, argb.get(y * width + x));
            }
        }
        put(image);
    }

    private static void put(NativeImage image) {
        DynamicTexture old = TEXTURES.remove(bound);
        if (old != null) old.close();
        DynamicTexture texture = new DynamicTexture(() -> "EdMoonlight legacy texture " + bound, image);
        TEXTURES.put(bound, texture);
        LegacyGL.texture(setup(bound, texture));
    }

    public static void delete(int id) {
        EXTERNAL.remove(id);
        NEAREST.remove(id);
        DynamicTexture texture = TEXTURES.remove(id);
        if (texture != null) texture.close();
    }
}
