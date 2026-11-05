package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.renderer.RenderPipelines;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.Client;

/**
 * Full-screen shader passes between render targets, for the 1.8 effects that ran GLSL programs over framebuffers
 * (GlowESP, PostProcessing, MotionBlur ...). A pass draws {@code core/screenquad} with a fragment shader from
 * {@code assets/moonlight/shaders/core/<fragment>.fsh}; parameters arrive in the std140 block
 * {@code layout(std140) uniform EdParams { vec4 P[8]; };} (32 floats), samplers are named by the caller.
 */
public final class PostFx {
    public static final int PARAMS = 32;
    private static final int UBO_BYTES = PARAMS * 4;
    private static final int POOL = 64;
    private static final GpuBuffer[] buffers = new GpuBuffer[POOL];
    private static int next;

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
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(Client.id("pipeline/postfx_" + fragment + (blend == null ? "" : "_blend")))
                .withVertexShader("core/screenquad")
                .withFragmentShader(Client.id("core/" + fragment))
                .withUniform("EdParams", UniformType.UNIFORM_BUFFER)
                .withDepthWrite(false)
                .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
        builder = blend == null ? builder.withoutBlend() : builder.withBlend(blend);
        for (String sampler : samplers) {
            builder = builder.withSampler(sampler);
        }
        return RenderPipelines.register(builder.build());
    }

    /** A colour-only target that follows the given size (created or resized as needed). */
    public static RenderTarget ensure(@Nullable RenderTarget target, String name, int width, int height) {
        if (target == null) {
            return new TextureTarget("EdMoonlight " + name, width, height, false);
        }
        if (target.width != width || target.height != height) {
            target.resize(width, height);
        }
        return target;
    }

    public static void clear(RenderTarget target) {
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(target.getColorTexture(), 0);
    }

    /**
     * One full-screen pass into {@code to}. {@code textures} alternate sampler name and {@link GpuTextureView}
     * ("InSampler", view, "MaskSampler", view2 ...). {@code linear} picks the filtering of every input.
     */
    public static void run(RenderPipeline pipeline, RenderTarget to, float[] params, boolean linear, Object... textures) {
        GpuBuffer ubo = upload(params);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "EdMoonlight postfx", to.getColorTextureView(), OptionalInt.empty(), null, OptionalDouble.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("EdParams", ubo);
            for (int i = 0; i + 1 < textures.length; i += 2) {
                pass.bindTexture((String) textures[i], (GpuTextureView) textures[i + 1],
                        RenderSystem.getSamplerCache().getClampToEdge(linear ? FilterMode.LINEAR : FilterMode.NEAREST));
            }
            pass.draw(0, 3);
        }
    }

    /** Each pass gets its own buffer from a small pool, so a later pass in the same frame cannot overwrite earlier params. */
    private static GpuBuffer upload(float[] params) {
        int slot = next;
        next = (next + 1) % POOL;
        if (buffers[slot] == null) {
            buffers[slot] = RenderSystem.getDevice().createBuffer(() -> "EdMoonlight postfx params", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UBO_BYTES);
        }
        ByteBuffer data = ByteBuffer.allocateDirect(UBO_BYTES).order(ByteOrder.nativeOrder());
        for (int i = 0; i < PARAMS; i++) {
            data.putFloat(i < params.length ? params[i] : 0.0F);
        }
        data.flip();
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffers[slot].slice(), data);
        return buffers[slot];
    }
}
