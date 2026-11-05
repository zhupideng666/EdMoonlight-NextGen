package wtf.moonlight.util.render.entity;

import com.mojang.blaze3d.vertex.VertexConsumer;
import wtf.moonlight.util.render.engine.Draw3D;

/**
 * Receives model geometry (quads, world coordinates) and draws each quad's edges with {@link Draw3D#line}:
 * 1.8 {@code glPolygonMode(GL_FRONT_AND_BACK, GL_LINE)} around a model render.
 */
public final class WireframeConsumer implements VertexConsumer {
    private final float[] quad = new float[12];
    private int count;
    private int color;
    private float width;

    public WireframeConsumer set(int color, float width) {
        this.color = color;
        this.width = width;
        this.count = 0;
        return this;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        int i = this.count * 3;
        this.quad[i] = x;
        this.quad[i + 1] = y;
        this.quad[i + 2] = z;
        if (++this.count == 4) {
            for (int a = 0; a < 4; a++) {
                int b = (a + 1) % 4;
                Draw3D.line(this.quad[a * 3], this.quad[a * 3 + 1], this.quad[a * 3 + 2], this.quad[b * 3], this.quad[b * 3 + 1], this.quad[b * 3 + 2], this.width, this.color);
            }
            this.count = 0;
        }
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        return this;
    }

    @Override
    public VertexConsumer setColor(int argb) {
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        return this;
    }
}
