package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/**
 * 1.8 PostProcessing shadow (KawaseBloom.renderBloom with the "shadow" shader): the Shader2DEvent SHADOW shapes are drawn
 * into a silhouette framebuffer, blurred and composited as black with the blurred alpha, only where the shapes do not
 * cover the screen. The shapes drawn afterwards sit on top.
 *
 * <p>1.8 blurred with sigma = radius taps, one tap every {@code offset} pixels, cut off at one sigma: nearest sampling with
 * a tap step above 1 left stair-step bands in the falloff, the cut-off (61% of the peak weight) a hard outer edge and square
 * corners. Here the same reach ({@code radius * offset} pixels) is a real Gaussian (sigma = reach / 2, three sigma support)
 * with the 1.8 strength, blurred at 1/2..1/16 resolution when it is wide enough, restricted to the shapes' bounds and
 * reused while the shapes do not change.
 */
public final class ShadowEngine {
    private static final RenderPipeline DOWN = PostFx.pipeline("ed_shadow_down", "InSampler");
    private static final RenderPipeline BLUR = PostFx.pipeline("ed_shadow_blur", "InSampler");
    private static final RenderPipeline COMPOSITE = PostFx.pipeline("ed_shadow_composite", "InSampler", "MaskSampler");
    /** (offset, weight) pairs the blur shader can take (P[1..15]). */
    private static final int MAX_PAIRS = 30;
    private static final List<ShapeElement> shapes = new ArrayList<>();
    private static boolean collecting;
    private static @Nullable RenderTarget silhouette;
    /** Coverage of the silhouette shapes (alpha forced opaque), so the shadow fades out across their anti-aliased edges. */
    private static @Nullable RenderTarget coverage;
    private static @Nullable RenderTarget low;
    private static @Nullable RenderTarget lowBlur;
    private static @Nullable RenderTarget result;
    private static long lastKey;
    private static boolean lastValid;
    /** Pixel area of the last result (top-left origin), for the GUI quad. */
    private static int areaX0, areaY0, areaX1, areaY1;

    private ShadowEngine() {
    }

    public static boolean collecting() {
        return collecting;
    }

    public static void begin() {
        shapes.clear();
        collecting = true;
    }

    static void record(ShapeElement element) {
        shapes.add(element);
    }

    /** Runs the shadow passes over what was recorded since {@link #begin} and submits the result to the GUI. */
    public static void end(int radius, int offset) {
        collecting = false;
        if (shapes.isEmpty()) {
            lastValid = false;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.gameRenderer.mainRenderTarget();
        int w = main.width, h = main.height;
        int r = Math.max(1, Math.min(radius, 60));
        int step = Math.max(1, offset);
        float sigma = Math.max(0.5F, r * step / 2.0F);
        int f = 1;
        while (f < 16 && sigma / (f * 2) >= 4.0F) {
            f *= 2;
        }
        int guiScale = mc.getWindow().getGuiScale();
        long key = key(shapes, w, h, r, step, guiScale);
        try {
            if (!lastValid || key != lastKey || result == null || result.width != w || result.height != h) {
                lastValid = false;
                if (!render(w, h, r, sigma, f, guiScale)) {
                    return;
                }
                lastKey = key;
                lastValid = true;
            }
        } finally {
            shapes.clear();
        }
        submit(mc, w, h);
    }

    private static boolean render(int w, int h, int r, float sigma, int f, int guiScale) {
        // pixel area that can receive shadow: the shapes' bounds grown by the kernel reach
        int reach = (int) Math.ceil(sigma * 3.0F) + 2 * f + 2;
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
        for (ShapeElement shape : shapes) {
            ScreenRectangle b = shape.bounds();
            if (b == null) continue;
            x0 = Math.min(x0, b.left() * guiScale);
            y0 = Math.min(y0, b.top() * guiScale);
            x1 = Math.max(x1, b.right() * guiScale);
            y1 = Math.max(y1, b.bottom() * guiScale);
        }
        if (x0 == Integer.MAX_VALUE) {
            return false;
        }
        x0 = Math.max(0, x0 - reach);
        y0 = Math.max(0, y0 - reach);
        x1 = Math.min(w, x1 + reach);
        y1 = Math.min(h, y1 + reach);
        if (x1 <= x0 || y1 <= y0) {
            return false;
        }
        areaX0 = x0;
        areaY0 = y0;
        areaX1 = x1;
        areaY1 = y1;
        PostFx.Scissor full = new PostFx.Scissor(x0, h - y1, x1 - x0, y1 - y0);

        silhouette = PostFx.ensure(silhouette, "shadow silhouette", w, h);
        coverage = PostFx.ensure(coverage, "shadow coverage", w, h);
        result = PostFx.ensure(result, "shadow result", w, h);
        PostFx.clear(silhouette);
        MaskCapture.rasterize(shapes, silhouette, "EdMoonlight shadow silhouette");
        List<ShapeElement> opaque = new ArrayList<>(shapes.size());
        for (ShapeElement shape : shapes) {
            opaque.add(shape.withOpaqueColors());
        }
        PostFx.clear(coverage);
        MaskCapture.rasterize(opaque, coverage, "EdMoonlight shadow coverage");

        int lw = (w + f - 1) / f, lh = (h + f - 1) / f;
        low = PostFx.ensure(low, "shadow low", lw, lh);
        lowBlur = PostFx.ensure(lowBlur, "shadow low blur", lw, lh);
        int pad = 2;
        int lx0 = Math.max(0, x0 / f - pad), lx1 = Math.min(lw, (x1 + f - 1) / f + pad);
        int lyb0 = Math.max(0, (h - y1) / f - pad), lyb1 = Math.min(lh, (h - y0 + f - 1) / f + pad);
        PostFx.Scissor lowArea = new PostFx.Scissor(lx0, lyb0, lx1 - lx0, lyb1 - lyb0);
        PostFx.clear(low);
        PostFx.clear(lowBlur);
        float[] kernel = kernel(r, sigma / f);
        RenderTarget source;
        if (f == 1) {
            source = silhouette;
        } else {
            float[] down = {f, lw, lh, 0, 1.0F / w, 1.0F / h};
            PostFx.runClipped(DOWN, low.getColorTextureView(), down, true, lowArea, "InSampler", silhouette.getColorTextureView());
            source = low;
        }
        // horizontal into lowBlur, vertical back into low (at f == 1 the silhouette is the source, low the target)
        kernel[0] = 1.0F / lw;
        kernel[1] = 0;
        PostFx.runClipped(BLUR, lowBlur.getColorTextureView(), kernel, true, lowArea, "InSampler", source.getColorTextureView());
        kernel[0] = 0;
        kernel[1] = 1.0F / lh;
        PostFx.runClipped(BLUR, low.getColorTextureView(), kernel, true, lowArea, "InSampler", lowBlur.getColorTextureView());

        PostFx.clear(result);
        float[] comp = {(float) w / (f * lw), (float) h / (f * lh), 0, 0};
        PostFx.runClipped(COMPOSITE, result.getColorTextureView(), comp, true, full,
                "InSampler", low.getColorTextureView(), "MaskSampler", coverage.getColorTextureView());
        return true;
    }

    /**
     * Blur parameters for ed_shadow_blur: P[0].zw = pair count, centre weight; P[1..] = (offset, weight) pairs that
     * merge two neighbouring taps into one bilinear fetch. The weights sum to the 1.8 kernel's total
     * (gauss(0..radius, sigma = radius), about 0.69), so the shadow keeps its 1.8 darkness.
     */
    static float[] kernel(int radius, float sigma) {
        double oldSum = gauss(0, radius);
        for (int i = 1; i <= radius; i++) {
            oldSum += 2 * gauss(i, radius);
        }
        int n = Math.min(MAX_PAIRS * 2, Math.max(1, (int) Math.ceil(sigma * 3.0F)));
        double[] g = new double[n + 2];
        double sum = 0;
        for (int i = 0; i <= n; i++) {
            g[i] = Math.exp(-(double) i * i / (2.0 * sigma * sigma));
            sum += i == 0 ? g[i] : 2 * g[i];
        }
        double scale = oldSum / sum;
        float[] p = new float[PostFx.PARAMS];
        int pairs = 0;
        for (int i = 1; i <= n && pairs < MAX_PAIRS; i += 2) {
            double a = g[i] * scale, b = g[i + 1] * scale;
            double weight = a + b;
            p[4 + pairs * 2] = (float) ((i * a + (i + 1) * b) / weight);
            p[5 + pairs * 2] = (float) weight;
            pairs++;
        }
        p[2] = pairs;
        p[3] = (float) (g[0] * scale);
        return p;
    }

    private static double gauss(double x, double sigma) {
        return Math.exp(-(x * x) / (2.0 * sigma * sigma)) / Math.sqrt(2.0 * Math.PI * sigma * sigma);
    }

    /** Only the area that can hold shadow goes to the GUI (the rest of the texture is empty). */
    private static void submit(Minecraft mc, int w, int h) {
        if (RenderContext.graphics() == null || result == null) {
            return;
        }
        float gs = mc.getWindow().getGuiScale();
        TextureSetup texture = TextureSetup.singleTexture(result.getColorTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        float u0 = (float) areaX0 / w, u1 = (float) areaX1 / w;
        float v0 = 1.0F - (float) areaY0 / h, v1 = 1.0F - (float) areaY1 / h;
        RenderContext.graphics().pose().pushMatrix();
        RenderContext.graphics().pose().identity();
        Draw2D.texture(texture, areaX0 / gs, areaY0 / gs, (areaX1 - areaX0) / gs, (areaY1 - areaY0) / gs, u0, v0, u1, v1, -1);
        RenderContext.graphics().pose().popMatrix();
    }

    /** Hash of everything that changes the result; equal keys reuse last frame's shadow. */
    private static long key(List<ShapeElement> list, int w, int h, int r, int step, int guiScale) {
        long k = 1469598103934665603L;
        k = mix(k, w);
        k = mix(k, h);
        k = mix(k, r);
        k = mix(k, step);
        k = mix(k, guiScale);
        k = mix(k, list.size());
        for (ShapeElement s : list) {
            k = mix(k, System.identityHashCode(s.pipeline()));
            k = mix(k, s.textureSetup().hashCode());
            Matrix3x2f m = s.pose();
            k = mixF(k, m.m00);
            k = mixF(k, m.m01);
            k = mixF(k, m.m10);
            k = mixF(k, m.m11);
            k = mixF(k, m.m20);
            k = mixF(k, m.m21);
            for (int i = 0; i < 4; i++) {
                k = mixF(k, s.xs()[i]);
                k = mixF(k, s.ys()[i]);
                k = mix(k, s.colors()[i]);
            }
            for (float uv : s.uvs()) k = mixF(k, uv);
            k = mixF(k, s.halfW());
            k = mixF(k, s.halfH());
            k = mixF(k, s.radius());
            k = mixF(k, s.outline());
            k = mixF(k, s.softness());
            k = mixF(k, s.mode());
            k = mixF(k, s.arcStart());
            k = mixF(k, s.arcEnd());
            k = mixF(k, s.clipX0());
            k = mixF(k, s.clipY0());
            k = mixF(k, s.clipX1());
            k = mixF(k, s.clipY1());
            k = mixF(k, s.clipRadius());
            ScreenRectangle sc = s.scissorArea();
            k = mix(k, sc == null ? -1 : sc.hashCode());
        }
        return k;
    }

    private static long mixF(long k, float v) {
        return mix(k, Float.floatToIntBits(v));
    }

    private static long mix(long k, int v) {
        k ^= v;
        k *= 1099511628211L;
        return k ^ (k >>> 29);
    }
}
