package wtf.moonlight.util.render.legacy;

/** 1.8 {@code OpenGlHelper} members the client used; blending/lightmap state has no meaning in the 1.21 renderer. */
public final class OpenGlHelper {
    public static final int defaultTexUnit = 0x84C0;
    public static final int lightmapTexUnit = 0x84C1;
    public static float lastBrightnessX;
    public static float lastBrightnessY;

    private OpenGlHelper() {
    }

    public static void glBlendFunc(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        LegacyGL.blendFunc(srcRgb, dstRgb, srcAlpha, dstAlpha);
    }

    public static void setActiveTexture(int texture) {
    }

    public static void setLightmapTextureCoords(int target, float x, float y) {
        lastBrightnessX = x;
        lastBrightnessY = y;
    }

  /** Framebuffers exist, but 1.8 framebuffer code paths are not emulated: callers fall back to their non-FBO branch. */
    public static boolean isFramebufferEnabled() {
        return true;
    }

    public static void glUniform1(int location, java.nio.IntBuffer values) {
    }

    public static void glUniform1(int location, java.nio.FloatBuffer values) {
    }
}
