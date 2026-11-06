package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.Client;

/**
 * Full-screen shader passes between render targets, for the 1.8 effects that ran GLSL programs over framebuffers
 * (GlowESP, PostProcessing, MotionBlur ...). A pass draws {@code core/screenquad} with a fragment shader from
 * {@code assets/moonlight/shaders/core/<fragment>.fsh}; parameters arrive in the std140 block
 * {@code layout(std140) uniform EdParams { vec4 P[8]; };} (32 floats), samplers are named by the caller.
 * Built like vanilla's post-processing pipelines (POST_PROCESSING_SNIPPET, 26.2).
 */
public final class PostFx {
    public static final int PARAMS = 32;
    private static final int UBO_BYTES = PARAMS * 4;

    private PostFx() {
    }

    /** Pipeline for {@link #run}: no blending (overwrites the target). Register once per shader (static field). */
    public static RenderPipeline pipeline(String fragment, String... samplers) {
        return build(fragment, null, samplers);
    }

    /** Same, blending with the target (e.g. compositing a glow over the scene). */
    public static RenderPipeline blended(String fragment, BlendFunction blend, String... samplers) {
        return build(fragment, blend, samplers);
    }

    private static RenderPipeline build(String fragment, @Nullable BlendFunction blend, String... samplers) {
        BindGroupLayout.Builder layout = BindGroupLayout.builder().withUniform("EdParams", UniformType.UNIFORM_BUFFER);
        for (String sampler : samplers) {
            layout.withSampler(sampler);
        }
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
                .withLocation(Client.id("pipeline/postfx_" + fragment + (blend == null ? "" : "_blend_" + Integer.toHexString(blend.hashCode()))))
                .withVertexShader("core/screenquad")
                .withFragmentShader(Client.id("core/" + fragment))
                .withBindGroupLayout(layout.build());
        if (blend != null) {
            builder.withColorTargetState(new ColorTargetState(blend));
        }
        return RenderPipelines.register(builder.build());
    }

    /** A colour-only RGBA8 target that follows the given size (created or resized as needed). */
    public static RenderTarget ensure(@Nullable RenderTarget target, String name, int width, int height) {
        if (target == null) {
            return new TextureTarget("EdMoonlight " + name, width, height, false, GpuFormat.RGBA8_UNORM);
        }
        if (target.width != width || target.height != height) {
            target.resize(width, height);
        }
        return target;
    }

    public static void clear(RenderTarget target) {
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(target.getColorTexture(), new Vector4f(0.0F));
    }

    /**
     * One full-screen pass into {@code to}. {@code textures} alternate sampler name and {@link GpuTextureView}
     * ("InSampler", view, "MaskSampler", view2 ...). {@code linear} picks the filtering of every input.
     */
    public static void run(RenderPipeline pipeline, RenderTarget to, float[] params, boolean linear, Object... textures) {
        run(pipeline, to.getColorTextureView(), params, linear, textures);
    }

    public static void run(RenderPipeline pipeline, GpuTextureView to, float[] params, boolean linear, Object... textures) {
        GpuBufferSlice ubo = upload(params);
        ImmediateDraw.screenPass("EdMoonlight postfx", pipeline, to, pass -> {
            pass.setUniform("EdParams", ubo);
            for (int i = 0; i + 1 < textures.length; i += 2) {
                pass.bindTexture((String) textures[i], (GpuTextureView) textures[i + 1],
                        RenderSystem.getSamplerCache().getClampToEdge(linear ? FilterMode.LINEAR : FilterMode.NEAREST));
            }
        });
    }

    /** Parameters of one pass, in this frame's transient memory (a later pass in the same frame gets its own slice). */
    public static GpuBufferSlice upload(float[] params) {
        ByteBuffer data = ByteBuffer.allocateDirect(UBO_BYTES).order(ByteOrder.nativeOrder());
        for (int i = 0; i < PARAMS; i++) {
            data.putFloat(i < params.length ? params[i] : 0.0F);
        }
        data.flip();
        long alignment = Math.max(16, RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment());
        return RenderSystem.getDevice().createCommandEncoder().transientMemory().uploadGpu(data, alignment, GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST);
    }
}
