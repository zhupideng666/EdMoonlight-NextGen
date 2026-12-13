package wtf.moonlight.util.render.engine;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.events.render.Render3DEvent;

/**
 * World → screen projection with the matrices of the last rendered frame (replacement for 1.8's gluProject use).
 * Updated by the Render3D hook; valid for the 2D pass of the same frame.
 */
public final class Projection {
    private static final Matrix4f viewProjection = new Matrix4f();
    private static Vec3 cameraPos = Vec3.ZERO;
    private static boolean valid;

    private Projection() {
    }

    public static void update(Render3DEvent event) {
        cameraPos = event.camera().position();
        Matrix4f view = new Matrix4f().rotation(event.camera().rotation().conjugate(new Quaternionf()));
        viewProjection.set(event.projection()).mul(view);
        valid = true;
    }

    public static Vec3 cameraPos() {
        return cameraPos;
    }

  /**
  * Projects a world position to GUI coordinates.
  *
  * @return {x, y, depth} with depth in [0, 1) for points in front of the camera (like gluProject's window z),
  *  or {@code null} when the point is behind the camera or no frame was rendered yet
  */
    public static float @Nullable [] project2D(double x, double y, double z) {
        return project2DRelative(x - cameraPos.x, y - cameraPos.y, z - cameraPos.z);
    }

  /** Same as {@link #project2D(double, double, double)} for a position relative to the camera (1.8 gluProject input). */
    public static float @Nullable [] project2DRelative(double x, double y, double z) {
        if (!valid) return null;
        Vector4f v = new Vector4f((float) x, (float) y, (float) z, 1.0F);
        viewProjection.transform(v);
        if (v.w <= 1.0E-5F) return null;
        float ndcX = v.x / v.w, ndcY = v.y / v.w, ndcZ = v.z / v.w;
        var window = Minecraft.getInstance().getWindow();
        float guiW = (float) window.getWidth() / window.getGuiScale();
        float guiH = (float) window.getHeight() / window.getGuiScale();
        return new float[]{(ndcX + 1.0F) * 0.5F * guiW, (1.0F - ndcY) * 0.5F * guiH, (ndcZ + 1.0F) * 0.5F};
    }

    public static float @Nullable [] project2D(Vec3 pos) {
        return project2D(pos.x, pos.y, pos.z);
    }
}
