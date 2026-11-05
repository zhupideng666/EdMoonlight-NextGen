package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.CameraRenderState;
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
 * entities / item models can be rendered into it through the vanilla feature dispatcher ({@link #renderEntity}).
 */
public final class Offscreen {
    /** A window-sized colour + depth target (1.8 {@code Framebuffer}). */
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
            return TextureSetup.singleTexture(this.view(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        }

        public void setClearColor(float r, float g, float b, float a) {
            this.clearR = r;
            this.clearG = g;
            this.clearB = b;
            this.clearA = a;
        }

        public void clear() {
            int argb = Math.round(this.clearA * 255) << 24 | Math.round(this.clearR * 255) << 16 | Math.round(this.clearG * 255) << 8 | Math.round(this.clearB * 255);
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(this.target.getColorTexture(), argb, this.target.getDepthTexture(), 1.0);
        }

        public void destroy() {
            if (this.target != null) {
                this.target.destroyBuffers();
                this.target = null;
            }
        }
    }

    private static final CachedOrthoProjectionMatrixBuffer PROJECTION = new CachedOrthoProjectionMatrixBuffer("EdMoonlight offscreen", 1000.0F, 3000.0F, true);
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 16);
    private static final Map<Long, RenderPipeline> PIPELINES = new HashMap<>();
    private static @Nullable Target current;
    private static @Nullable GpuBufferSlice savedProjection;
    private static @Nullable ProjectionType savedType;

    private Offscreen() {
    }

    /** Creates or resizes {@code target} to the window size (1.8 RenderUtil.createFrameBuffer). */
    public static Target ensure(@Nullable Target target) {
        Target t = target == null ? new Target() : target;
        Minecraft mc = Minecraft.getInstance();
        int w = Math.max(1, mc.getWindow().getWidth());
        int h = Math.max(1, mc.getWindow().getHeight());
        if (t.target == null) {
            t.target = new TextureTarget("EdMoonlight offscreen", w, h, true);
        } else if (t.target.width != w || t.target.height != h) {
            t.target.resize(w, h);
        }
        return t;
    }

    public static @Nullable Target current() {
        return current;
    }

    private static final net.minecraft.client.renderer.PerspectiveProjectionMatrixBuffer PERSPECTIVE = new net.minecraft.client.renderer.PerspectiveProjectionMatrixBuffer("EdMoonlight offscreen perspective");

    /** Like {@link #begin(Target)} but with a perspective projection (first-person hand previews). */
    public static void beginPerspective(Target target, Matrix4f projection) {
        begin(target);
        RenderSystem.setProjectionMatrix(PERSPECTIVE.getBuffer(projection), ProjectionType.PERSPECTIVE);
    }

    /** 1.8 bindFramebuffer: following legacy draws go into {@code target}. */
    public static void begin(Target target) {
        if (current == null) {
            savedProjection = RenderSystem.getProjectionMatrixBuffer();
            savedType = RenderSystem.getProjectionType();
        }
        current = target;
        Minecraft mc = Minecraft.getInstance();
        RenderSystem.outputColorTextureOverride = target.target.getColorTextureView();
        RenderSystem.outputDepthTextureOverride = target.target.getDepthTextureView();
        RenderSystem.setProjectionMatrix(PROJECTION.getBuffer(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()), ProjectionType.ORTHOGRAPHIC);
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
        RenderPipeline pipeline = pipeline(textured, depthTest, depthWrite, blend, blendSrc, blendDst, blendSrcA, blendDstA, cull);
        BufferBuilder builder = new BufferBuilder(BYTES, VertexFormat.Mode.QUADS, textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < count; i++) {
            float[] p = quads[i];
            if (textured) {
                builder.addVertex(p[0], p[1], p[2]).setUv(p[3], p[4]).setColor(Float.floatToRawIntBits(p[5]));
            } else {
                builder.addVertex(p[0], p[1], p[2]).setColor(Float.floatToRawIntBits(p[5]));
            }
        }
        MeshData mesh = builder.build();
        if (mesh == null) {
            return;
        }
        try (mesh) {
            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                    .writeTransform(matrix, new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
            GpuBuffer vertices = pipeline.getVertexFormat().uploadImmediateVertexBuffer(mesh.vertexBuffer());
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            GpuBuffer indexBuffer = indices.getBuffer(mesh.drawState().indexCount());
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                    () -> "EdMoonlight offscreen draw", target.target.getColorTextureView(), OptionalInt.empty(),
                    target.target.getDepthTextureView(), OptionalDouble.empty())) {
                pass.setPipeline(pipeline);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", transforms);
                if (textured) {
                    TextureSetup t = texture;
                    pass.bindTexture("Sampler0", t.texure0(), t.sampler0());
                }
                pass.setVertexBuffer(0, vertices);
                pass.setIndexBuffer(indexBuffer, indices.type());
                pass.drawIndexed(0, 0, mesh.drawState().indexCount(), 1);
            }
        }
    }

    private static RenderPipeline pipeline(boolean textured, boolean depthTest, boolean depthWrite, boolean blend, int src, int dst, int srcA, int dstA, boolean cull) {
        long key = (textured ? 1L : 0L) | (depthTest ? 2L : 0L) | (depthWrite ? 4L : 0L) | (blend ? 8L : 0L) | (cull ? 16L : 0L)
                | ((long) (src & 0xFFFF) << 5) | ((long) (dst & 0xFFFF) << 21) | ((long) (srcA & 0xFFFF) << 37) | ((long) (dstA & 0xFFFF) << 53);
        return PIPELINES.computeIfAbsent(key, k -> {
            RenderPipeline.Builder b = RenderPipeline.builder()
                    .withLocation(Client.id("pipeline/offscreen_" + Long.toHexString(k)))
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .withVertexShader(textured ? "core/position_tex_color" : "core/position_color")
                    .withFragmentShader(textured ? "core/position_tex_color" : "core/position_color")
                    .withVertexFormat(textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
                    .withDepthTestFunction(depthTest ? DepthTestFunction.LEQUAL_DEPTH_TEST : DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(depthWrite)
                    .withCull(cull);
            if (textured) {
                b = b.withSampler("Sampler0");
            }
            b = blend ? b.withBlend(new BlendFunction(source(src), dest(dst), source(srcA), dest(dstA))) : b.withoutBlend();
            return RenderPipelines.register(b.build());
        });
    }

    private static SourceFactor source(int gl) {
        return switch (gl) {
            case 0 -> SourceFactor.ZERO;
            case 1 -> SourceFactor.ONE;
            case 0x0300 -> SourceFactor.SRC_COLOR;
            case 0x0301 -> SourceFactor.ONE_MINUS_SRC_COLOR;
            case 0x0302 -> SourceFactor.SRC_ALPHA;
            case 0x0303 -> SourceFactor.ONE_MINUS_SRC_ALPHA;
            case 0x0304 -> SourceFactor.DST_ALPHA;
            case 0x0305 -> SourceFactor.ONE_MINUS_DST_ALPHA;
            case 0x0306 -> SourceFactor.DST_COLOR;
            case 0x0307 -> SourceFactor.ONE_MINUS_DST_COLOR;
            default -> SourceFactor.SRC_ALPHA;
        };
    }

    private static DestFactor dest(int gl) {
        return switch (gl) {
            case 0 -> DestFactor.ZERO;
            case 1 -> DestFactor.ONE;
            case 0x0300 -> DestFactor.SRC_COLOR;
            case 0x0301 -> DestFactor.ONE_MINUS_SRC_COLOR;
            case 0x0302 -> DestFactor.SRC_ALPHA;
            case 0x0303 -> DestFactor.ONE_MINUS_SRC_ALPHA;
            case 0x0304 -> DestFactor.DST_ALPHA;
            case 0x0305 -> DestFactor.ONE_MINUS_DST_ALPHA;
            case 0x0306 -> DestFactor.DST_COLOR;
            case 0x0307 -> DestFactor.ONE_MINUS_DST_COLOR;
            default -> DestFactor.ONE_MINUS_SRC_ALPHA;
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
                ? features.getSubmitNodeStorage()
                : new wtf.moonlight.util.render.entity.RemappingCollector(features.getSubmitNodeStorage(), remap);
        mc.getEntityRenderDispatcher().submit(state, new CameraRenderState(), 0.0, 0.0, 0.0, pose, collector);
        features.renderAllFeatures();
        mc.gameRenderer.renderBuffers().bufferSource().endBatch();
    }

    /** Submits arbitrary geometry (items, block models …) through the feature dispatcher into the bound target. */
    public static void renderFeatures(java.util.function.Consumer<net.minecraft.client.renderer.SubmitNodeCollector> submit) {
        if (current == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        FeatureRenderDispatcher features = mc.gameRenderer.featureRenderDispatcher();
        submit.accept(features.getSubmitNodeStorage());
        features.renderAllFeatures();
        mc.gameRenderer.renderBuffers().bufferSource().endBatch();
    }

    /** Extracted render state of {@code entity} for this frame (to edit pose fields before {@link #renderEntity}). */
    public static net.minecraft.client.renderer.entity.state.EntityRenderState extract(Entity entity, float partialTicks) {
        return Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(entity, partialTicks);
    }
}
