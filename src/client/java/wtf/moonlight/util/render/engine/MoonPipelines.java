package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.BlendFactor;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import wtf.moonlight.Client;

/**
 * Render pipelines of the client. Registered with {@link RenderPipelines} so they are precompiled on resource reload.
 * Built like vanilla's GUI_SNIPPET (26.2): globals + DynamicTransforms/Projection bind groups, translucent colour target,
 * no depth state (GUI geometry is drawn in submission order).
 */
public final class MoonPipelines {
    /** Snippet shared by every shape pipeline: shape vertex shader, shape vertex format, quads, no culling. */
    private static final RenderPipeline.Snippet SHAPE_SNIPPET = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
            .withVertexShader(Client.id("core/shape"))
            .withVertexBinding(0, MoonFormats.SHAPE)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            // GUI geometry has both windings (1.8 drew with GL_CULL_FACE off in 2D)
            .withCull(false)
            .buildSnippet();

    public static final BlendFunction PREMULTIPLIED = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA);

    public static final RenderPipeline SHAPE = RenderPipelines.register(base("shape", "core/shape", false, BlendFunction.TRANSLUCENT).build());
    public static final RenderPipeline SHAPE_TEX = RenderPipelines.register(base("shape_tex", "core/shape_tex", true, BlendFunction.TRANSLUCENT).build());
    /** Premultiplied-alpha texture (offscreen scenes) and texture-alpha silhouette in the vertex colour. */
    public static final RenderPipeline SHAPE_TEX_PREMUL = RenderPipelines.register(base("shape_tex_premul", "core/shape_tex_premul", true, PREMULTIPLIED).build());
    public static final RenderPipeline SHAPE_TEX_TINT = RenderPipelines.register(base("shape_tex_tint", "core/shape_tex_tint", true, BlendFunction.TRANSLUCENT).build());
    /** Additive variant for glows. */
    public static final RenderPipeline SHAPE_ADDITIVE = RenderPipelines.register(base("shape_additive", "core/shape", false, BlendFunction.ADDITIVE).build());

    private MoonPipelines() {
    }

    private static RenderPipeline.Builder base(String name, String fragment, boolean textured, BlendFunction blend) {
        RenderPipeline.Builder builder = RenderPipeline.builder(SHAPE_SNIPPET)
                .withLocation(Client.id("pipeline/" + name))
                .withFragmentShader(Client.id(fragment))
                .withColorTargetState(new ColorTargetState(blend));
        if (textured) {
            builder.withBindGroupLayout(BindGroupLayouts.SAMPLER0);
        }
        return builder;
    }

    /**
     * Pipeline for {@link Draw2D#customQuad}: shape vertex shader + the given fragment shader
     * ({@code assets/moonlight/shaders/core/<fragment>.fsh}). Register once (static field) per shader.
     */
    public static RenderPipeline custom(String name, String fragment, boolean textured) {
        return RenderPipelines.register(base(name, "core/" + fragment, textured, BlendFunction.TRANSLUCENT).build());
    }

    /** Same with another blend function (1.8 glBlendFunc of the shader program). */
    public static RenderPipeline custom(String name, String fragment, boolean textured, BlendFunction blend) {
        return RenderPipelines.register(base(name, "core/" + fragment, textured, blend).build());
    }

    /** Main menu background (gui/main/MenuSky), ported from the 1.8 GLSL programs. */
    public static final RenderPipeline MENU_SKY = custom("menu_sky", "menu_sky", false);
    public static final RenderPipeline MENU_CLOUD = custom("menu_cloud", "menu_cloud", false);
    public static final RenderPipeline MENU_MOON = custom("menu_moon", "menu_moon", false);

    /** Forces class initialisation (registration) before the first shader reload. */
    public static void bootstrap() {
    }
}
