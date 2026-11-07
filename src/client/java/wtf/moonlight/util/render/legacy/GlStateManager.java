package wtf.moonlight.util.render.legacy;

/**
 * The 1.8 {@code net.minecraft.client.renderer.GlStateManager} API as the client used it, on {@link LegacyGL}.
 * Matrix calls go to the current GUI pose (or the world matrix inside Render3D), colour and texture go to the
 * emulated current state; everything else is accepted and ignored.
 */
public final class GlStateManager {
    private GlStateManager() {
    }

    public static void pushMatrix() {
        LegacyGL.pushMatrix();
    }

    public static void popMatrix() {
        LegacyGL.popMatrix();
    }

    public static void translate(float x, float y, float z) {
        LegacyGL.translate(x, y, z);
    }

    public static void translate(double x, double y, double z) {
        LegacyGL.translate((float) x, (float) y, (float) z);
    }

    public static void scale(float x, float y, float z) {
        LegacyGL.scale(x, y, z);
    }

    public static void scale(double x, double y, double z) {
        LegacyGL.scale((float) x, (float) y, (float) z);
    }

    public static void rotate(float angle, float x, float y, float z) {
        LegacyGL.rotate(angle, x, y, z);
    }

    public static void loadIdentity() {
        LegacyGL.loadIdentity();
    }

    public static void color(float r, float g, float b, float a) {
        LegacyGL.color(r, g, b, a);
    }

    public static void color(float r, float g, float b) {
        LegacyGL.color(r, g, b, 1.0F);
    }

    public static void resetColor() {
        LegacyGL.resetColor();
    }

    public static void bindTexture(int texture) {
        LegacyTextures.bind(texture);
    }

    public static void deleteTexture(int texture) {
        LegacyTextures.delete(texture);
    }

    public static int generateTexture() {
        return LegacyTextures.gen();
    }

    public static void enableTexture2D() {
        LegacyGL.setTexture2D(true);
    }

    public static void disableTexture2D() {
        LegacyGL.setTexture2D(false);
    }

    public static void enableBlend() {
        LegacyGL.setEnabled(0x0BE2, true);
    }

    public static void disableBlend() {
        LegacyGL.setEnabled(0x0BE2, false);
    }

    public static void blendFunc(int src, int dst) {
        LegacyGL.blendFunc(src, dst, src, dst);
    }

    public static void tryBlendFuncSeparate(int a, int b, int c, int d) {
        LegacyGL.blendFunc(a, b, c, d);
    }

    public static void enableAlpha() {
    }

    public static void disableAlpha() {
    }

    public static void alphaFunc(int func, float ref) {
    }

    public static void enableDepth() {
        LegacyGL.setEnabled(0x0B71, true);
    }

    public static void disableDepth() {
        LegacyGL.setEnabled(0x0B71, false);
    }

    public static void depthMask(boolean flag) {
        LegacyGL.depthMask(flag);
    }

    public static void depthFunc(int func) {
    }

    public static void enableCull() {
        LegacyGL.setEnabled(0x0B44, true);
    }

    public static void disableCull() {
        LegacyGL.setEnabled(0x0B44, false);
    }

    public static void enableLighting() {
    }

    public static void disableLighting() {
    }

    public static void enableLight(int light) {
    }

    public static void disableLight(int light) {
    }

    public static void enableColorMaterial() {
    }

    public static void disableColorMaterial() {
    }

    public static void enableRescaleNormal() {
    }

    public static void disableRescaleNormal() {
    }

    public static void enableFog() {
    }

    public static void disableFog() {
    }

    public static void shadeModel(int mode) {
    }

    public static void enablePolygonOffset() {
    }

    public static void disablePolygonOffset() {
    }

    public static void doPolygonOffset(float factor, float units) {
    }

    public static void colorMask(boolean r, boolean g, boolean b, boolean a) {
        LegacyGL.colorMask(r, g, b, a);
    }

    public static void setActiveTexture(int texture) {
    }

    public static void matrixMode(int mode) {
    }

    public static void ortho(double left, double right, double bottom, double top, double zNear, double zFar) {
    }

    public static void viewport(int x, int y, int width, int height) {
    }

    public static void clear(int mask) {
    }

    public static void pushAttrib() {
    }

    public static void popAttrib() {
    }

    public static void enableOutlineMode(int color) {
    }

    public static void disableOutlineMode() {
    }
}
