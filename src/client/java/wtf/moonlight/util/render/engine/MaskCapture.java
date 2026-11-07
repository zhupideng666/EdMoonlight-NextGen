package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * Captures the shapes {@link Draw2D} submits in the BLUR pass into an offscreen mask instead of drawing them
 * (1.8 drew the Liquid Glass mask into its own framebuffer). The shapes keep their pipeline and colours, so the
 * mask alpha is exactly what the shape would have covered on screen.
 */
public final class MaskCapture {
    private static final net.minecraft.client.renderer.Projection ORTHO = new net.minecraft.client.renderer.Projection();
    private static final List<ShapeElement> shapes = new ArrayList<>();
    private static @Nullable ProjectionMatrixBuffer projectionBuffer;
    private static @Nullable ByteBufferBuilder bytes;
    private static boolean collecting;

    private MaskCapture() {
    }

    public static boolean collecting() {
        return collecting;
    }

    public static void begin() {
        shapes.clear();
        collecting = true;
    }

    static void record(ShapeElement element) {
        shapes.add(element);
    }

    /** Stops capturing; draws what was captured into {@code target} (cleared first). Returns false if nothing was captured. */
    public static boolean end(RenderTarget target) {
        collecting = false;
        if (shapes.isEmpty()) {
            return false;
        }
        PostFx.clear(target);
        rasterize(new ArrayList<>(shapes), target, "EdMoonlight mask");
        shapes.clear();
        return true;
    }

    /** Draws GUI shape elements into {@code target} with the GUI projection (same as GuiRenderer.draw). */
    static void rasterize(List<ShapeElement> elements, RenderTarget target, String label) {
        Minecraft mc = Minecraft.getInstance();
        if (bytes == null) {
            bytes = new ByteBufferBuilder(1 << 16);
        }
        if (projectionBuffer == null) {
            projectionBuffer = new ProjectionMatrixBuffer("EdMoonlight mask");
        }
        ORTHO.setupOrtho(1000.0F, 11000.0F, (float) mc.getWindow().getWidth() / mc.getWindow().getGuiScale(),
                (float) mc.getWindow().getHeight() / mc.getWindow().getGuiScale(), true);
        GpuBufferSlice projection = projectionBuffer.getBuffer(ORTHO);
        GpuBufferSlice savedProjection = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType savedType = RenderSystem.getProjectionType();
        RenderSystem.setProjectionMatrix(projection, ProjectionType.ORTHOGRAPHIC);
        try {
            int i = 0;
            while (i < elements.size()) {
                ShapeElement first = elements.get(i);
                BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, first.pipeline().getVertexFormatBinding(0));
                int j = i;
                while (j < elements.size() && elements.get(j).pipeline() == first.pipeline()
                        && Objects.equals(elements.get(j).textureSetup(), first.textureSetup())) {
                    elements.get(j).buildVertices(builder);
                    j++;
                }
                draw(label, first.pipeline(), first.textureSetup(), builder.build(), target);
                i = j;
            }
        } finally {
            if (savedProjection != null) {
                RenderSystem.setProjectionMatrix(savedProjection, savedType);
            }
        }
    }

    private static void draw(String label, RenderPipeline pipeline, TextureSetup texture, @Nullable MeshData mesh, RenderTarget target) {
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                .writeTransform(new Matrix4f().setTranslation(0.0F, 0.0F, -11000.0F), new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
        ImmediateDraw.draw(label, pipeline, mesh, target.getColorTextureView(), null, transforms, texture, null);
    }
}
