package wtf.moonlight.util.render.engine;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render3DEvent;

/**
 * Immediate world-space drawing (ESP boxes, tracers, trails...) for use inside a {@link Render3DEvent} handler.
 * Coordinates are absolute world coordinates; geometry is batched and flushed by {@link #flush()} (called by the
 * Render3D hook after all handlers ran, and whenever depth mode changes).
 *
 * Lines are camera-facing quads, so any width works.
 */
public final class Draw3D {
    public static final RenderPipeline FILLED = RenderPipelines.register(base("world_filled", true).build());
    public static final RenderPipeline FILLED_THROUGH_WALLS = RenderPipelines.register(base("world_filled_xray", false).build());
  /** 1.8 GL_LEQUAL depth test without depth writes (26.2 uses reversed depth: GREATER_THAN_OR_EQUAL). */
    public static final DepthStencilState DEPTH_TEST = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false);

    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 18);
    private static BufferBuilder builder;
    private static Vec3 cameraPos = Vec3.ZERO;
    private static final Matrix4f modelView = new Matrix4f();
    private static final Vector3f cameraLook = new Vector3f(0, 0, -1);
    private static boolean depthTest;
  // state of the batch being built: state setters only record the wanted state, the batch is flushed when geometry
  // with a different state is added (legacy GL toggles blend/depth around every primitive; flushing on each toggle
  // opened one render pass per particle, which is expensive on Vulkan)
    private static boolean batchDepth, batchAdditive;
    private static net.minecraft.client.gui.render.@org.jspecify.annotations.Nullable TextureSetup batchTexture;

    private Draw3D() {
    }

    private static RenderPipeline.Builder base(String name, boolean depth) {
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withLocation(Client.id("pipeline/" + name))
                .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                .withVertexShader("core/position_color")
                .withFragmentShader("core/position_color")
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(false)
                .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS);
        if (depth) {
            builder.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false));
        }
        return builder;
    }

  /** Called by the Render3D hook before handlers run. */
    public static void begin(Render3DEvent event) {
        Camera camera = event.camera();
        cameraPos = camera.position();
        Quaternionf inverse = camera.rotation().conjugate(new Quaternionf());
        modelView.identity().rotation(inverse);
        camera.rotation().transform(cameraLook.set(0, 0, -1));
        depthTest = false;
        additive = false;
        texture = null;
        targetOverride = null;
        updatePixelScale(); // once per frame instead of a tan() + options lookup for every line / point
    }

  /** {@code true}: following geometry is hidden behind blocks; {@code false} (default): drawn through walls. */
    public static void depthTest(boolean enabled) {
        depthTest = enabled;
    }

  /** Camera-rotation model-view of this frame (positions are camera-relative), for custom world pipelines. */
    public static Matrix4f modelView() {
        return modelView;
    }

    public static Vec3 cameraPos() {
        return cameraPos;
    }

  // textured / additive variants (legacy GL world drawing of particles, glow sprites …)
    private static final RenderPipeline[] VARIANTS = new RenderPipeline[8];
    private static net.minecraft.client.gui.render.@org.jspecify.annotations.Nullable TextureSetup texture;
    private static boolean additive;

    private static RenderPipeline variant(boolean textured, boolean depth, boolean add) {
        int i = (textured ? 1 : 0) | (depth ? 2 : 0) | (add ? 4 : 0);
        if (VARIANTS[i] == null) {
            RenderPipeline.Builder b = base("world_" + (textured ? "tex_" : "") + (add ? "add_" : "") + (depth ? "depth" : "xray"), depth);
            if (textured) {
                b = b.withVertexShader("core/position_tex_color").withFragmentShader("core/position_tex_color")
                        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                        .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR);
            }
            if (add) {
                b = b.withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING));
            }
            VARIANTS[i] = RenderPipelines.register(b.build());
        }
        return VARIANTS[i];
    }

    public static boolean isDepthTest() {
        return depthTest;
    }

    public static boolean isAdditive() {
        return additive;
    }

  /** Additive blending (glBlendFunc(SRC_ALPHA, ONE)) for following geometry. */
    public static void additive(boolean enabled) {
        additive = enabled;
    }

    private static void untextured() {
        texture = null;
    }

  /** World quad with a texture (corners a, b, c, d with uvs). Batched per texture. */
    public static void texturedQuad(net.minecraft.client.gui.render.TextureSetup tex, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float[] uv, int color) {
        texture = tex;
        BufferBuilder buf = buffer();
        Vec3[] corners = {a, b, c, d};
        for (int i = 0; i < 4; i++) {
            Vec3 p = corners[i];
            buf.addVertex((float) (p.x - cameraPos.x), (float) (p.y - cameraPos.y), (float) (p.z - cameraPos.z)).setUv(uv[i * 2], uv[i * 2 + 1]).setColor(color);
        }
    }

    private static BufferBuilder buffer() {
        if (builder != null && (batchDepth != depthTest || batchAdditive != additive
                || !java.util.Objects.equals(batchTexture, texture))) {
            flush();
        }
        if (builder == null) {
            batchDepth = depthTest;
            batchAdditive = additive;
            batchTexture = texture;
            builder = new BufferBuilder(BYTES, PrimitiveTopology.QUADS, texture != null ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
        }
        return builder;
    }

  /** Appends one untextured vertex to the current world batch. */
    public static void vertex(double x, double y, double z, int color) {
        untextured();
        buffer().addVertex((float) (x - cameraPos.x), (float) (y - cameraPos.y), (float) (z - cameraPos.z)).setColor(color);
    }

    public static void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        vertex(a.x, a.y, a.z, color);
        vertex(b.x, b.y, b.z, color);
        vertex(c.x, c.y, c.z, color);
        vertex(d.x, d.y, d.z, color);
    }

    public static void filledBox(AABB box, int color) {
        double x0 = box.minX, y0 = box.minY, z0 = box.minZ, x1 = box.maxX, y1 = box.maxY, z1 = box.maxZ;
  // bottom, top, north, south, west, east
        quadRaw(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, color);
        quadRaw(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, color);
        quadRaw(x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, color);
        quadRaw(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, color);
        quadRaw(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, color);
        quadRaw(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, color);
    }

    public static void outlineBox(AABB box, float width, int color) {
        double x0 = box.minX, y0 = box.minY, z0 = box.minZ, x1 = box.maxX, y1 = box.maxY, z1 = box.maxZ;
        line(x0, y0, z0, x1, y0, z0, width, color);
        line(x1, y0, z0, x1, y0, z1, width, color);
        line(x1, y0, z1, x0, y0, z1, width, color);
        line(x0, y0, z1, x0, y0, z0, width, color);
        line(x0, y1, z0, x1, y1, z0, width, color);
        line(x1, y1, z0, x1, y1, z1, width, color);
        line(x1, y1, z1, x0, y1, z1, width, color);
        line(x0, y1, z1, x0, y1, z0, width, color);
        line(x0, y0, z0, x0, y1, z0, width, color);
        line(x1, y0, z0, x1, y1, z0, width, color);
        line(x1, y0, z1, x1, y1, z1, width, color);
        line(x0, y0, z1, x0, y1, z1, width, color);
    }

    public static void line(Vec3 a, Vec3 b, float width, int color) {
        line(a.x, a.y, a.z, b.x, b.y, b.z, width, color, color);
    }

    public static void line(double x0, double y0, double z0, double x1, double y1, double z1, float width, int color) {
        line(x0, y0, z0, x1, y1, z1, width, color, color);
    }

  /**
  * World line of {@code width} pixels (approximately): a quad facing the camera.
  */
    public static void line(double x0, double y0, double z0, double x1, double y1, double z1, float width, int c0, int c1) {
  // no temporary vectors: particle trails / grids draw thousands of lines per frame
        float dx = (float) (x1 - x0), dy = (float) (y1 - y0), dz = (float) (z1 - z0);
        if (dx * dx + dy * dy + dz * dz < 1e-10f) return;
        float ax = (float) (x0 - cameraPos.x), ay = (float) (y0 - cameraPos.y), az = (float) (z0 - cameraPos.z);
        float bx = (float) (x1 - cameraPos.x), by = (float) (y1 - cameraPos.y), bz = (float) (z1 - cameraPos.z);
        float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f, mz = (az + bz) * 0.5f;
        float midSq = mx * mx + my * my + mz * mz;
        float vx = mx, vy = my, vz = mz;
        if (midSq <= 1e-6f) {
            vx = cameraLook.x;
            vy = cameraLook.y;
            vz = cameraLook.z;
        }
  // side = dir x view
        float sx = dy * vz - dz * vy, sy = dz * vx - dx * vz, sz = dx * vy - dy * vx;
        float sideSq = sx * sx + sy * sy + sz * sz;
        if (sideSq < 1e-10f) return;
        float distance = Math.max(0.05f, (float) Math.sqrt(midSq));
  // world size of `width` window pixels at this distance (1.8 glLineWidth is in pixels)
        float half = width * 0.5f * pixelSize(distance);
        float k = half / (float) Math.sqrt(sideSq);
        sx *= k;
        sy *= k;
        sz *= k;
        untextured();
        BufferBuilder buf = buffer();
        buf.addVertex(ax + sx, ay + sy, az + sz).setColor(c0);
        buf.addVertex(ax - sx, ay - sy, az - sz).setColor(c0);
        buf.addVertex(bx - sx, by - sy, bz - sz).setColor(c1);
        buf.addVertex(bx + sx, by + sy, bz + sz).setColor(c1);
    }

  /** World size of one window pixel at {@code distance} from the camera (vertical fov of the options). */
    public static float pixelSize(float distance) {
        return pixelScale * distance;
    }

    private static float pixelScale = 0.001F;

    private static void updatePixelScale() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        double fov = Math.toRadians(mc.options.fov().get());
        pixelScale = (float) (2.0 * Math.tan(fov / 2.0) / Math.max(1, mc.getWindow().getHeight()));
    }

  /** Horizontal circle (ring) on the XZ plane. */
    public static void circle(double cx, double cy, double cz, double radius, float width, int color, int segments) {
        double prevX = cx + radius, prevZ = cz;
        for (int i = 1; i <= segments; i++) {
            double a = Math.PI * 2 * i / segments;
            double x = cx + Math.cos(a) * radius, z = cz + Math.sin(a) * radius;
            line(prevX, cy, prevZ, x, cy, z, width, color);
            prevX = x;
            prevZ = z;
        }
    }

  /** Filled horizontal disc / annulus (inner radius 0 = disc), colours may differ inside and outside. */
    public static void disc(double cx, double cy, double cz, double inner, double outer, int innerColor, int outerColor, int segments) {
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments, a1 = Math.PI * 2 * (i + 1) / segments;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            vertex(cx + c0 * inner, cy, cz + s0 * inner, innerColor);
            vertex(cx + c0 * outer, cy, cz + s0 * outer, outerColor);
            vertex(cx + c1 * outer, cy, cz + s1 * outer, outerColor);
            vertex(cx + c1 * inner, cy, cz + s1 * inner, innerColor);
        }
    }

    private static void quadRaw(double ax, double ay, double az, double bx, double by, double bz,
                                double cx, double cy, double cz, double dx, double dy, double dz, int color) {
        vertex(ax, ay, az, color);
        vertex(bx, by, bz, color);
        vertex(cx, cy, cz, color);
        vertex(dx, dy, dz, color);
    }

    private static @org.jspecify.annotations.Nullable RenderTarget targetOverride;

  /**
  * Following geometry goes into {@code target} (e.g. a glow mask) instead of the main target; {@code null} = main.
  * Flushes what was batched for the previous target first.
  */
    public static void target(@org.jspecify.annotations.Nullable RenderTarget target) {
        flush();
        targetOverride = target;
    }

  /** Draws everything batched so far. */
    public static void flush() {
        if (builder == null) return;
        MeshData mesh = builder.build();
        builder = null;
        if (mesh == null) return;
        RenderTarget target = targetOverride != null ? targetOverride : Minecraft.getInstance().gameRenderer.mainRenderTarget();
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                .writeTransform(modelView, new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
        RenderPipeline pipe = batchTexture == null && !batchAdditive ? (batchDepth ? FILLED : FILLED_THROUGH_WALLS)
                : variant(batchTexture != null, batchDepth, batchAdditive);
        ImmediateDraw.draw("EdMoonlight world draw", pipe, mesh, target.getColorTextureView(),
                target.useDepth ? target.getDepthTextureView() : null, transforms, batchTexture, null);
    }
}
