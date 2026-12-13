package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.Client;

/**
 * Offscreen render targets for the 1.8 code that drew into framebuffers immediately (ClickGUI previews).
 * While a target is bound ({@link #begin}), legacy immediate-mode geometry is drawn into it at once with the GUI
 * orthographic projection of 1.8 ({@code ortho(0, w, h, 0, 1000, 3000)}, model view starting at z = -2000), and
 * entities / item models can be rendered into it through the vanilla feature dispatcher ({@link #renderEntity}),
 * the way 26.2's PictureInPictureRenderer does it (output texture override + own SubmitNodeStorage).
 */
public final class Offscreen {
  /** A colour + depth target (1.8 {@code Framebuffer}), window-sized or explicitly sized. */
    public static final class Target {
        private TextureTarget target;
        private float clearR, clearG, clearB, clearA;

        public int width() {
            return this.target == null ? 1 : this.target.width;
        }

        public int height() {
            return this.target == null ? 1 : this.target.height;
        }

        public com.mojang.blaze3d.pipeline.RenderTarget renderTarget() {
            return this.target;
        }

        public GpuTextureView view() {
            return this.target.getColorTextureView();
        }

        public TextureSetup texture() {
            return this.texture(FilterMode.NEAREST);
        }

        public TextureSetup texture(FilterMode filter) {
            return TextureSetup.singleTexture(this.view(), RenderSystem.getSamplerCache().getClampToEdge(filter));
        }

        public void setClearColor(float r, float g, float b, float a) {
            this.clearR = r;
            this.clearG = g;
            this.clearB = b;
            this.clearA = a;
        }

        public void clear() {
  // 26.2 depth is reversed: 0 = far plane (1.8 cleared to 1.0)
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(this.target.getColorTexture(),
                    new Vector4f(this.clearR, this.clearG, this.clearB, this.clearA), this.target.getDepthTexture(), 0.0);
        }

        public void destroy() {
            if (this.target != null) {
                this.target.destroyBuffers();
                this.target = null;
            }
        }
    }

    private static final Projection ORTHO = new Projection();
    private static @Nullable ProjectionMatrixBuffer orthoBuffer;
    private static @Nullable ProjectionMatrixBuffer perspectiveBuffer;
    private static final SubmitNodeStorage SUBMITS = new SubmitNodeStorage();
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 16);
    private static final Map<Long, RenderPipeline> PIPELINES = new HashMap<>();
    private static @Nullable Target current;
    private static @Nullable GpuBufferSlice savedProjection;
    private static @Nullable ProjectionType savedType;

    private Offscreen() {
    }

  /** Creates or resizes {@code target} to the window size (1.8 RenderUtil.createFrameBuffer). */
    public static Target ensure(@Nullable Target target) {
        Minecraft mc = Minecraft.getInstance();
        return ensure(target, mc.getWindow().getWidth(), mc.getWindow().getHeight());
    }

  /** Creates or resizes a target with explicit physical-pixel dimensions. */
    public static Target ensure(@Nullable Target target, int width, int height) {
        Target t = target == null ? new Target() : target;
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        if (t.target == null) {
            t.target = new TextureTarget("EdMoonlight offscreen", w, h, true, GpuFormat.RGBA8_UNORM);
        } else if (t.target.width != w || t.target.height != h) {
            t.target.resize(w, h);
        }
        return t;
    }

    public static @Nullable Target current() {
        return current;
    }

  /** Like {@link #begin(Target)} but with a perspective projection (first-person hand previews). */
    public static void beginPerspective(Target target, Matrix4f projection) {
        begin(target);
        if (perspectiveBuffer == null) {
            perspectiveBuffer = new ProjectionMatrixBuffer("EdMoonlight offscreen perspective");
        }
        RenderSystem.setProjectionMatrix(perspectiveBuffer.getBuffer(projection), ProjectionType.PERSPECTIVE);
    }

  /** 1.8 bindFramebuffer: following legacy draws go into {@code target}. */
    public static void begin(Target target) {
        Minecraft mc = Minecraft.getInstance();
        begin(target, (float) mc.getWindow().getWidth() / mc.getWindow().getGuiScale(),
                (float) mc.getWindow().getHeight() / mc.getWindow().getGuiScale());
    }

  /** Binds a target whose orthographic projection uses the supplied logical dimensions. */
    public static void begin(Target target, float width, float height) {
        if (current == null) {
            savedProjection = RenderSystem.getProjectionMatrixBuffer();
            savedType = RenderSystem.getProjectionType();
        }
        current = target;
        RenderSystem.outputColorTextureOverride = target.target.getColorTextureView();
        RenderSystem.outputDepthTextureOverride = target.target.getDepthTextureView();
        if (orthoBuffer == null) {
            orthoBuffer = new ProjectionMatrixBuffer("EdMoonlight offscreen");
        }
  // 1.8 GUI projection: ortho(0, w, h, 0, 1000, 3000)
        ORTHO.setupOrtho(1000.0F, 3000.0F, width, height, true);
        RenderSystem.setProjectionMatrix(orthoBuffer.getBuffer(ORTHO), ProjectionType.ORTHOGRAPHIC);
        wtf.moonlight.util.render.legacy.LegacyGL.beginOffscreen();
    }

  /** 1.8 unbindFramebuffer / binding the main framebuffer again. */
    public static void end() {
        if (current == null) {
            return;
        }
        current = null;
        RenderSystem.outputColorTextureOverride = null;
        RenderSystem.outputDepthTextureOverride = null;
        if (savedProjection != null) {
            RenderSystem.setProjectionMatrix(savedProjection, savedType);
        }
        savedProjection = null;
        wtf.moonlight.util.render.legacy.LegacyGL.endOffscreen();
    }

  // ------------------------------------------------------------------ geometry

  /** One legacy primitive, already converted to quads (4 vertices each: x, y, z, u, v, colour), model view {@code matrix}. */
    public static void drawQuads(float[][] quads, int count, Matrix4f matrix, @Nullable TextureSetup texture,
                                 boolean depthTest, boolean depthWrite, int blendSrc, int blendDst, int blendSrcA, int blendDstA, boolean blend, boolean cull) {
        Target target = current;
        if (target == null || count == 0) {
            return;
        }
        boolean textured = texture != null;
        RenderPipeline pipeline = pipeline(textured, depthTest, depthWrite, blend, blendSrc, blendDst, blendSrcA, blendDstA, cull,
                wtf.moonlight.util.render.legacy.LegacyGL.colorWriteMask());
        BufferBuilder builder = new BufferBuilder(BYTES, PrimitiveTopology.QUADS, textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < count; i++) {
            float[] p = quads[i];
            if (textured) {
                builder.addVertex(p[0], p[1], p[2]).setUv(p[3], p[4]).setColor(Float.floatToRawIntBits(p[5]));
            } else {
                builder.addVertex(p[0], p[1], p[2]).setColor(Float.floatToRawIntBits(p[5]));
            }
        }
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                .writeTransform(matrix, new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
        ImmediateDraw.draw("EdMoonlight offscreen draw", pipeline, builder.build(), target.target.getColorTextureView(),
                target.target.getDepthTextureView(), transforms, texture, null);
    }

  /** glColorMask variants (JumpCircles / glow quads keep the target's alpha). */
    private static final Map<Integer, Map<Long, RenderPipeline>> MASKED = new HashMap<>();

    private static RenderPipeline pipeline(boolean textured, boolean depthTest, boolean depthWrite, boolean blend, int src, int dst, int srcA, int dstA, boolean cull,
                                           int writeMask) {
        long key = (textured ? 1L : 0L) | (depthTest ? 2L : 0L) | (depthWrite ? 4L : 0L) | (blend ? 8L : 0L) | (cull ? 16L : 0L)
                | ((long) (src & 0xFFFF) << 5) | ((long) (dst & 0xFFFF) << 21) | ((long) (srcA & 0xFFFF) << 37) | ((long) (dstA & 0xFFFF) << 53);
        java.util.Map<Long, RenderPipeline> cache = writeMask == com.mojang.blaze3d.pipeline.ColorTargetState.WRITE_ALL ? PIPELINES
                : MASKED.computeIfAbsent(writeMask, m -> new HashMap<>());
        String suffix = writeMask == com.mojang.blaze3d.pipeline.ColorTargetState.WRITE_ALL ? "" : "_m" + writeMask;
        return cache.computeIfAbsent(key, k -> {
            RenderPipeline.Builder b = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                    .withLocation(Client.id("pipeline/offscreen_" + Long.toHexString(k) + suffix))
                    .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                    .withVertexShader(textured ? "core/position_tex_color" : "core/position_color")
                    .withFragmentShader(textured ? "core/position_tex_color" : "core/position_color")
                    .withVertexBinding(0, textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withCull(cull);
            if (depthTest || depthWrite) {
  // 1.8 GL_LEQUAL; 26.2 depth is reversed
                b.withDepthStencilState(new DepthStencilState(depthTest ? CompareOp.GREATER_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS, depthWrite));
            }
            if (textured) {
                b.withBindGroupLayout(BindGroupLayouts.SAMPLER0);
            }
            b.withColorTargetState(new ColorTargetState(blend
                    ? java.util.Optional.of(new BlendFunction(factor(src, true), factor(dst, false), factor(srcA, true), factor(dstA, false)))
                    : java.util.Optional.empty(), ColorTargetState.DEFAULT.format(), writeMask));
            return RenderPipelines.register(b.build());
        });
    }

  /** GL blend factor constant (1.8 glBlendFunc argument) to the 26.2 enum. */
    public static BlendFactor factor(int gl, boolean source) {
        return switch (gl) {
            case 0 -> BlendFactor.ZERO;
            case 1 -> BlendFactor.ONE;
            case 0x0300 -> BlendFactor.SRC_COLOR;
            case 0x0301 -> BlendFactor.ONE_MINUS_SRC_COLOR;
            case 0x0302 -> BlendFactor.SRC_ALPHA;
            case 0x0303 -> BlendFactor.ONE_MINUS_SRC_ALPHA;
            case 0x0304 -> BlendFactor.DST_ALPHA;
            case 0x0305 -> BlendFactor.ONE_MINUS_DST_ALPHA;
            case 0x0306 -> BlendFactor.DST_COLOR;
            case 0x0307 -> BlendFactor.ONE_MINUS_DST_COLOR;
            case 0x0308 -> BlendFactor.SRC_ALPHA_SATURATE;
            case 0x8001 -> BlendFactor.CONSTANT_COLOR;
            case 0x8002 -> BlendFactor.ONE_MINUS_CONSTANT_COLOR;
            case 0x8003 -> BlendFactor.CONSTANT_ALPHA;
            case 0x8004 -> BlendFactor.ONE_MINUS_CONSTANT_ALPHA;
            default -> source ? BlendFactor.SRC_ALPHA : BlendFactor.ONE_MINUS_SRC_ALPHA;
        };
    }

  // ------------------------------------------------------------------ entities and models

  /** Renders an extracted entity state into the bound target with {@code pose} (vanilla GUI-entity path). */
    public static void renderEntity(net.minecraft.client.renderer.entity.state.EntityRenderState state, PoseStack pose) {
        renderEntity(state, pose, null);
    }

  /** Same, with every render type replaced by {@code remap} (e.g. a chams type). */
    public static void renderEntity(net.minecraft.client.renderer.entity.state.EntityRenderState state, PoseStack pose,
                                    java.util.function.@Nullable UnaryOperator<net.minecraft.client.renderer.rendertype.RenderType> remap) {
        if (current == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.gameRenderer.lighting().setupFor(com.mojang.blaze3d.platform.Lighting.Entry.ENTITY_IN_UI);
        FeatureRenderDispatcher features = mc.gameRenderer.featureRenderDispatcher();
        net.minecraft.client.renderer.SubmitNodeCollector collector = remap == null
                ? SUBMITS
                : new wtf.moonlight.util.render.entity.RemappingCollector(SUBMITS, remap);
        mc.getEntityRenderDispatcher().submit(state, new CameraRenderState(), 0.0, 0.0, 0.0, pose, collector);
        features.renderAllFeatures(SUBMITS);
    }

  /** Submits arbitrary geometry (items, block models …) through the feature dispatcher into the bound target. */
    public static void renderFeatures(java.util.function.Consumer<net.minecraft.client.renderer.SubmitNodeCollector> submit) {
        if (current == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        submit.accept(SUBMITS);
        mc.gameRenderer.featureRenderDispatcher().renderAllFeatures(SUBMITS);
    }

  /** Extracted render state of {@code entity} for this frame (to edit pose fields before {@link #renderEntity}). */
    public static net.minecraft.client.renderer.entity.state.EntityRenderState extract(Entity entity, float partialTicks) {
        return Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(entity, partialTicks);
    }
}
