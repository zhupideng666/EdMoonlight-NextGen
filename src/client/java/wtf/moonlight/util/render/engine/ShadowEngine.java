package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * 1.8 PostProcessing shadow (KawaseBloom.renderBloom with the "shadow" shader): the Shader2DEvent SHADOW shapes are drawn
 * into a silhouette framebuffer, blurred with a separable Gaussian (sigma = radius, step = offset pixels) and composited
 * as black with the blurred alpha, but only where the silhouette is empty (the second pass discards covered pixels).
 * Here the shapes recorded by {@link Draw2D} in the SHADOW pass are rasterised immediately into the silhouette target, the
 * two passes run with {@link PostFx}, and the result is submitted to the GUI as one full-screen texture at the point where
 * 1.8 drew it (before Render2DEvent), so the HUD panels drawn afterwards sit on top.
 */
public final class ShadowEngine {
    private static final RenderPipeline BLUR_H = PostFx.pipeline("ed_shadow_h", "InSampler");
    private static final RenderPipeline BLUR_V = PostFx.pipeline("ed_shadow_v", "InSampler", "MaskSampler");
    private static final List<ShapeElement> shapes = new ArrayList<>();
    private static boolean collecting;
    private static @Nullable RenderTarget silhouette;
    private static @Nullable RenderTarget horizontal;
    private static @Nullable RenderTarget result;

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

    /** Runs the 1.8 shadow passes over what was recorded since {@link #begin} and submits the result to the GUI. */
    public static void end(int radius, int offset) {
        collecting = false;
        if (shapes.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.gameRenderer.mainRenderTarget();
        int w = main.width, h = main.height;
        silhouette = PostFx.ensure(silhouette, "shadow silhouette", w, h);
        horizontal = PostFx.ensure(horizontal, "shadow blur", w, h);
        result = PostFx.ensure(result, "shadow result", w, h);
        PostFx.clear(silhouette);
        drawSilhouette(mc, silhouette);
        shapes.clear();

        int r = Math.max(1, Math.min(radius, 60));
        float[] params = {r, offset, 0, 0, 1.0F / w, 1.0F / h};
        PostFx.run(BLUR_H, horizontal, params, false, "InSampler", silhouette.getColorTextureView());
        float[] params2 = {r, 0, offset, 0, 1.0F / w, 1.0F / h};
        PostFx.run(BLUR_V, result, params2, false, "InSampler", horizontal.getColorTextureView(),
                "MaskSampler", silhouette.getColorTextureView());

        TextureSetup texture = TextureSetup.singleTexture(result.getColorTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        float gw = mc.getWindow().getGuiScaledWidth(), gh = mc.getWindow().getGuiScaledHeight();
        if (RenderContext.graphics() != null) {
            RenderContext.graphics().pose().pushMatrix();
            RenderContext.graphics().pose().identity();
            Draw2D.texture(texture, 0, 0, gw, gh, 0, 1, 1, 0, -1);
            RenderContext.graphics().pose().popMatrix();
        }
    }

    private static void drawSilhouette(Minecraft mc, RenderTarget target) {
        MaskCapture.rasterize(shapes, target, "EdMoonlight shadow silhouette");
    }
}
