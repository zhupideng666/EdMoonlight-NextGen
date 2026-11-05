package wtf.moonlight.util.render.legacy;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.8 {@code Tessellator} / {@code WorldRenderer} buffer API (begin, pos, tex, color, endVertex, draw),
 * forwarding finished primitives to {@link LegacyGL}.
 */
public final class Tessellator {
    private static final Tessellator INSTANCE = new Tessellator();
    private final WorldRenderer renderer = new WorldRenderer();

    private Tessellator() {
    }

    public static Tessellator getInstance() {
        return INSTANCE;
    }

    public WorldRenderer getWorldRenderer() {
        return this.renderer;
    }

    public WorldRenderer getBuffer() {
        return this.renderer;
    }

    public void draw() {
        this.renderer.finish();
    }

    public static final class WorldRenderer {
        private int mode = -1;
        private boolean textured;
        private boolean colored;
        private final List<float[]> vertices = new ArrayList<>();
        private float x, y, z, u, v;
        private int color = -1;

        public void begin(int glMode, DefaultVertexFormats.Format format) {
            this.mode = glMode;
            this.textured = format.textured();
            this.colored = format.colored();
            this.vertices.clear();
        }

        public WorldRenderer pos(double px, double py, double pz) {
            this.x = (float) px;
            this.y = (float) py;
            this.z = (float) pz;
            this.u = 0;
            this.v = 0;
            this.color = this.colored ? -1 : LegacyGL.color();
            return this;
        }

        public WorldRenderer tex(double tu, double tv) {
            this.u = (float) tu;
            this.v = (float) tv;
            return this;
        }

        public WorldRenderer color(float r, float g, float b, float a) {
            this.color = Math.round(a * 255) << 24 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
            return this;
        }

        public WorldRenderer color(int r, int g, int b, int a) {
            this.color = (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
            return this;
        }

        public WorldRenderer lightmap(int a, int b) {
            return this;
        }

        public WorldRenderer normal(float nx, float ny, float nz) {
            return this;
        }

        public void endVertex() {
            int c = this.colored ? multiply(this.color, LegacyGL.color()) : this.color;
            this.vertices.add(new float[]{this.x, this.y, this.z, this.u, this.v, Float.intBitsToFloat(c)});
        }

        void finish() {
            if (this.mode >= 0) {
                LegacyGL.draw(this.mode, this.vertices, this.textured);
            }
            this.vertices.clear();
            this.mode = -1;
        }

        private static int multiply(int a, int b) {
            int aa = (a >>> 24) * (b >>> 24) / 255, r = (a >> 16 & 0xFF) * (b >> 16 & 0xFF) / 255;
            int g = (a >> 8 & 0xFF) * (b >> 8 & 0xFF) / 255, bl = (a & 0xFF) * (b & 0xFF) / 255;
            return aa << 24 | r << 16 | g << 8 | bl;
        }
    }
}
