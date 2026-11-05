package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.Client;

/**
 * Frosted-glass backdrop: once per frame (only if something asked for blur), the scene behind the GUI is
 * blurred with dual Kawase passes into a texture that {@link Draw2D#blur} samples with screen coordinates.
 * 1.8 blurred the framebuffer at draw time; here the backdrop is the world (and anything drawn into the main
 * target before the GUI), which is what the HUD panels sit on.
 */
public final class BlurEngine {
    private static final RenderPipeline DOWN = RenderPipelines.register(pass("kawase_down"));
    private static final RenderPipeline UP = RenderPipelines.register(pass("kawase_up"));
    private static final int MAX_LEVELS = 5;

    private static final RenderTarget[] chain = new RenderTarget[MAX_LEVELS + 1];
    private static boolean requested;
    private static boolean requestedLastFrame;
    private static int levels = 3;
    private static final RenderPipeline GAUSS = PostFx.pipeline("ed_gauss", "InSampler");
    /** 1.8 PostProcessing blur (Gaussian radius / compression); radius <= 0 = dual Kawase with {@link #levels}. */
    private static float gaussRadius;
    private static float gaussStep;
    private static @Nullable RenderTarget gaussTemp;

    private BlurEngine() {
    }

    private static RenderPipeline pass(String fragment) {
        return RenderPipeline.builder()
                .withLocation(Client.id("pipeline/" + fragment))
                .withVertexShader("core/screenquad")
                .withFragmentShader(Client.id("core/" + fragment))
                .withSampler("InSampler")
                .withoutBlend()
                .withDepthWrite(false)
                .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
                .build();
    }

    /** Blur strength 1..5 (number of down/up passes). */
    public static void setStrength(int strength) {
        levels = Math.max(1, Math.min(MAX_LEVELS, strength));
    }

    private static boolean splitThisFrame;

    /**
     * Blur source = what is on screen at this point of the GUI (1.8 blurred the framebuffer as it was when the shapes
     * were drawn, so HUD panels over the hotbar show the hotbar). Splits the GUI draw here; the blur renders once the
     * GUI submitted so far has been drawn.
     */
    public static void splitHere(net.minecraft.client.gui.GuiGraphicsExtractor graphics) {
        splitThisFrame = true;
        graphics.nextStratum();
        graphics.edRenderState().edSplitBeforeThisStratum(BlurEngine::render);
    }

    /** Called right before the GUI is drawn: renders the blur only if no split point took care of it this frame. */
    public static void renderUnlessSplit() {
        if (splitThisFrame) {
            splitThisFrame = false;
            return;
        }
        render();
    }

    /** 1.8 KawaseBlur.endBlur(radius, compression): Gaussian blur of the scene instead of the Kawase chain. */
    public static void setGaussian(float radius, float compression) {
        gaussRadius = radius;
        gaussStep = compression;
    }

    /** Texture of the blurred scene for the current frame (requests the blur). */
    public static @Nullable TextureSetup texture() {
        requested = true;
        RenderTarget result = chain[0];
        if (result == null || result.getColorTextureView() == null) {
            return null;
        }
        return TextureSetup.singleTexture(result.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    /**
     * Called by the hook right before the GUI is drawn. Renders the blur if it was requested this frame
     * (or the previous one, so the first frame after opening a blurred panel is not empty).
     */
    public static void render() {
        boolean wanted = requested || requestedLastFrame;
        // the Gaussian settings hold for one frame (PostProcessing sets them every HUD frame)
        float radius = gaussRadius;
        gaussRadius = 0;
        requestedLastFrame = requested;
        requested = false;
        if (!wanted) return;

        RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        ensureChain(main.width, main.height);
        if (radius > 0) {
            gaussTemp = PostFx.ensure(gaussTemp, "blur gauss", main.width, main.height);
            RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                    main.getColorTexture(), chain[0].getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
            float r = Math.min(radius, 120);
            PostFx.run(GAUSS, gaussTemp, new float[]{r, gaussStep, 0, 0, 1.0F / main.width, 1.0F / main.height}, false,
                    "InSampler", chain[0].getColorTextureView());
            PostFx.run(GAUSS, chain[0], new float[]{r, 0, gaussStep, 0, 1.0F / main.width, 1.0F / main.height}, false,
                    "InSampler", gaussTemp.getColorTextureView());
            return;
        }
        int depth = levels;
        // chain[0] = full-size copy that holds the final result; chain[i] = 1/2^i size
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                main.getColorTexture(), chain[0].getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
        for (int i = 1; i <= depth; i++) {
            draw(DOWN, chain[i - 1], chain[i]);
        }
        for (int i = depth; i >= 1; i--) {
            draw(UP, chain[i], chain[i - 1]);
        }
    }

    private static void ensureChain(int width, int height) {
        for (int i = 0; i <= MAX_LEVELS; i++) {
            int w = Math.max(1, width >> i);
            int h = Math.max(1, height >> i);
            if (chain[i] == null) {
                chain[i] = new TextureTarget("EdMoonlight blur " + i, w, h, false);
            } else if (chain[i].width != w || chain[i].height != h) {
                chain[i].resize(w, h);
            }
        }
    }

    private static void draw(RenderPipeline pipeline, RenderTarget from, RenderTarget to) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "EdMoonlight blur", to.getColorTextureView(), OptionalInt.empty(), null, OptionalDouble.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", from.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
    }
}
