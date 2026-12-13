package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/** Rounded spectrum bars sharing a pose, vertical gradient and clip, with one GUI overlap check. */
public record RoundGradientBatchElement(
        RenderPipeline pipeline,
        TextureSetup textureSetup,
        Matrix3x2f pose,
        float[] bars,
        int barCount,
        int topColor, int bottomColor,
        float clipX0, float clipY0, float clipX1, float clipY1, float clipRadius,
        @Nullable ScreenRectangle scissorArea,
        @Nullable ScreenRectangle bounds
) implements GuiElementRenderState {
    @Override
    public void buildVertices(VertexConsumer consumer) {
        BufferBuilder buffer = (BufferBuilder) consumer;
        for (int i = 0; i < this.barCount; i++) {
            int o = i * 5;
            float x = this.bars[o], y = this.bars[o + 1];
            float w = this.bars[o + 2], h = this.bars[o + 3], radius = this.bars[o + 4];
            float cx = x + w / 2.0F, cy = y + h / 2.0F;
            for (int v = 0; v < 4; v++) {
                float vx = v < 2 ? x - 1.0F : x + w + 1.0F;
                float vy = v == 0 || v == 3 ? y - 1.0F : y + h + 1.0F;
                buffer.addVertexWith2DPose(this.pose, vx, vy)
                        .setColor(v == 0 || v == 3 ? this.topColor : this.bottomColor)
                        .setUv(0, 0);
                MoonFormats.put(buffer, MoonFormats.LOCAL_POS, vx - cx, vy - cy, 0, 0);
                MoonFormats.put(buffer, MoonFormats.SHAPE_A, w / 2.0F, h / 2.0F, radius, 0);
                MoonFormats.put(buffer, MoonFormats.SHAPE_B, 0, Draw2D.MODE_FILL, 0, 0);
                MoonFormats.put(buffer, MoonFormats.CLIP, this.clipX0, this.clipY0, this.clipX1, this.clipY1);
                MoonFormats.put(buffer, MoonFormats.EXTRA, this.clipRadius, 0, 0, 0);
            }
        }
    }
}
