package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import wtf.moonlight.Client;

/** Render pipelines of the client. Registered with {@link RenderPipelines} so they are precompiled on resource reload. */
public final class MoonPipelines {
    public static final RenderPipeline SHAPE = RenderPipelines.register(base("shape", "core/shape").build());
    public static final RenderPipeline SHAPE_TEX = RenderPipelines.register(base("shape_tex", "core/shape_tex").withSampler("Sampler0").build());
    /** Premultiplied-alpha texture (offscreen scenes) and texture-alpha silhouette in the vertex colour. */
    public static final RenderPipeline SHAPE_TEX_PREMUL = RenderPipelines.register(base("shape_tex_premul", "core/shape_tex_premul").withSampler("Sampler0")
        .withBlend(new BlendFunction(com.mojang.blaze3d.platform.SourceFactor.ONE, com.mojang.blaze3d.platform.DestFactor.ONE_MINUS_SRC_ALPHA)).build());
    public static final RenderPipeline SHAPE_TEX_TINT = RenderPipelines.register(base("shape_tex_tint", "core/shape_tex_tint").withSampler("Sampler0").build());
    /** Additive variant for glows. */
    public static final RenderPipeline SHAPE_ADDITIVE = RenderPipelines.register(base("shape_additive", "core/shape").withBlend(BlendFunction.ADDITIVE).build());

    private MoonPipelines() {
    }

    private static RenderPipeline.Builder base(String name, String fragment) {
        return RenderPipeline.builder()
                .withLocation(Client.id("pipeline/" + name))
                .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                .withVertexShader(Client.id("core/shape"))
                .withFragmentShader(Client.id(fragment))
                .withBlend(BlendFunction.TRANSLUCENT)
                .withVertexFormat(MoonFormats.SHAPE, VertexFormat.Mode.QUADS)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                // GUI geometry has both windings (1.8 drew with GL_CULL_FACE off in 2D)
                .withCull(false);
    }

    /**
     * Pipeline for {@link Draw2D#customQuad}: shape vertex shader + the given fragment shader
     * ({@code assets/moonlight/shaders/core/<fragment>.fsh}). Register once (static field) per shader.
     */
    public static RenderPipeline custom(String name, String fragment, boolean textured) {
        RenderPipeline.Builder builder = base(name, "core/" + fragment);
        if (textured) builder.withSampler("Sampler0");
        return RenderPipelines.register(builder.build());
    }

    /** Main menu background (gui/main/MenuSky), ported from the 1.8 GLSL programs. */
    public static final RenderPipeline MENU_SKY = custom("menu_sky", "menu_sky", false);
    public static final RenderPipeline MENU_CLOUD = custom("menu_cloud", "menu_cloud", false);
    public static final RenderPipeline MENU_MOON = custom("menu_moon", "menu_moon", false);

    /** Forces class initialisation (registration) before the first shader reload. */
    public static void bootstrap() {
    }
}
