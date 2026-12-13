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
 * One quad of the shape pipeline. Corners are given in local (pre-pose) GUI coordinates in the order
 * top-left, bottom-left, bottom-right, top-right, which is also the order of {@code colors} and {@code uvs}.
 * Shape parameters travel as flat vertex attributes so many shapes batch into a single draw.
 */
public record ShapeElement(
        RenderPipeline pipeline,
        TextureSetup textureSetup,
        Matrix3x2f pose,
        float[] xs, float[] ys,
        int[] colors,
        float[] uvs,
        float centerX, float centerY,
        float halfW, float halfH, float radius, float outline,
        float softness, float mode, float arcStart, float arcEnd,
        float clipX0, float clipY0, float clipX1, float clipY1, float clipRadius,
        float extraY, float extraZ, float extraW,
        @Nullable ScreenRectangle scissorArea,
        @Nullable ScreenRectangle bounds
) implements GuiElementRenderState {

  /** Same shape with every visible vertex at full alpha: rasterised, its alpha is the anti-aliased coverage. */
    ShapeElement withOpaqueColors() {
        int[] c = this.colors.clone();
        for (int i = 0; i < c.length; i++) {
            if ((c[i] >>> 24) != 0) c[i] |= 0xFF000000;
        }
        return new ShapeElement(this.pipeline, this.textureSetup, this.pose, this.xs, this.ys, c, this.uvs,
                this.centerX, this.centerY, this.halfW, this.halfH, this.radius, this.outline,
                this.softness, this.mode, this.arcStart, this.arcEnd,
                this.clipX0, this.clipY0, this.clipX1, this.clipY1, this.clipRadius,
                this.extraY, this.extraZ, this.extraW, this.scissorArea, this.bounds);
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        BufferBuilder buffer = (BufferBuilder) consumer;
        for (int i = 0; i < 4; i++) {
            buffer.addVertexWith2DPose(this.pose, this.xs[i], this.ys[i])
                    .setColor(this.colors[i])
                    .setUv(this.uvs[i * 2], this.uvs[i * 2 + 1]);
            MoonFormats.put(buffer, MoonFormats.LOCAL_POS, this.xs[i] - this.centerX, this.ys[i] - this.centerY, 0, 0);
            MoonFormats.put(buffer, MoonFormats.SHAPE_A, this.halfW, this.halfH, this.radius, this.outline);
            MoonFormats.put(buffer, MoonFormats.SHAPE_B, this.softness, this.mode, this.arcStart, this.arcEnd);
            MoonFormats.put(buffer, MoonFormats.CLIP, this.clipX0, this.clipY0, this.clipX1, this.clipY1);
            MoonFormats.put(buffer, MoonFormats.EXTRA, this.clipRadius, this.extraY, this.extraZ, this.extraW);
        }
    }
}
