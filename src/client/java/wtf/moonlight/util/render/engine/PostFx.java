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
 * (GlowESP, PostProcessing ...). A pass draws {@code core/screenquad} with a fragment shader from
 * {@code assets/moonlight/shaders/core/<fragment>.fsh}; parameters arrive in the std140 block
 * {@code layout(std140) uniform EdParams { vec4 P[8]; };} (up to {@code P[16]}, 64 floats), samplers are named by the caller.
 * Built like vanilla's post-processing pipelines (POST_PROCESSING_SNIPPET, 26.2).
 */
public final class PostFx {
  /** Floats uploaded per pass. Shaders declare {@code vec4 P[8]} (32) or {@code vec4 P[16]} (64); a larger buffer than the block is fine. */
    public static final int PARAMS = 64;
    private static final int UBO_BYTES = PARAMS * 4;

    private PostFx() {
    }

  /** A render-pass scissor in target pixel coordinates (origin at the bottom-left). */
    public record Scissor(int x, int y, int width, int height) {
    }

  /** Pipeline for {@link #run}: no blending (overwrites the target). Register once per shader (static field). */
    public static RenderPipeline pipeline(String fragment, String... samplers) {
        return build(fragment, null, samplers);
    }

  /** Pipeline for a target of another colour format (Vulkan checks the attachment format against the pipeline). */
    public static RenderPipeline pipeline(String fragment, GpuFormat format, String... samplers) {
        BindGroupLayout.Builder layout = BindGroupLayout.builder().withUniform("EdParams", UniformType.UNIFORM_BUFFER);
        for (String sampler : samplers) {
            layout.withSampler(sampler);
        }
        return RenderPipelines.register(RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
                .withLocation(Client.id("pipeline/postfx_" + fragment + "_" + format.name().toLowerCase(java.util.Locale.ROOT)))
                .withVertexShader("core/screenquad")
                .withFragmentShader(Client.id("core/" + fragment))
                .withBindGroupLayout(layout.build())
                .withColorTargetState(new ColorTargetState(java.util.Optional.empty(), format, ColorTargetState.WRITE_ALL))
                .build());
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
        return ensure(target, name, width, height, GpuFormat.RGBA8_UNORM);
    }

  /** Same with an explicit colour format (e.g. RGBA16_FLOAT simulation state). */
    public static RenderTarget ensure(@Nullable RenderTarget target, String name, int width, int height, GpuFormat format) {
        if (target == null) {
            return new TextureTarget("EdMoonlight " + name, width, height, false, format);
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
  * ("InSampler", view, "MaskSampler", view2 ...). {@code linear} picks the filtering of every input; an input
  * wrapped in {@link Linear} is filtered linearly either way.
  */
    public static void run(RenderPipeline pipeline, RenderTarget to, float[] params, boolean linear, Object... textures) {
        runClipped(pipeline, to.getColorTextureView(), params, linear, null, textures);
    }

    public static void run(RenderPipeline pipeline, GpuTextureView to, float[] params, boolean linear, Object... textures) {
        runClipped(pipeline, to, params, linear, null, textures);
    }

  /** One pass with an optional Vulkan/OpenGL render-pass scissor. */
    public static void runClipped(RenderPipeline pipeline, GpuTextureView to, float[] params, boolean linear,
                                  @Nullable Scissor scissor, Object... textures) {
  // blocks larger than P[16] (e.g. vec4 P[32]) get the whole array
        GpuBufferSlice ubo = upload(params, Math.max(PARAMS, (params.length + 3) & ~3));
        ImmediateDraw.screenPass("EdMoonlight postfx", pipeline, to, pass -> {
            if (scissor != null) {
  // clamp to the real target: right after a window resize the scissor can be computed for the new size
  // while a target still has the old one (RenderPass.enableScissor throws on out-of-bounds rectangles)
                int tw = to.getWidth(0), th = to.getHeight(0);
                int x0 = Math.max(0, Math.min(tw, scissor.x())), y0 = Math.max(0, Math.min(th, scissor.y()));
                int x1 = Math.max(x0, Math.min(tw, scissor.x() + scissor.width())), y1 = Math.max(y0, Math.min(th, scissor.y() + scissor.height()));
                if (x1 > x0 && y1 > y0) {
                    pass.enableScissor(x0, y0, x1 - x0, y1 - y0);
                }
            }
            pass.setUniform("EdParams", ubo);
            for (int i = 0; i + 1 < textures.length; i += 2) {
                Object t = textures[i + 1];
                boolean lin = linear;
                if (t instanceof Linear l) {
                    t = l.view();
                    lin = true;
                }
                pass.bindTexture((String) textures[i], (GpuTextureView) t,
                        RenderSystem.getSamplerCache().getClampToEdge(lin ? FilterMode.LINEAR : FilterMode.NEAREST));
            }
        });
    }

  /** Wrap a texture view in {@link #run}'s texture list to bind just that input with linear filtering. */
    public record Linear(GpuTextureView view) {
    }

  /** Parameters of one pass, in this frame's transient memory (a later pass in the same frame gets its own slice). */
    public static GpuBufferSlice upload(float[] params) {
        return upload(params, PARAMS);
    }

  /** Same with an explicit float count (multiple of 4), for blocks larger than {@code P[16]}. */
    public static GpuBufferSlice upload(float[] params, int floats) {
        ByteBuffer data = ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder());
        for (int i = 0; i < floats; i++) {
            data.putFloat(i < params.length ? params[i] : 0.0F);
        }
        data.flip();
        long alignment = Math.max(16, RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment());
        return RenderSystem.getDevice().createCommandEncoder().transientMemory().uploadGpu(data, alignment, GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST);
    }
}
