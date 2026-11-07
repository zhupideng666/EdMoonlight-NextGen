package wtf.moonlight.util.render.legacy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * Emulation of the fixed-function OpenGL immediate mode the 1.8 client drew with
 * ({@code glBegin/glVertex/glColor/glEnd}, the GlStateManager matrix stack, the current colour and texture).
 * Primitives are converted to {@link Draw2D} elements (GUI) or {@link Draw3D} geometry (inside a Render3D handler).
 *
 * Only what the client used is emulated: blending is always normal alpha blending, depth/lighting/alpha-test
 * toggles are tracked but have no effect, shaders and framebuffers are not emulated (use the engine).
 */
public final class LegacyGL {
    // GL primitive modes (same numeric values as OpenGL)
    public static final int POINTS = 0, LINES = 1, LINE_LOOP = 2, LINE_STRIP = 3, TRIANGLES = 4, TRIANGLE_STRIP = 5,
            TRIANGLE_FAN = 6, QUADS = 7, QUAD_STRIP = 8, POLYGON = 9;

    private static int mode = -1;
    private static final List<float[]> vertices = new ArrayList<>(); // x, y, z, u, v, color
    private static int color = -1;
    private static float u, v;
    private static float lineWidth = 1.0F;
    private static float pointSize = 1.0F;
    private static boolean texture2D = true;
    private static @Nullable TextureSetup texture;
    private static boolean world;
    private static final Matrix4fStack worldMatrix = new Matrix4fStack(64);
    private static final Map<Integer, Boolean> enabled = new HashMap<>();
    private static boolean scissorActive;
    private static int scissorDepth;

    // display lists: recorded primitives replayed with the current matrix
    private static final Map<Integer, List<Recorded>> lists = new HashMap<>();
    private static @Nullable List<Recorded> recording;
    private static int nextList = 1;

    private record Recorded(int mode, List<float[]> vertices, float lineWidth, @Nullable TextureSetup texture, boolean textured) {
    }

    private LegacyGL() {
    }

    // ---------------------------------------------------------------- context

    /** Called by the Render3D hook: legacy draws go to the world until {@link #endWorld()}. */
    private static @Nullable Boolean depthBeforeWorld;

    public static void beginWorld() {
        // 1.8 world rendering ran with GL_DEPTH_TEST enabled; modules disable it themselves for through-wall drawing
        depthBeforeWorld = isEnabled(0x0B71);
        enabled.put(0x0B71, true);
        world = true;
        worldMatrix.clear();
        worldMatrix.identity();
    }

    public static void endWorld() {
        if (depthBeforeWorld != null) {
            enabled.put(0x0B71, depthBeforeWorld);
            depthBeforeWorld = null;
        }
        world = false;
    }

    public static boolean inWorld() {
        return world;
    }

    // ---------------------------------------------------------------- offscreen (Offscreen.begin/end)

    private static boolean offscreen;
    private static boolean savedWorld;
    private static final Matrix4fStack offscreenMatrix = new Matrix4fStack(64);
    private static int blendSrc = 0x0302, blendDst = 0x0303, blendSrcA = 1, blendDstA = 0x0303;
    private static boolean depthMask = true;

    /** Legacy draws go straight into the bound offscreen target, with the 1.8 GUI model view (z = -2000). */
    public static void beginOffscreen() {
        if (!offscreen) {
            savedWorld = world;
        }
        offscreen = true;
        world = false;
        offscreenMatrix.clear();
        offscreenMatrix.identity();
        offscreenMatrix.translate(0.0F, 0.0F, -2000.0F);
        // 1.8 kept the GL model view (GUI scale / translate of the caller) across bindFramebuffer: carry the 2D pose over
        var g = RenderContext.graphics();
        if (g != null) {
            org.joml.Matrix3x2f p = new org.joml.Matrix3x2f(g.pose());
            offscreenMatrix.mul(new Matrix4f(
                p.m00, p.m01, 0.0F, 0.0F,
                p.m10, p.m11, 0.0F, 0.0F,
                0.0F, 0.0F, 1.0F, 0.0F,
                p.m20, p.m21, 0.0F, 1.0F));
        }
    }

    public static void endOffscreen() {
        offscreen = false;
        world = savedWorld;
    }

    public static boolean inOffscreen() {
        return offscreen;
    }

    /** Current model-view matrix of the offscreen mode (for entity / model renders into the target). */
    public static Matrix4f offscreenMatrix() {
        return offscreenMatrix;
    }

    public static void blendFunc(int src, int dst, int srcA, int dstA) {
        blendSrc = src;
        blendDst = dst;
        blendSrcA = srcA;
        blendDstA = dstA;
    }

    /** glColorMask as a ColorTargetState write mask (offscreen draws only; GUI / world draws ignore it like before). */
    private static int colorWriteMask = com.mojang.blaze3d.pipeline.ColorTargetState.WRITE_ALL;

    public static void colorMask(boolean r, boolean g, boolean b, boolean a) {
        colorWriteMask = (r ? com.mojang.blaze3d.pipeline.ColorTargetState.WRITE_RED : 0)
                | (g ? com.mojang.blaze3d.pipeline.ColorTargetState.WRITE_GREEN : 0)
                | (b ? com.mojang.blaze3d.pipeline.ColorTargetState.WRITE_BLUE : 0)
                | (a ? com.mojang.blaze3d.pipeline.ColorTargetState.WRITE_ALPHA : 0);
    }

    public static int colorWriteMask() {
        return colorWriteMask;
    }

    public static void depthMask(boolean flag) {
        depthMask = flag;
    }

    // ---------------------------------------------------------------- state

    public static void color(float r, float g, float b, float a) {
        color = clamp(a) << 24 | clamp(r) << 16 | clamp(g) << 8 | clamp(b);
    }

    public static void color(int argb) {
        color = argb;
    }

    public static int color() {
        return color;
    }

    public static void resetColor() {
        color = -1;
    }

    public static void texture(@Nullable TextureSetup setup) {
        texture = setup;
    }

    public static @Nullable TextureSetup texture() {
        return texture;
    }

    public static void setTexture2D(boolean on) {
        texture2D = on;
    }

    public static void lineWidth(float width) {
        lineWidth = width;
    }

    public static void pointSize(float size) {
        pointSize = size;
    }

    public static void setEnabled(int cap, boolean on) {
        enabled.put(cap, on);
        if (cap == 0x0DE1) { // GL_TEXTURE_2D
            texture2D = on;
        } else if (cap == 0x0C11 && !on) { // GL_SCISSOR_TEST
            endScissor();
        }
    }

    public static boolean isEnabled(int cap) {
        if (cap == 0x0DE1) return texture2D;
        return enabled.getOrDefault(cap, cap == 0x0BE2 /* GL_BLEND */);
    }

    /** glScissor in window pixels (origin bottom-left) while GL_SCISSOR_TEST is enabled. */
    public static void scissor(int x, int y, int w, int h) {
        endScissor();
        if (!isEnabled(0x0C11)) {
            enabled.put(0x0C11, true);
        }
        var window = Minecraft.getInstance().getWindow();
        float scale = window.getGuiScale();
        float gx = x / scale;
        float gy = (window.getHeight() - y - h) / scale;
        GuiGraphicsExtractor g = RenderContext.graphics();
        if (g == null) return;
        g.pose().pushMatrix();
        g.pose().identity();
        Draw2D.pushClip(gx, gy, w / scale, h / scale, 0);
        g.pose().popMatrix();
        scissorActive = true;
        scissorDepth++;
    }

    private static void endScissor() {
        while (scissorActive && scissorDepth > 0) {
            Draw2D.popClip();
            scissorDepth--;
        }
        scissorActive = false;
    }

    // ---------------------------------------------------------------- matrices

    public static void pushMatrix() {
        if (offscreen) {
            offscreenMatrix.pushMatrix();
        } else if (world) {
            worldMatrix.pushMatrix();
        } else if (RenderContext.graphics() != null) {
            RenderContext.graphics().pose().pushMatrix();
        }
    }

    public static void popMatrix() {
        if (offscreen) {
            offscreenMatrix.popMatrix();
        } else if (world) {
            worldMatrix.popMatrix();
        } else if (RenderContext.graphics() != null) {
            RenderContext.graphics().pose().popMatrix();
        }
    }

    public static void translate(float x, float y, float z) {
        if (offscreen) {
            offscreenMatrix.translate(x, y, z);
        } else if (world) {
            worldMatrix.translate(x, y, z);
        } else if (RenderContext.graphics() != null) {
            RenderContext.graphics().pose().translate(x, y);
        }
    }

    public static void scale(float x, float y, float z) {
        if (offscreen) {
            offscreenMatrix.scale(x, y, z);
        } else if (world) {
            worldMatrix.scale(x, y, z);
        } else if (RenderContext.graphics() != null) {
            RenderContext.graphics().pose().scale(x, y);
        }
    }

    /** glRotate: degrees around an axis. In the GUI only Z rotations exist. */
    public static void rotate(float angle, float x, float y, float z) {
        if (offscreen) {
            Vector3f axis = new Vector3f(x, y, z);
            if (axis.lengthSquared() > 1.0E-12F) {
                offscreenMatrix.rotate((float) Math.toRadians(angle), axis.normalize());
            }
        } else if (world) {
            worldMatrix.rotate((float) Math.toRadians(angle), x, y, z);
        } else if (RenderContext.graphics() != null && Math.abs(z) > 1.0E-4F) {
            RenderContext.graphics().pose().rotate((float) Math.toRadians(angle) * Math.signum(z));
        }
    }

    public static void loadIdentity() {
        if (offscreen) {
            offscreenMatrix.identity();
        } else if (world) {
            worldMatrix.identity();
        } else if (RenderContext.graphics() != null) {
            RenderContext.graphics().pose().identity();
        }
    }

    // ---------------------------------------------------------------- immediate mode

    public static void begin(int primitive) {
        mode = primitive;
        vertices.clear();
    }

    public static void texCoord(float tu, float tv) {
        u = tu;
        v = tv;
    }

    public static void vertex(double x, double y, double z) {
        if (mode < 0) return;
        vertices.add(new float[]{(float) x, (float) y, (float) z, u, v, Float.intBitsToFloat(color)});
    }

    public static void end() {
        if (mode < 0) return;
        List<float[]> verts = new ArrayList<>(vertices);
        int m = mode;
        mode = -1;
        vertices.clear();
        boolean textured = texture2D && texture != null && hasUv(verts);
        if (recording != null) {
            recording.add(new Recorded(m, verts, lineWidth, texture, textured));
            return;
        }
        emit(m, verts, lineWidth, textured ? texture : null);
    }

    /** Draws a primitive built elsewhere (Tessellator emulation). */
    public static void draw(int primitive, List<float[]> verts, boolean hasTexture) {
        boolean textured = hasTexture && texture != null;
        if (recording != null) {
            recording.add(new Recorded(primitive, new ArrayList<>(verts), lineWidth, texture, textured));
            return;
        }
        emit(primitive, verts, lineWidth, textured ? texture : null);
    }

    private static boolean hasUv(List<float[]> verts) {
        for (float[] p : verts) {
            if (p[3] != 0 || p[4] != 0) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- display lists

    public static int genLists(int range) {
        int first = nextList;
        nextList += Math.max(1, range);
        return first;
    }

    public static void newList(int list) {
        recording = new ArrayList<>();
        lists.put(list, recording);
    }

    public static void endList() {
        recording = null;
    }

    public static void callList(int list) {
        List<Recorded> recorded = lists.get(list);
        if (recorded == null) return;
        for (Recorded r : recorded) {
            emit(r.mode, r.vertices, r.lineWidth, r.textured ? r.texture : null);
        }
    }

    public static void deleteLists(int list, int range) {
        for (int i = 0; i < range; i++) lists.remove(list + i);
    }

    // ---------------------------------------------------------------- conversion

    private static int col(float[] p) {
        return Float.floatToRawIntBits(p[5]);
    }

    private static void emit(int m, List<float[]> verts, float width, @Nullable TextureSetup tex) {
        if (verts.isEmpty()) return;
        if (offscreen) {
            emitOffscreen(m, verts, width, tex);
        } else if (world) {
            emitWorld(m, verts, width, tex);
        } else {
            emitGui(m, verts, width, tex);
        }
    }

    private static void emitGui(int m, List<float[]> v, float width, @Nullable TextureSetup tex) {
        int n = v.size();
        switch (m) {
            case POINTS -> {
                for (float[] p : v) Draw2D.circle(p[0], p[1], Math.max(0.5F, pointSize / 2.0F) / guiScale(), col(p));
            }
            case LINES -> {
                for (int i = 0; i + 1 < n; i += 2) line2(v.get(i), v.get(i + 1), width);
            }
            case LINE_STRIP, LINE_LOOP -> {
                for (int i = 0; i + 1 < n; i++) line2(v.get(i), v.get(i + 1), width);
                if (m == LINE_LOOP && n > 2) line2(v.get(n - 1), v.get(0), width);
            }
            case TRIANGLES -> {
                for (int i = 0; i + 2 < n; i += 3) tri2(v.get(i), v.get(i + 1), v.get(i + 2), tex);
            }
            case TRIANGLE_STRIP -> {
                for (int i = 0; i + 2 < n; i++) tri2(v.get(i), v.get(i + 1), v.get(i + 2), tex);
            }
            case TRIANGLE_FAN, POLYGON -> {
                for (int i = 1; i + 1 < n; i++) tri2(v.get(0), v.get(i), v.get(i + 1), tex);
            }
            case QUADS -> {
                for (int i = 0; i + 3 < n; i += 4) quad2(v.get(i), v.get(i + 1), v.get(i + 2), v.get(i + 3), tex);
            }
            case QUAD_STRIP -> {
                for (int i = 0; i + 3 < n; i += 2) quad2(v.get(i), v.get(i + 1), v.get(i + 3), v.get(i + 2), tex);
            }
            default -> {
            }
        }
    }

    private static float guiScale() {
        return Minecraft.getInstance().getWindow().getGuiScale();
    }

    /** glLineWidth is in pixels; GUI coordinates are scaled. */
    private static void line2(float[] a, float[] b, float width) {
        Draw2D.line(a[0], a[1], b[0], b[1], Math.max(0.5F, width) / guiScale(), col(a), col(b));
    }

    private static void tri2(float[] a, float[] b, float[] c, @Nullable TextureSetup tex) {
        quad2(a, b, c, c, tex);
    }

    private static void quad2(float[] a, float[] b, float[] c, float[] d, @Nullable TextureSetup tex) {
        if (tex != null) {
            Draw2D.texturedQuad(tex, a[0], a[1], a[3], a[4], col(a), b[0], b[1], b[3], b[4], col(b),
                    c[0], c[1], c[3], c[4], col(c), d[0], d[1], d[3], d[4], col(d));
        } else {
            Draw2D.quad(a[0], a[1], b[0], b[1], c[0], c[1], d[0], d[1], col(a), col(b), col(c), col(d));
        }
    }

    private static void emitWorld(int m, List<float[]> v, float width, @Nullable TextureSetup tex) {
        // legacy GL state for this primitive (1.8 glBlendFunc(SRC_ALPHA, ONE) = additive), restored afterwards for Draw3D users
        boolean depth = Draw3D.isDepthTest();
        boolean add = Draw3D.isAdditive();
        Draw3D.additive(isEnabled(0x0BE2) && blendDst == 1);
        Draw3D.depthTest(isEnabled(0x0B71));
        try {
            if (tex != null && m != LINES && m != LINE_STRIP && m != LINE_LOOP && m != POINTS) {
                emitWorldTextured(m, v, tex);
            } else {
                emitWorldPlain(m, v, width);
            }
        } finally {
            Draw3D.additive(add);
            Draw3D.depthTest(depth);
        }
    }

    private static void emitWorldPlain(int m, List<float[]> v, float width) {
        Vec3 cam = Draw3D.cameraPos();
        List<Vec3> w = new ArrayList<>(v.size());
        Vector3f t = new Vector3f();
        Matrix4f mat = worldMatrix;
        for (float[] p : v) {
            mat.transformPosition(p[0], p[1], p[2], t);
            // 1.8 world drawing was camera-relative (x - renderPosX); Draw3D takes world coordinates
            w.add(new Vec3(t.x + cam.x, t.y + cam.y, t.z + cam.z));
        }
        int n = w.size();
        switch (m) {
            case LINES -> {
                for (int i = 0; i + 1 < n; i += 2) line3(w, v, i, i + 1, width);
            }
            case LINE_STRIP, LINE_LOOP -> {
                for (int i = 0; i + 1 < n; i++) line3(w, v, i, i + 1, width);
                if (m == LINE_LOOP && n > 2) line3(w, v, n - 1, 0, width);
            }
            case POINTS -> {
                for (int i = 0; i < n; i++) point3(w.get(i), col(v.get(i)));
            }
            case TRIANGLES -> {
                for (int i = 0; i + 2 < n; i += 3) Draw3D.quad(w.get(i), w.get(i + 1), w.get(i + 2), w.get(i + 2), col(v.get(i)));
            }
            case TRIANGLE_STRIP -> {
                for (int i = 0; i + 2 < n; i++) Draw3D.quad(w.get(i), w.get(i + 1), w.get(i + 2), w.get(i + 2), col(v.get(i)));
            }
            case TRIANGLE_FAN, POLYGON -> {
                for (int i = 1; i + 1 < n; i++) Draw3D.quad(w.get(0), w.get(i), w.get(i + 1), w.get(i + 1), col(v.get(i)));
            }
            case QUADS -> {
                for (int i = 0; i + 3 < n; i += 4) Draw3D.quad(w.get(i), w.get(i + 1), w.get(i + 2), w.get(i + 3), col(v.get(i)));
            }
            case QUAD_STRIP -> {
                for (int i = 0; i + 3 < n; i += 2) Draw3D.quad(w.get(i), w.get(i + 1), w.get(i + 3), w.get(i + 2), col(v.get(i)));
            }
            default -> {
            }
        }
    }

    private static void emitOffscreen(int m, List<float[]> v, float width, @Nullable TextureSetup tex) {
        int n = v.size();
        List<float[]> t = new ArrayList<>(n);
        Vector3f p = new Vector3f();
        for (float[] q : v) {
            offscreenMatrix.transformPosition(q[0], q[1], q[2], p);
            t.add(new float[]{p.x, p.y, p.z, q[3], q[4], q[5]});
        }
        List<float[]> quads = new ArrayList<>();
        switch (m) {
            case LINES -> {
                for (int i = 0; i + 1 < n; i += 2) lineQuad(quads, t.get(i), t.get(i + 1), width);
            }
            case LINE_STRIP, LINE_LOOP -> {
                for (int i = 0; i + 1 < n; i++) lineQuad(quads, t.get(i), t.get(i + 1), width);
                if (m == LINE_LOOP && n > 2) lineQuad(quads, t.get(n - 1), t.get(0), width);
            }
            case POINTS -> {
                float h = Math.max(0.5F, pointSize) / 2.0F / guiScale();
                for (float[] q : t) {
                    quads.add(new float[]{q[0] - h, q[1] - h, q[2], q[3], q[4], q[5]});
                    quads.add(new float[]{q[0] - h, q[1] + h, q[2], q[3], q[4], q[5]});
                    quads.add(new float[]{q[0] + h, q[1] + h, q[2], q[3], q[4], q[5]});
                    quads.add(new float[]{q[0] + h, q[1] - h, q[2], q[3], q[4], q[5]});
                }
            }
            case TRIANGLES -> {
                for (int i = 0; i + 2 < n; i += 3) quad(quads, t.get(i), t.get(i + 1), t.get(i + 2), t.get(i + 2));
            }
            case TRIANGLE_STRIP -> {
                for (int i = 0; i + 2 < n; i++) quad(quads, t.get(i), t.get(i + 1), t.get(i + 2), t.get(i + 2));
            }
            case TRIANGLE_FAN, POLYGON -> {
                for (int i = 1; i + 1 < n; i++) quad(quads, t.get(0), t.get(i), t.get(i + 1), t.get(i + 1));
            }
            case QUADS -> {
                for (int i = 0; i + 3 < n; i += 4) quad(quads, t.get(i), t.get(i + 1), t.get(i + 2), t.get(i + 3));
            }
            case QUAD_STRIP -> {
                for (int i = 0; i + 3 < n; i += 2) quad(quads, t.get(i), t.get(i + 1), t.get(i + 3), t.get(i + 2));
            }
            default -> {
            }
        }
        boolean lines = m == LINES || m == LINE_STRIP || m == LINE_LOOP || m == POINTS;
        wtf.moonlight.util.render.engine.Offscreen.drawQuads(quads.toArray(new float[0][]), quads.size(), new Matrix4f(), lines ? null : tex,
                isEnabled(0x0B71) /* GL_DEPTH_TEST */, depthMask, blendSrc, blendDst, blendSrcA, blendDstA, isEnabled(0x0BE2), isEnabled(0x0B44) /* GL_CULL_FACE */);
    }

    private static void quad(List<float[]> out, float[] a, float[] b, float[] c, float[] d) {
        out.add(a);
        out.add(b);
        out.add(c);
        out.add(d);
    }

    /** A line of {@code width} window pixels in the screen plane (the offscreen projection is orthographic in GUI units). */
    private static void lineQuad(List<float[]> out, float[] a, float[] b, float width) {
        float dx = b[0] - a[0], dy = b[1] - a[1];
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        float h = Math.max(0.5F, width) / 2.0F / guiScale();
        float nx = len < 1.0E-6F ? h : -dy / len * h, ny = len < 1.0E-6F ? 0.0F : dx / len * h;
        out.add(new float[]{a[0] + nx, a[1] + ny, a[2], a[3], a[4], a[5]});
        out.add(new float[]{a[0] - nx, a[1] - ny, a[2], a[3], a[4], a[5]});
        out.add(new float[]{b[0] - nx, b[1] - ny, b[2], b[3], b[4], b[5]});
        out.add(new float[]{b[0] + nx, b[1] + ny, b[2], b[3], b[4], b[5]});
    }

    /** Textured world primitives as quads (each quad keeps its own vertex uvs; colour of the first vertex). */
    private static void emitWorldTextured(int m, List<float[]> v, TextureSetup tex) {
        Vec3 cam = Draw3D.cameraPos();
        List<Vec3> w = new ArrayList<>(v.size());
        Vector3f t = new Vector3f();
        for (float[] p : v) {
            worldMatrix.transformPosition(p[0], p[1], p[2], t);
            w.add(new Vec3(t.x + cam.x, t.y + cam.y, t.z + cam.z));
        }
        int n = w.size();
        switch (m) {
            case QUADS -> {
                for (int i = 0; i + 3 < n; i += 4) texQuad(tex, w, v, i, i + 1, i + 2, i + 3);
            }
            case QUAD_STRIP -> {
                for (int i = 0; i + 3 < n; i += 2) texQuad(tex, w, v, i, i + 1, i + 3, i + 2);
            }
            case TRIANGLES -> {
                for (int i = 0; i + 2 < n; i += 3) texQuad(tex, w, v, i, i + 1, i + 2, i + 2);
            }
            case TRIANGLE_STRIP -> {
                for (int i = 0; i + 2 < n; i++) texQuad(tex, w, v, i, i + 1, i + 2, i + 2);
            }
            case TRIANGLE_FAN, POLYGON -> {
                for (int i = 1; i + 1 < n; i++) texQuad(tex, w, v, 0, i, i + 1, i + 1);
            }
            default -> {
            }
        }
    }

    private static void texQuad(TextureSetup tex, List<Vec3> w, List<float[]> v, int a, int b, int c, int d) {
        float[] uv = {v.get(a)[3], v.get(a)[4], v.get(b)[3], v.get(b)[4], v.get(c)[3], v.get(c)[4], v.get(d)[3], v.get(d)[4]};
        Draw3D.texturedQuad(tex, w.get(a), w.get(b), w.get(c), w.get(d), uv, col(v.get(a)));
    }

    /** GL_POINTS in the world: a camera-facing square of {@code pointSize} window pixels (glPointSize). */
    private static void point3(Vec3 p, int color) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.Camera camera = mc.gameRenderer.mainCamera();
        double half = Math.max(0.5F, pointSize) / 2.0 * Draw3D.pixelSize((float) p.distanceTo(camera.position()));
        org.joml.Vector3fc l = camera.leftVector(), u = camera.upVector();
        Vec3 left = new Vec3(l.x() * half, l.y() * half, l.z() * half);
        Vec3 up = new Vec3(u.x() * half, u.y() * half, u.z() * half);
        if (!isEnabled(0x0B10)) {
            Draw3D.quad(p.add(left).add(up), p.add(left).subtract(up), p.subtract(left).subtract(up), p.subtract(left).add(up), color);
            return;
        }
        // GL_POINT_SMOOTH: round points
        int segments = 12;
        Vec3 prev = p.add(left);
        for (int i = 1; i <= segments; i++) {
            double a = Math.PI * 2.0 * i / segments;
            Vec3 next = p.add(left.scale(Math.cos(a))).add(up.scale(Math.sin(a)));
            Draw3D.quad(p, prev, next, next, color);
            prev = next;
        }
    }

    private static void line3(List<Vec3> w, List<float[]> v, int i, int j, float width) {
        Vec3 a = w.get(i), b = w.get(j);
        Draw3D.line(a.x, a.y, a.z, b.x, b.y, b.z, Math.max(0.5F, width), col(v.get(i)), col(v.get(j)));
    }

    private static int clamp(float f) {
        return Math.max(0, Math.min(255, Math.round(f * 255.0F)));
    }
}
