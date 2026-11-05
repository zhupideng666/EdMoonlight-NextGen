package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/**
 * Many plain textured quads with one texture (a run of glyphs). Each quad has 4 vertices with
 * position (local GUI coords), uv and colour; drawn with the shape pipeline in plain mode, so the
 * current rounded clip still applies.
 */
public record QuadBatchElement(
        RenderPipeline pipeline,
        TextureSetup textureSetup,
        Matrix3x2f pose,
        float[] xy,
        float[] uv,
        int[] colors,
        int quadCount,
        float clipX0, float clipY0, float clipX1, float clipY1, float clipRadius,
        @Nullable ScreenRectangle scissorArea,
        @Nullable ScreenRectangle bounds
) implements GuiElementRenderState {

    @Override
    public void buildVertices(VertexConsumer consumer) {
        BufferBuilder buffer = (BufferBuilder) consumer;
        int vertices = this.quadCount * 4;
        for (int v = 0; v < vertices; v++) {
            buffer.addVertexWith2DPose(this.pose, this.xy[v * 2], this.xy[v * 2 + 1])
                    .setColor(this.colors[v])
                    .setUv(this.uv[v * 2], this.uv[v * 2 + 1]);
            MoonFormats.put(buffer, MoonFormats.LOCAL_POS, 0, 0, 0, 0);
            MoonFormats.put(buffer, MoonFormats.SHAPE_A, 1, 1, 0, 0);
            MoonFormats.put(buffer, MoonFormats.SHAPE_B, 0, Draw2D.MODE_PLAIN, 0, 0);
            MoonFormats.put(buffer, MoonFormats.CLIP, this.clipX0, this.clipY0, this.clipX1, this.clipY1);
            MoonFormats.put(buffer, MoonFormats.EXTRA, this.clipRadius, 0, 0, 0);
        }
    }
}
