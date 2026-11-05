package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.MeshData;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import net.minecraft.client.gui.render.TextureSetup;
import org.jspecify.annotations.Nullable;

/**
 * One-off draw of a freshly built mesh (the 26.2 replacement for 1.21's {@code uploadImmediateVertexBuffer}).
 * Vertices go into the command encoder's transient memory (rotated per submitted frame on both the OpenGL and
 * the Vulkan backend), indices come from the shared sequential index buffer of the mesh's topology.
 * The upload happens before the render pass opens, as Vulkan requires.
 */
public final class ImmediateDraw {
    /** Vertex data alignment inside transient memory (all client vertex sizes are multiples of 4). */
    private static final long VERTEX_ALIGNMENT = 16L;

    private ImmediateDraw() {
    }

    /**
     * Draws {@code mesh} (closed afterwards) with {@code pipeline} into {@code color} (+ {@code depth} if the pipeline has a
     * depth state and a depth view is given). {@code transforms} = DynamicTransforms slice, {@code texture} may be null.
     * {@code extra} binds additional uniforms/samplers on the pass before drawing.
     */
    public static void draw(String label, RenderPipeline pipeline, @Nullable MeshData mesh, GpuTextureView color, @Nullable GpuTextureView depth,
                            GpuBufferSlice transforms, @Nullable TextureSetup texture, @Nullable Consumer<RenderPass> extra) {
        if (mesh == null) {
            return;
        }
        try (mesh) {
            MeshData.DrawState state = mesh.drawState();
            if (state.indexCount() <= 0) {
                return;
            }
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            GpuBufferSlice vertices = encoder.transientMemory()
                    .uploadGpu(mesh.vertexBuffer(), VERTEX_ALIGNMENT, GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST);
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(state.primitiveTopology());
            GpuBuffer indexBuffer = indices.getBuffer(state.indexCount());
            GpuTextureView depthView = pipeline.wantsDepthTexture() ? depth : null;
            try (RenderPass pass = encoder.createRenderPass(() -> label, color, Optional.empty(), depthView, OptionalDouble.empty())) {
                pass.setPipeline(pipeline);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", transforms);
                bindTextures(pass, texture);
                if (extra != null) {
                    extra.accept(pass);
                }
                pass.setVertexBuffer(0, vertices);
                pass.setIndexBuffer(indexBuffer, indices.type());
                pass.drawIndexed(state.indexCount(), 1, 0, 0, 0);
            }
        }
    }

    public static void bindTextures(RenderPass pass, @Nullable TextureSetup texture) {
        if (texture == null) {
            return;
        }
        if (texture.texure0() != null) {
            pass.bindTexture("Sampler0", texture.texure0(), texture.sampler0());
        }
        if (texture.texure1() != null) {
            pass.bindTexture("Sampler1", texture.texure1(), texture.sampler1());
        }
        if (texture.texure2() != null) {
            pass.bindTexture("Sampler2", texture.texure2(), texture.sampler2());
        }
    }

    /** A full-screen triangle pass ({@code core/screenquad} vertex shader, no vertex buffer) into {@code target}. */
    public static void screenPass(String label, RenderPipeline pipeline, GpuTextureView target, Consumer<RenderPass> bind) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> label, target, Optional.empty(), null, OptionalDouble.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            bind.accept(pass);
            pass.draw(3, 1, 0, 0);
        }
    }
}
