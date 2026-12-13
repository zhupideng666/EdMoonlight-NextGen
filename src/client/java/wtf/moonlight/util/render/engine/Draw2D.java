package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Immediate-style 2D drawing for the client, on top of 1.21's deferred GUI renderer.
 * Every call submits a {@link ShapeElement} to the {@link GuiGraphicsExtractor} that is current in {@link RenderContext};
 * the vanilla GUI renderer keeps submission order for overlapping elements, so drawing order behaves like 1.8.
 *
 * Colours are ARGB ints. Coordinates are GUI coordinates (affected by {@code graphics.pose()}).
 */
public final class Draw2D {
    public static final float MODE_FILL = 0;
    public static final float MODE_OUTLINE = 1;
    public static final float MODE_SHADOW = 2;
    public static final float MODE_ARC = 3;
    public static final float MODE_PLAIN = 4;

    private static final float[] NO_UV = new float[8];
    private static final float[] FULL_UV = {0, 0, 0, 1, 1, 1, 1, 0};

  /** Rounded clip regions (shader based, anti-aliased), in post-pose GUI coordinates. */
    private static final Deque<float[]> CLIPS = new ArrayDeque<>();
  /** Colour remapper used by gradient masks (1.8 applyGradient*). */
    private static final Deque<ColorMapper> COLOR_MAPPERS = new ArrayDeque<>();

  /**
  * Shader2DEvent passes of the 1.8 client. In BLUR / SHADOW / GLOW passes, filled shapes drawn by handlers are
  * turned into a frosted-blur backdrop, a soft shadow or an additive glow of the same shape; text is skipped.
  */
    public enum Pass {
        NORMAL, BLUR, SHADOW, GLOW
    }

    private static Pass pass = Pass.NORMAL;
    private static float passSoftness = 8.0F;

    private Draw2D() {
    }

    public static void setPass(Pass newPass, float softness) {
        pass = newPass;
        passSoftness = softness;
    }

    public static Pass pass() {
        return pass;
    }

  // ---------------------------------------------------------------- blur

  /** Frosted glass: the blurred scene behind this rounded rectangle. */
    public static void blur(float x, float y, float w, float h, float radius, float alpha) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        TextureSetup texture = BlurEngine.texture();
        if (g == null || texture == null || w <= 0 || h <= 0) return;
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        var window = net.minecraft.client.Minecraft.getInstance().getWindow();
        float guiW = (float) window.getWidth() / window.getGuiScale();
        float guiH = (float) window.getHeight() / window.getGuiScale();
        float x0 = x - 1, y0 = y - 1, x1 = x + w + 1, y1 = y + h + 1;
        float[] xs = {x0, x0, x1, x1};
        float[] ys = {y0, y1, y1, y0};
        float[] uv = new float[8];
        Vector2f p = new Vector2f();
        for (int i = 0; i < 4; i++) {
            pose.transformPosition(xs[i], ys[i], p);
            uv[i * 2] = p.x / guiW;
            uv[i * 2 + 1] = 1.0F - p.y / guiH;
        }
        int color = Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | 0xFFFFFF;
        Pass saved = pass;
        pass = Pass.NORMAL;
        submit(g, MoonPipelines.SHAPE_TEX, texture, xs, ys, new int[]{color, color, color, color}, uv,
                x + w / 2, y + h / 2, w / 2, h / 2, radius, 0, 0, MODE_FILL, 0, 0);
        pass = saved;
    }

    @FunctionalInterface
    public interface ColorMapper {
  /** @param x,y post-pose GUI position of the vertex */
        int map(int argb, float x, float y);
    }

  // ---------------------------------------------------------------- rectangles

    public static void rect(float x, float y, float w, float h, int color) {
        quadShape(x, y, w, h, color, color, color, color, 0, 0, 0, MODE_PLAIN);
    }

  /** Four-corner gradient: top-left, top-right, bottom-left, bottom-right. */
    public static void gradient(float x, float y, float w, float h, int tl, int tr, int bl, int br) {
        quadShape(x, y, w, h, tl, tr, bl, br, 0, 0, 0, MODE_PLAIN);
    }

    public static void gradientHorizontal(float x, float y, float w, float h, int left, int right) {
        gradient(x, y, w, h, left, right, left, right);
    }

    public static void gradientVertical(float x, float y, float w, float h, int top, int bottom) {
        gradient(x, y, w, h, top, top, bottom, bottom);
    }

    public static void round(float x, float y, float w, float h, float radius, int color) {
        quadShape(x, y, w, h, color, color, color, color, radius, 0, 0, MODE_FILL);
    }

    public static void roundGradient(float x, float y, float w, float h, float radius, int tl, int tr, int bl, int br) {
        quadShape(x, y, w, h, tl, tr, bl, br, radius, 0, 0, MODE_FILL);
    }

  /**
  * Vertical gradient bars as one GUI element. Each bar is x, y, width, height, radius;
  * the used part of the array is copied because GUI vertices are built after HUD extraction.
  */
    public static void roundGradientBars(float[] bars, int count, int top, int bottom) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null || count <= 0) return;
        if (pass != Pass.NORMAL || maskCapture != null || !COLOR_MAPPERS.isEmpty()) {
            for (int i = 0; i < count; i++) {
                int o = i * 5;
                roundGradient(bars[o], bars[o + 1], bars[o + 2], bars[o + 3], bars[o + 4], top, top, bottom, bottom);
            }
            return;
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int o = i * 5;
            minX = Math.min(minX, bars[o] - 1.0F);
            minY = Math.min(minY, bars[o + 1] - 1.0F);
            maxX = Math.max(maxX, bars[o] + bars[o + 2] + 1.0F);
            maxY = Math.max(maxY, bars[o + 1] + bars[o + 3] + 1.0F);
        }
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        ScreenRectangle scissor = g.scissorStack.peek();
        ScreenRectangle bounds = bounds(new float[]{minX, minX, maxX, maxX}, new float[]{minY, maxY, maxY, minY}, pose, scissor);
        if (bounds == null) return;
        float[] clip = CLIPS.peek();
        g.guiRenderState.addGuiElement(new RoundGradientBatchElement(MoonPipelines.SHAPE, TextureSetup.noTexture(), pose,
                java.util.Arrays.copyOf(bars, count * 5), count, top, bottom,
                clip != null ? clip[0] : 0, clip != null ? clip[1] : 0, clip != null ? clip[2] : 0, clip != null ? clip[3] : 0,
                clip != null ? clip[4] : 0, scissor, bounds));
    }

    public static void roundOutline(float x, float y, float w, float h, float radius, float width, int color) {
        quadShape(x, y, w, h, color, color, color, color, radius, width, 0, MODE_OUTLINE);
    }

    public static void roundOutlineGradient(float x, float y, float w, float h, float radius, float width, int tl, int tr, int bl, int br) {
        quadShape(x, y, w, h, tl, tr, bl, br, radius, width, 0, MODE_OUTLINE);
    }

  /** Soft shadow / glow around a rounded rectangle, fading out over {@code softness} pixels. */
    public static void shadow(float x, float y, float w, float h, float radius, float softness, int color) {
        quadShape(x, y, w, h, color, color, color, color, radius, 0, softness, MODE_SHADOW);
    }

    public static void glow(float x, float y, float w, float h, float radius, float softness, int color) {
        submitShape(MoonPipelines.SHAPE_ADDITIVE, TextureSetup.noTexture(), x, y, w, h, color, color, color, color, NO_UV,
                radius, 0, softness, MODE_SHADOW, 0, 0);
    }

  // ---------------------------------------------------------------- circles

    public static void circle(float cx, float cy, float r, int color) {
        quadShape(cx - r, cy - r, r * 2, r * 2, color, color, color, color, r, 0, 0, MODE_FILL);
    }

    public static void circleOutline(float cx, float cy, float r, float width, int color) {
        quadShape(cx - r, cy - r, r * 2, r * 2, color, color, color, color, r, width, 0, MODE_OUTLINE);
    }

  /**
  * Ring segment. Angles in degrees, clockwise from 12 o'clock; {@code r} is the outer radius.
  */
    public static void arc(float cx, float cy, float r, float thickness, float startDeg, float endDeg, int color) {
        float start = (float) Math.toRadians(Math.min(startDeg, endDeg));
        float end = (float) Math.toRadians(Math.max(startDeg, endDeg));
        submitShape(MoonPipelines.SHAPE, TextureSetup.noTexture(), cx - r, cy - r, r * 2, r * 2, color, color, color, color, NO_UV,
                r, thickness, 0, MODE_ARC, start, end);
    }

  // ---------------------------------------------------------------- textures

    public static void texture(TextureSetup texture, float x, float y, float w, float h, float u0, float v0, float u1, float v1, int color) {
        textureRound(texture, x, y, w, h, u0, v0, u1, v1, 0, color);
    }

    public static void textureRound(TextureSetup texture, float x, float y, float w, float h,
                                    float u0, float v0, float u1, float v1, float radius, int color) {
        float[] uv = {u0, v0, u0, v1, u1, v1, u1, v0};
        submitShape(MoonPipelines.SHAPE_TEX, texture, x, y, w, h, color, color, color, color, uv,
                radius, 0, 0, radius > 0 ? MODE_FILL : MODE_PLAIN, 0, 0);
    }

  /** Textured rect on another textured pipeline of {@link MoonPipelines} (premultiplied, tint …); honours the clip stack. */
    public static void texture(RenderPipeline pipeline, TextureSetup texture, float x, float y, float w, float h, float u0, float v0, float u1, float v1, int color) {
        float[] uv = {u0, v0, u0, v1, u1, v1, u1, v0};
        submitShape(pipeline, texture, x, y, w, h, color, color, color, color, uv, 0, 0, 0, MODE_PLAIN, 0, 0);
    }

    public static void texture(TextureSetup texture, float x, float y, float w, float h, int color) {
        texture(texture, x, y, w, h, 0, 0, 1, 1, color);
    }

  // ---------------------------------------------------------------- free-form

  /** Arbitrary convex quad, corners in order. */
    public static void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int c0, int c1, int c2, int c3) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null) return;
        float[] xs = {x0, x1, x2, x3};
        float[] ys = {y0, y1, y2, y3};
        int[] colors = {c0, c1, c2, c3};
        submit(g, MoonPipelines.SHAPE, TextureSetup.noTexture(), xs, ys, colors, NO_UV, 0, 0, 1, 1, 0, 0, 0, MODE_PLAIN, 0, 0);
    }

  /** Arbitrary textured quad (corners in order, each with uv and colour). */
    public static void texturedQuad(TextureSetup texture,
                                    float x0, float y0, float u0, float v0, int c0,
                                    float x1, float y1, float u1, float v1, int c1,
                                    float x2, float y2, float u2, float v2, int c2,
                                    float x3, float y3, float u3, float v3, int c3) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null) return;
        submit(g, MoonPipelines.SHAPE_TEX, texture, new float[]{x0, x1, x2, x3}, new float[]{y0, y1, y2, y3},
                new int[]{c0, c1, c2, c3}, new float[]{u0, v0, u1, v1, u2, v2, u3, v3}, 0, 0, 1, 1, 0, 0, 0, MODE_PLAIN, 0, 0);
    }

  /**
  * Many free-form quads (4 corners each: xy[8 per quad], uv[8 per quad], colors[4 per quad]) as one GUI element.
  * GuiRenderState.addGuiElement scans every element already in the layer, so one element per triangle made
  * a frame with many legacy-GL arcs quadratic. Blur/shadow/glow passes and mask capture keep the per-quad path.
  */
    public static void quads(@org.jspecify.annotations.Nullable TextureSetup texture, float[] xy, float[] uv, int[] colors, int quadCount) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null || quadCount <= 0) return;
        if (pass != Pass.NORMAL || maskCapture != null) {
            for (int q = 0; q < quadCount; q++) {
                int o = q * 8, c = q * 4;
                if (texture != null) {
                    texturedQuad(texture, xy[o], xy[o + 1], uv[o], uv[o + 1], colors[c], xy[o + 2], xy[o + 3], uv[o + 2], uv[o + 3], colors[c + 1],
                            xy[o + 4], xy[o + 5], uv[o + 4], uv[o + 5], colors[c + 2], xy[o + 6], xy[o + 7], uv[o + 6], uv[o + 7], colors[c + 3]);
                } else {
                    quad(xy[o], xy[o + 1], xy[o + 2], xy[o + 3], xy[o + 4], xy[o + 5], xy[o + 6], xy[o + 7],
                            colors[c], colors[c + 1], colors[c + 2], colors[c + 3]);
                }
            }
            return;
        }
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        int vertices = quadCount * 4;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        Vector2f p = new Vector2f();
        ColorMapper mapper = COLOR_MAPPERS.peek();
        int[] cols = java.util.Arrays.copyOf(colors, vertices);
        for (int v = 0; v < vertices; v++) {
            pose.transformPosition(xy[v * 2], xy[v * 2 + 1], p);
            minX = Math.min(minX, p.x);
            minY = Math.min(minY, p.y);
            maxX = Math.max(maxX, p.x);
            maxY = Math.max(maxY, p.y);
            if (mapper != null) cols[v] = mapper.map(cols[v], p.x, p.y);
        }
        int x0 = (int) Math.floor(minX), y0 = (int) Math.floor(minY);
        ScreenRectangle rect = new ScreenRectangle(x0, y0, Math.max(1, (int) Math.ceil(maxX) - x0), Math.max(1, (int) Math.ceil(maxY) - y0));
        ScreenRectangle scissor = g.scissorStack.peek();
        ScreenRectangle bounds = scissor != null ? scissor.intersection(rect) : rect;
        if (bounds == null) return;
        float[] clip = CLIPS.peek();
        g.guiRenderState.addGuiElement(new QuadBatchElement(texture != null ? MoonPipelines.SHAPE_TEX : MoonPipelines.SHAPE,
                texture != null ? texture : TextureSetup.noTexture(), pose,
                java.util.Arrays.copyOf(xy, vertices * 2), java.util.Arrays.copyOf(uv, vertices * 2), cols, quadCount,
                clip != null ? clip[0] : 0, clip != null ? clip[1] : 0, clip != null ? clip[2] : 0, clip != null ? clip[3] : 0,
                clip != null ? clip[4] : 0, scissor, bounds));
    }

    public static void triangle(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        quad(x0, y0, x1, y1, x2, y2, x2, y2, color, color, color, color);
    }

    public static void line(float x0, float y0, float x1, float y1, float width, int color) {
        line(x0, y0, x1, y1, width, color, color);
    }

    public static void line(float x0, float y0, float x1, float y1, float width, int c0, int c1) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) return;
        float nx = -dy / len * width * 0.5f, ny = dx / len * width * 0.5f;
        quad(x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, c0, c0, c1, c1);
    }

  /** Convex polygon as a triangle fan. */
    public static void polygon(float[] xs, float[] ys, int color) {
        for (int i = 1; i + 1 < xs.length; i++) {
            triangle(xs[0], ys[0], xs[i], ys[i], xs[i + 1], ys[i + 1], color);
        }
    }

  // ---------------------------------------------------------------- clipping / colour masks

  /** Starts a rounded clip region; everything drawn until {@link #popClip()} is masked to it. */
    public static void pushClip(float x, float y, float w, float h, float radius) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        pushClip(x, y, w, h, radius, g != null ? new Matrix3x2f(g.pose()) : new Matrix3x2f());
    }

  /** Clip in screen (GUI) coordinates, ignoring the current pose: 1.8 glScissor. */
    public static void pushClipScreen(float x, float y, float w, float h) {
        pushClip(x, y, w, h, 0.0F, new Matrix3x2f());
    }

    private static void pushClip(float x, float y, float w, float h, float radius, Matrix3x2f pose) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        Vector2f a = pose.transformPosition(x, y, new Vector2f());
        Vector2f b = pose.transformPosition(x + w, y + h, new Vector2f());
        float[] clip = {Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y), radius};
        float[] parent = CLIPS.peek();
        if (parent != null) {
            clip[0] = Math.max(clip[0], parent[0]);
            clip[1] = Math.max(clip[1], parent[1]);
            clip[2] = Math.min(clip[2], parent[2]);
            clip[3] = Math.min(clip[3], parent[3]);
        }
        CLIPS.push(clip);
        if (g != null) {
  // coarse scissor as well, so vanilla elements (items, vanilla text) are cut too
  // clip is already in screen space; enableScissor would transform it by the pose again
            g.pose().pushMatrix();
            g.pose().identity();
            g.enableScissor((int) Math.floor(clip[0]), (int) Math.floor(clip[1]), (int) Math.ceil(clip[2]), (int) Math.ceil(clip[3]));
            g.pose().popMatrix();
        }
    }

  /** Rounded clip in screen (GUI) coordinates (StencilUtil masks are already transformed). */
    public static void pushClipScreenRounded(float x, float y, float w, float h, float radius) {
        pushClip(x, y, w, h, radius, new Matrix3x2f());
    }

  // ---------------------------------------------------------------- 1.8 stencil masks (StencilUtil)

  /** Non-null while StencilUtil records a mask: {minX, minY, maxX, maxY, radius, shapes}. */
    private static float @org.jspecify.annotations.Nullable [] maskCapture;

    public static void beginMaskCapture() {
        maskCapture = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, 0.0F, 0.0F};
    }

  /** Ends recording; returns {minX, minY, maxX, maxY, radius} in screen coordinates, or null when nothing was drawn. */
    public static float @org.jspecify.annotations.Nullable [] endMaskCapture() {
        float[] m = maskCapture;
        maskCapture = null;
        if (m == null || m[5] == 0.0F) {
            return null;
        }
  // several shapes: their union is not one rounded rect, keep the rectangle
        return new float[]{m[0], m[1], m[2], m[3], m[5] == 1.0F ? m[4] : 0.0F};
    }

  /** True when the shape was taken as mask geometry (not drawn). */
    private static boolean captureMask(float[] xs, float[] ys, Matrix3x2f pose, float radius) {
        float[] m = maskCapture;
        if (m == null) {
            return false;
        }
        Vector2f p = new Vector2f();
        for (int i = 0; i < xs.length; i++) {
            pose.transformPosition(xs[i], ys[i], p);
            m[0] = Math.min(m[0], p.x);
            m[1] = Math.min(m[1], p.y);
            m[2] = Math.max(m[2], p.x);
            m[3] = Math.max(m[3], p.y);
        }
  // radius in screen units (uniform GUI scale)
        float scale = (float) Math.sqrt(Math.abs(pose.m00 * pose.m11 - pose.m01 * pose.m10));
        m[4] = Math.max(m[4], radius * scale);
        m[5]++;
        return true;
    }

    public static void popClip() {
        if (CLIPS.poll() != null) {
            GuiGraphicsExtractor g = RenderContext.graphics();
            if (g != null) g.disableScissor();
        }
    }

    public static void pushColorMapper(ColorMapper mapper) {
        COLOR_MAPPERS.push(mapper);
    }

    public static void popColorMapper() {
        COLOR_MAPPERS.poll();
    }

  /** Clears per-frame state; called by the hooks at the start of each GUI frame. */
    public static void resetFrame() {
        CLIPS.clear();
        COLOR_MAPPERS.clear();
    }

  // ---------------------------------------------------------------- batched textured quads (text)

  /** Collects axis-aligned textured quads sharing one texture, submitted as a single element. */
    public static final class QuadBatch {
        private final TextureSetup texture;
        private float[] xy = new float[64];
        private float[] uv = new float[64];
        private int[] colors = new int[32];
        private int quads;

        public QuadBatch(TextureSetup texture) {
            this.texture = texture;
        }

        public TextureSetup texture() {
            return this.texture;
        }

        public boolean isEmpty() {
            return this.quads == 0;
        }

        public void add(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int color) {
            int v = this.quads * 4;
            if ((v + 4) * 2 > this.xy.length) {
                this.xy = java.util.Arrays.copyOf(this.xy, this.xy.length * 2);
                this.uv = java.util.Arrays.copyOf(this.uv, this.uv.length * 2);
                this.colors = java.util.Arrays.copyOf(this.colors, this.colors.length * 2);
            }
            put(v, x0, y0, u0, v0, color);
            put(v + 1, x0, y1, u0, v1, color);
            put(v + 2, x1, y1, u1, v1, color);
            put(v + 3, x1, y0, u1, v0, color);
            this.quads++;
        }

        private void put(int v, float x, float y, float u, float t, int color) {
            this.xy[v * 2] = x;
            this.xy[v * 2 + 1] = y;
            this.uv[v * 2] = u;
            this.uv[v * 2 + 1] = t;
            this.colors[v] = color;
        }

        public void submit() {
            if (this.quads == 0) return;
            if (pass != Pass.NORMAL) {
  // text and images are not part of blur/shadow/glow passes
                this.quads = 0;
                return;
            }
            GuiGraphicsExtractor g = RenderContext.graphics();
            if (g == null) {
                this.quads = 0;
                return;
            }
            Matrix3x2f pose = new Matrix3x2f(g.pose());
            int vertices = this.quads * 4;
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            Vector2f p = new Vector2f();
            ColorMapper mapper = COLOR_MAPPERS.peek();
            for (int v = 0; v < vertices; v++) {
                pose.transformPosition(this.xy[v * 2], this.xy[v * 2 + 1], p);
                minX = Math.min(minX, p.x);
                minY = Math.min(minY, p.y);
                maxX = Math.max(maxX, p.x);
                maxY = Math.max(maxY, p.y);
                if (mapper != null) this.colors[v] = mapper.map(this.colors[v], p.x, p.y);
            }
            int x0 = (int) Math.floor(minX), y0 = (int) Math.floor(minY);
            ScreenRectangle rect = new ScreenRectangle(x0, y0, Math.max(1, (int) Math.ceil(maxX) - x0), Math.max(1, (int) Math.ceil(maxY) - y0));
            ScreenRectangle scissor = g.scissorStack.peek();
            ScreenRectangle bounds = scissor != null ? scissor.intersection(rect) : rect;
            if (bounds != null) {
                float[] clip = CLIPS.peek();
                g.guiRenderState.addGuiElement(new QuadBatchElement(MoonPipelines.SHAPE_TEX, this.texture, pose,
                        java.util.Arrays.copyOf(this.xy, vertices * 2), java.util.Arrays.copyOf(this.uv, vertices * 2),
                        java.util.Arrays.copyOf(this.colors, vertices), this.quads,
                        clip != null ? clip[0] : 0, clip != null ? clip[1] : 0, clip != null ? clip[2] : 0, clip != null ? clip[3] : 0,
                        clip != null ? clip[4] : 0, scissor, bounds));
            }
            this.quads = 0;
        }
    }

  // ---------------------------------------------------------------- internals

    private static void quadShape(float x, float y, float w, float h, int tl, int tr, int bl, int br,
                                  float radius, float outline, float softness, float mode) {
        submitShape(MoonPipelines.SHAPE, TextureSetup.noTexture(), x, y, w, h, tl, tr, bl, br, NO_UV, radius, outline, softness, mode, 0, 0);
    }

    static void submitShape(RenderPipeline pipeline, TextureSetup texture, float x, float y, float w, float h,
                            int tl, int tr, int bl, int br, float[] uv,
                            float radius, float outline, float softness, float mode, float arcStart, float arcEnd) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null || w <= 0 || h <= 0) return;
        boolean silhouette = pass == Pass.SHADOW && ShadowEngine.collecting() || pass == Pass.BLUR && MaskCapture.collecting();
        if (pass != Pass.NORMAL && !silhouette && mode != MODE_SHADOW && mode != MODE_ARC) {
            Pass current = pass;
            pass = Pass.NORMAL;
            try {
                switch (current) {
                    case BLUR -> blur(x, y, w, h, radius, 1.0F);
                    case SHADOW -> shadow(x, y, w, h, radius, passSoftness, 0x99000000);
                    case GLOW -> glow(x, y, w, h, radius, passSoftness, tl);
                    default -> {
                    }
                }
            } finally {
                pass = current;
            }
            return;
        }
  // room for anti-aliasing / the shadow falloff; plain quads are drawn exactly
        float grow = mode == MODE_SHADOW ? softness : mode == MODE_PLAIN ? 0.0f : 1.0f;
        float x0 = x - grow, y0 = y - grow, x1 = x + w + grow, y1 = y + h + grow;
        float[] uvs = uv;
        if (uv != NO_UV && grow > 0) {
  // extend texture coordinates with the grown quad so the image is not stretched
            float du = (uv[4] - uv[0]) / w * grow, dv = (uv[2] - uv[1]) / h * grow;
            uvs = new float[]{uv[0] - du, uv[1] - dv, uv[2] - du, uv[3] + dv, uv[4] + du, uv[5] + dv, uv[6] + du, uv[7] - dv};
        }
        float[] xs = {x0, x0, x1, x1};
        float[] ys = {y0, y1, y1, y0};
        int[] colors = {tl, bl, br, tr};
        submit(g, pipeline, texture, xs, ys, colors, uvs, x + w / 2, y + h / 2, w / 2, h / 2, radius, outline, softness, mode, arcStart, arcEnd);
    }

    private static void submit(GuiGraphicsExtractor g, RenderPipeline pipeline, TextureSetup texture, float[] xs, float[] ys, int[] colors, float[] uvs,
                               float cx, float cy, float halfW, float halfH, float radius, float outline,
                               float softness, float mode, float arcStart, float arcEnd) {
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        if (maskCapture != null && pass == Pass.NORMAL) {
  // shapes inside the AA margin: take the unexpanded quad
            float gx = (xs[2] - xs[0]) / 2.0F - halfW, gy = (ys[1] - ys[0]) / 2.0F - halfH;
            captureMask(new float[]{xs[0] + gx, xs[2] - gx}, new float[]{ys[0] + gy, ys[1] - gy}, pose, radius);
            return;
        }
        ColorMapper mapper = COLOR_MAPPERS.peek();
        if (mapper != null) {
            Vector2f p = new Vector2f();
            for (int i = 0; i < 4; i++) {
                pose.transformPosition(xs[i], ys[i], p);
                colors[i] = mapper.map(colors[i], p.x, p.y);
            }
        }
        if (pass == Pass.BLUR && MaskCapture.collecting()) {
  // glass mask: faint panels still count as glass (old composite multiplied the mask alpha by 4); boosting per
  // shape keeps the anti-aliased edge, so the composite can use the coverage as is
            for (int i = 0; i < 4; i++) {
                int al = colors[i] >>> 24;
                colors[i] = Math.min(255, al * 4) << 24 | colors[i] & 0xFFFFFF;
            }
        }
        float[] clip = CLIPS.peek();
        ScreenRectangle scissor = g.scissorStack.peek();
        ScreenRectangle bounds = bounds(xs, ys, pose, scissor);
        if (bounds == null) return;
        ShapeElement element = new ShapeElement(pipeline, texture, pose, xs, ys, colors, uvs, cx, cy,
                halfW, halfH, radius, outline, softness, mode, arcStart, arcEnd,
                clip != null ? clip[0] : 0, clip != null ? clip[1] : 0, clip != null ? clip[2] : 0, clip != null ? clip[3] : 0,
                clip != null ? clip[4] : 0, 0, 0, 0, scissor, bounds);
        if (pass == Pass.BLUR && MaskCapture.collecting()) {
  // 1.8 Liquid Glass: BLUR shapes go into the glass mask framebuffer
            MaskCapture.record(element);
            return;
        }
        if (pass == Pass.SHADOW && ShadowEngine.collecting()) {
  // 1.8 drew the SHADOW pass into the silhouette framebuffer, not onto the screen
            ShadowEngine.record(element);
            return;
        }
        g.guiRenderState.addGuiElement(element);
    }

  // ---------------------------------------------------------------- custom shader quads

  /**
  * Quad drawn with a client fragment shader (see {@link MoonPipelines#custom}). The shader receives
  * {@code localPos} = pixel offset from the quad's top-left corner (0..w, 0..h), {@code texCoord} = the given uv rect and 16 free parameters:
  * shapeA = params[0..3], shapeB = params[4..7], clipRect = params[8..11], extra = params[12..15].
  */
    public static void customQuad(RenderPipeline pipeline, TextureSetup texture, float x, float y, float w, float h,
                                  float u0, float v0, float u1, float v1, int color, float[] params) {
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null || w <= 0 || h <= 0) return;
        float[] p = java.util.Arrays.copyOf(params, 16);
        float[] xs = {x, x, x + w, x + w};
        float[] ys = {y, y + h, y + h, y};
        float[] uv = {u0, v0, u0, v1, u1, v1, u1, v0};
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        ScreenRectangle scissor = g.scissorStack.peek();
        ScreenRectangle bounds = bounds(xs, ys, pose, scissor);
        if (bounds == null) return;
        g.guiRenderState.addGuiElement(new ShapeElement(pipeline, texture, pose, xs, ys, new int[]{color, color, color, color}, uv,
                x, y, p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8], p[9], p[10], p[11], p[12], p[13], p[14], p[15],
                scissor, bounds));
    }

    private static ScreenRectangle bounds(float[] xs, float[] ys, Matrix3x2f pose, ScreenRectangle scissor) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        Vector2f p = new Vector2f();
        for (int i = 0; i < 4; i++) {
            pose.transformPosition(xs[i], ys[i], p);
            minX = Math.min(minX, p.x);
            minY = Math.min(minY, p.y);
            maxX = Math.max(maxX, p.x);
            maxY = Math.max(maxY, p.y);
        }
        int x0 = (int) Math.floor(minX), y0 = (int) Math.floor(minY);
        ScreenRectangle rect = new ScreenRectangle(x0, y0, Math.max(1, (int) Math.ceil(maxX) - x0), Math.max(1, (int) Math.ceil(maxY) - y0));
        return scissor != null ? scissor.intersection(rect) : rect;
    }
}
