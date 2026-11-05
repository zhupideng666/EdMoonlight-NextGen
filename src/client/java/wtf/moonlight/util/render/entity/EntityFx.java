package wtf.moonlight.util.render.entity;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import wtf.moonlight.Client;

/**
 * Entity render effects that 1.8 did with GL state around {@code mainModel.render}: flat-colour chams and
 * "draw through walls" (polygon offset). In 1.21 they become render-type variants submitted instead of / around
 * the vanilla ones (hooks in LivingEntityRenderer.submit).
 */
public final class EntityFx {
    /** Flat colour, no lighting (Chams "Color"), drawn through walls / with depth. */
    public static final RenderType CHAMS_FLAT_WALL = chams("flat_wall", false, false);
    public static final RenderType CHAMS_FLAT = chams("flat", false, true);
    /** Flat colour with the vanilla directional lighting (Chams "CSGO"). */
    public static final RenderType CHAMS_LIT_WALL = chams("lit_wall", true, false);
    public static final RenderType CHAMS_LIT = chams("lit", true, true);

    private static final Map<RenderType, RenderType> THROUGH_WALLS = new HashMap<>();
    private static final Map<RenderPipeline, RenderPipeline> BIASED = new HashMap<>();
    private static int variants;

    private EntityFx() {
    }

    /** Forces class initialisation (pipeline registration) early. */
    public static void bootstrap() {
    }

    private static RenderType chams(String name, boolean lit, boolean depth) {
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_LIGHT_DIR_SNIPPET)
                .withLocation(Client.id("pipeline/chams_" + name))
                .withVertexShader(Client.id("core/chams"))
                .withFragmentShader(Client.id("core/chams"))
                .withVertexFormat(DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS)
                .withBlend(BlendFunction.TRANSLUCENT)
                .withCull(true);
        if (!lit) {
            builder = builder.withShaderDefine("NO_CARDINAL_LIGHTING");
        }
        builder = depth
                ? builder.withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST).withDepthWrite(true)
                : builder.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false);
        RenderPipeline pipeline = RenderPipelines.register(builder.build());
        return RenderType.create("moonlight_chams_" + name, RenderSetup.builder(pipeline).createRenderSetup());
    }

    /**
     * 1.8 {@code glPolygonOffset(1, -1100000)} around the whole entity (Xylitol Chams "Normal"): the same render type
     * with a huge negative depth bias, so the entity wins the depth test against the world.
     */
    public static RenderType throughWalls(RenderType type) {
        return THROUGH_WALLS.computeIfAbsent(type, t -> {
            RenderPipeline biased = BIASED.computeIfAbsent(t.state.pipeline, p -> copy(p, b -> b.withDepthBias(1.0F, -1100000.0F)));
            return RenderType.create(t.name + "_moonlight_walls", t.state.edWithPipeline(biased));
        });
    }

    private static final Map<RenderType, RenderType> WITH_OVERLAY = new HashMap<>();

    /** Same render type whose pipeline also applies the overlay texture (armor is drawn with NO_OVERLAY in 1.21). */
    public static RenderType withOverlay(RenderType type) {
        return WITH_OVERLAY.computeIfAbsent(type, t -> {
            if (!t.state.pipeline.getShaderDefines().flags().contains("NO_OVERLAY")) {
                return t;
            }
            RenderPipeline p = copy(t.state.pipeline, b -> t.state.pipeline.getSamplers().contains("Sampler1") ? b : b.withSampler("Sampler1"), "NO_OVERLAY");
            return RenderType.create(t.name + "_moonlight_overlay", t.state.edWithPipeline(p));
        });
    }

    /**
     * The entity outline (glowing / GlowESP mask) of a model whose normal render type was replaced: vanilla draws it
     * through {@code renderType.outline()} only for the model it submits itself.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void submitOutline(net.minecraft.client.model.Model model, Object state, com.mojang.blaze3d.vertex.PoseStack pose,
                                     net.minecraft.client.renderer.SubmitNodeCollector collector, RenderType vanilla, int light, int overlay) {
        int outline = state instanceof net.minecraft.client.renderer.entity.state.EntityRenderState s ? s.outlineColor : 0;
        if (outline != 0 && vanilla.outline().isPresent()) {
            collector.submitModel(model, state, pose, vanilla.outline().get(), light, overlay, outline, null, 0, null);
        }
    }

    /** A registered copy of {@code pipeline} with {@code change} applied to its builder. */
    public static RenderPipeline copy(RenderPipeline pipeline, UnaryOperator<RenderPipeline.Builder> change, String... dropFlags) {
        RenderPipeline.Builder b = RenderPipeline.builder()
                .withLocation(Client.id("pipeline/variant_" + (variants++)))
                .withVertexShader(pipeline.getVertexShader())
                .withFragmentShader(pipeline.getFragmentShader())
                .withVertexFormat(pipeline.getVertexFormat(), pipeline.getVertexFormatMode())
                .withDepthTestFunction(pipeline.getDepthTestFunction())
                .withPolygonMode(pipeline.getPolygonMode())
                .withCull(pipeline.isCull())
                .withColorWrite(pipeline.isWriteColor(), pipeline.isWriteAlpha())
                .withDepthWrite(pipeline.isWriteDepth())
                .withColorLogic(pipeline.getColorLogic());
        if (pipeline.getDepthBiasScaleFactor() != 0.0F || pipeline.getDepthBiasConstant() != 0.0F) {
            b = b.withDepthBias(pipeline.getDepthBiasScaleFactor(), pipeline.getDepthBiasConstant());
        }
        b = pipeline.getBlendFunction().isPresent() ? b.withBlend(pipeline.getBlendFunction().get()) : b.withoutBlend();
        ShaderDefines defines = pipeline.getShaderDefines();
        for (String flag : defines.flags()) {
            if (java.util.Arrays.asList(dropFlags).contains(flag)) {
                continue;
            }
            b = b.withShaderDefine(flag);
        }
        for (Map.Entry<String, String> entry : defines.values().entrySet()) {
            String value = entry.getValue();
            try {
                b = value.contains(".") ? b.withShaderDefine(entry.getKey(), Float.parseFloat(value)) : b.withShaderDefine(entry.getKey(), Integer.parseInt(value));
            } catch (NumberFormatException e) {
                b = b.withShaderDefine(entry.getKey());
            }
        }
        for (String sampler : pipeline.getSamplers()) {
            b = b.withSampler(sampler);
        }
        for (RenderPipeline.UniformDescription uniform : pipeline.getUniforms()) {
            b = uniform.textureFormat() != null ? b.withUniform(uniform.name(), uniform.type(), uniform.textureFormat()) : b.withUniform(uniform.name(), uniform.type());
        }
        return RenderPipelines.register(change.apply(b).build());
    }
}
