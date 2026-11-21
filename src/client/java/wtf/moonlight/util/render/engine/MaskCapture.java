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
import net.minecraft.client.gui.navigation.ScreenRectangle;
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
    private static @Nullable ScreenRectangle bounds;
    private static boolean collecting;

    private MaskCapture() {
    }

    public static boolean collecting() {
        return collecting;
    }

    public static void begin() {
        shapes.clear();
        bounds = null;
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
        bounds = bounds(shapes);
        PostFx.clear(target);
        rasterize(shapes, target, "EdMoonlight mask");
        shapes.clear();
        return true;
    }

    public static @Nullable ScreenRectangle bounds() {
        return bounds;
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
                        && Objects.equals(elements.get(j).textureSetup(), first.textureSetup())
                        && Objects.equals(elements.get(j).scissorArea(), first.scissorArea())) {
                    elements.get(j).buildVertices(builder);
                    j++;
                }
                draw(label, first.pipeline(), first.textureSetup(), first.scissorArea(), builder.build(), target);
                i = j;
            }
        } finally {
            if (savedProjection != null) {
                RenderSystem.setProjectionMatrix(savedProjection, savedType);
            }
        }
    }

    private static void draw(String label, RenderPipeline pipeline, TextureSetup texture, @Nullable ScreenRectangle scissor,
                             @Nullable MeshData mesh, RenderTarget target) {
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                .writeTransform(new Matrix4f().setTranslation(0.0F, 0.0F, -11000.0F), new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
        java.util.function.Consumer<com.mojang.blaze3d.systems.RenderPass> clip = null;
        if (scissor != null) {
            // same as GuiRenderer.enableScissor: shapes under a scissor (scrolled lists ...) only mark their visible part
            int scale = Minecraft.getInstance().getWindow().getGuiScale();
            int tw = target.width, th = target.height;
            int left = Math.max(0, Math.min(tw, scissor.left() * scale));
            int right = Math.max(left, Math.min(tw, scissor.right() * scale));
            int top = Math.max(0, Math.min(th, scissor.top() * scale));
            int bottom = Math.max(top, Math.min(th, scissor.bottom() * scale));
            if (right <= left || bottom <= top) {
                if (mesh != null) mesh.close();
                return;
            }
            clip = pass -> pass.enableScissor(left, th - bottom, right - left, bottom - top);
        }
        ImmediateDraw.draw(label, pipeline, mesh, target.getColorTextureView(), null, transforms, texture, clip);
    }

    private static @Nullable ScreenRectangle bounds(List<ShapeElement> elements) {
        if (elements.isEmpty()) {
            return null;
        }
        int left = Integer.MAX_VALUE;
        int top = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;
        int bottom = Integer.MIN_VALUE;
        for (ShapeElement element : elements) {
            ScreenRectangle rect = element.bounds();
            if (rect == null) {
                continue;
            }
            left = Math.min(left, rect.left());
            top = Math.min(top, rect.top());
            right = Math.max(right, rect.right());
            bottom = Math.max(bottom, rect.bottom());
        }
        return left == Integer.MAX_VALUE
                ? null
                : new ScreenRectangle(left, top, Math.max(1, right - left), Math.max(1, bottom - top));
    }
}
