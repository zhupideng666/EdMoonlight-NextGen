package wtf.moonlight.util.render.entity;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import wtf.moonlight.Client;

/**
 * Entity render effects that 1.8 did with GL state around {@code mainModel.render}: flat-colour chams and
 * "draw through walls" (polygon offset). On 26.2 they are render-type variants submitted instead of / around
 * the vanilla ones (hooks in LivingEntityRenderer.submit). 26.2 depth is reversed (GREATER_THAN_OR_EQUAL = 1.8 LEQUAL).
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
                .withVertexBinding(0, DefaultVertexFormat.ENTITY)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(true);
        if (!lit) {
            builder.withShaderDefine("NO_CARDINAL_LIGHTING");
        }
        if (depth) {
            builder.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true));
        }
        RenderPipeline pipeline = RenderPipelines.register(builder.build());
        return RenderType.create("moonlight_chams_" + name, RenderSetup.builder(pipeline).createRenderSetup());
    }

  /**
  * 1.8 {@code glPolygonOffset(1, -1100000)} around the whole entity (Classic Chams "Normal"): the same render type
  * with a huge depth bias towards the camera, so the entity wins the depth test against the world.
  * (26.2 depth is reversed, so "towards the camera" is a positive constant.)
  */
    public static RenderType throughWalls(RenderType type) {
        return THROUGH_WALLS.computeIfAbsent(type, t -> {
            RenderPipeline biased = BIASED.computeIfAbsent(t.pipeline(), p -> {
                DepthStencilState d = p.getDepthStencilState();
                if (d == null) {
                    return p;
                }
                DepthStencilState withBias = new DepthStencilState(d.depthTest(), d.writeDepth(), -1.0F, 1100000.0F);
                return copy(p, b -> b.withDepthStencilState(withBias));
            });
            return RenderType.create(t.name + "_moonlight_walls", withPipeline(t, biased, false));
        });
    }

    private static final Map<RenderType, RenderType> WITH_OVERLAY = new HashMap<>();

  /** Same render type whose pipeline also applies the overlay texture (armor is drawn with NO_OVERLAY). */
    public static RenderType withOverlay(RenderType type) {
        return WITH_OVERLAY.computeIfAbsent(type, t -> {
            RenderPipeline pipeline = t.pipeline();
            if (!pipeline.getShaderDefines().flags().contains("NO_OVERLAY")) {
                return t;
            }
            boolean hasSampler1 = BindGroupLayout.flattenSamplers(pipeline.getBindGroupLayouts()).contains("Sampler1");
            RenderPipeline p = copy(pipeline, b -> hasSampler1 ? b : b.withBindGroupLayout(BindGroupLayouts.SAMPLER1), "NO_OVERLAY");
            return RenderType.create(t.name + "_moonlight_overlay", withPipeline(t, p, true));
        });
    }

  /** {@code type}'s render setup with another pipeline (NextGen RenderSetup.edWithPipeline). */
    private static RenderSetup withPipeline(RenderType type, RenderPipeline pipeline, boolean forceOverlay) {
        RenderSetup s = type.state;
        return new RenderSetup(pipeline, s.textures, s.useLightmap, s.useOverlay || forceOverlay, s.layeringTransform, s.outputTarget,
                s.textureTransform, s.outlineProperty, s.affectsCrumbling, s.sortOnUpload);
    }

  /**
  * The entity outline (glowing / GlowESP mask) of a model whose normal render type was replaced: vanilla draws it
  * through {@code renderType.outline()} only for the model it submits itself.
  */
    public static void submitOutline(net.minecraft.client.model.Model model, Object state, com.mojang.blaze3d.vertex.PoseStack pose,
                                     net.minecraft.client.renderer.SubmitNodeCollector collector, RenderType vanilla, int light, int overlay) {
        int outline = state instanceof net.minecraft.client.renderer.entity.state.EntityRenderState s ? s.outlineColor : 0;
        if (outline != 0 && vanilla.outline().isPresent()) {
  // In 26.2 an outline RenderType suppresses the regular model pass,
  // but only outlineColor queues it in the outline feature phase.
            collector.submitModel(model, state, pose, vanilla.outline().get(), light, overlay, outline, null, outline, null);
        }
    }

  /** A registered copy of {@code pipeline} with {@code change} applied to its builder; {@code dropFlags} are removed defines. */
    public static RenderPipeline copy(RenderPipeline pipeline, UnaryOperator<RenderPipeline.Builder> change, String... dropFlags) {
        ShaderDefines defines = pipeline.getShaderDefines();
        ShaderDefines.Builder kept = ShaderDefines.builder();
        for (String flag : defines.flags()) {
            if (!Arrays.asList(dropFlags).contains(flag)) {
                kept.define(flag);
            }
        }
        for (Map.Entry<String, String> entry : defines.values().entrySet()) {
            kept.define(entry.getKey(), entry.getValue());
        }
        List<BindGroupLayout> layouts = new ArrayList<>(pipeline.getBindGroupLayouts());
        ColorTargetState[] targets = pipeline.getColorTargetStates();
        RenderPipeline.Snippet snippet = new RenderPipeline.Snippet(
                Optional.of(pipeline.getVertexShader()),
                Optional.of(pipeline.getFragmentShader()),
                Optional.of(kept.build()),
                Optional.of(layouts),
                Arrays.copyOf(targets, targets.length),
                targets.length,
                Optional.ofNullable(pipeline.getDepthStencilState()),
                Optional.of(pipeline.getPolygonMode()),
                Optional.of(pipeline.isCull()),
                pipeline.getVertexFormatBindings(),
                Optional.of(pipeline.getPrimitiveTopology()));
        RenderPipeline.Builder b = RenderPipeline.builder(snippet).withLocation(Client.id("pipeline/variant_" + (variants++)));
        return RenderPipelines.register(change.apply(b).build());
    }
}
