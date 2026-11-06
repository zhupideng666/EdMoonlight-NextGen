package wtf.moonlight.util.render.legacy;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * 1.8 client code called LWJGL's {@code GL11} directly. This class has the same names, backed by {@link LegacyGL}
 * (immediate mode, colour, line width, scissor) and no-ops for state that has no meaning in 1.21's renderer.
 * Constants have the real OpenGL values.
 */
public final class GL11 {
    public static final int GL_POINTS = 0, GL_LINES = 1, GL_LINE_LOOP = 2, GL_LINE_STRIP = 3, GL_TRIANGLES = 4,
            GL_TRIANGLE_STRIP = 5, GL_TRIANGLE_FAN = 6, GL_QUADS = 7, GL_QUAD_STRIP = 8, GL_POLYGON = 9;
    public static final int GL_TEXTURE_2D = 0x0DE1, GL_BLEND = 0x0BE2, GL_DEPTH_TEST = 0x0B71, GL_CULL_FACE = 0x0B44,
            GL_ALPHA_TEST = 0x0BC0, GL_LIGHTING = 0x0B50, GL_LINE_SMOOTH = 0x0B20, GL_POLYGON_SMOOTH = 0x0B41,
            GL_POINT_SMOOTH = 0x0B10, GL_SCISSOR_TEST = 0x0C11, GL_STENCIL_TEST = 0x0B90, GL_FOG = 0x0B60,
            GL_COLOR_MATERIAL = 0x0B57, GL_NORMALIZE = 0x0BA1, GL_POLYGON_OFFSET_FILL = 0x8037, GL_POLYGON_OFFSET_LINE = 0x2A02,
            GL_LIGHT0 = 0x4000, GL_LIGHT1 = 0x4001, GL_MULTISAMPLE = 0x809D;
    public static final int GL_SRC_ALPHA = 0x0302, GL_ONE_MINUS_SRC_ALPHA = 0x0303, GL_ONE = 1, GL_ZERO = 0,
            GL_DST_ALPHA = 0x0304, GL_SRC_COLOR = 0x0300, GL_ONE_MINUS_SRC_COLOR = 0x0301, GL_DST_COLOR = 0x0306,
            GL_ONE_MINUS_DST_ALPHA = 0x0305, GL_ONE_MINUS_DST_COLOR = 0x0307;
    public static final int GL_FLAT = 0x1D00, GL_SMOOTH = 0x1D01, GL_LINE_SMOOTH_HINT = 0x0C52, GL_POLYGON_SMOOTH_HINT = 0x0C53,
            GL_PERSPECTIVE_CORRECTION_HINT = 0x0C50, GL_NICEST = 0x1102, GL_FASTEST = 0x1101, GL_DONT_CARE = 0x1100;
    public static final int GL_TEXTURE_MIN_FILTER = 0x2801, GL_TEXTURE_MAG_FILTER = 0x2800, GL_TEXTURE_WRAP_S = 0x2802,
            GL_TEXTURE_WRAP_T = 0x2803, GL_LINEAR = 0x2601, GL_NEAREST = 0x2600, GL_CLAMP = 0x2900, GL_REPEAT = 0x2901,
            GL_TEXTURE_ENV = 0x2300, GL_TEXTURE_ENV_MODE = 0x2200, GL_MODULATE = 0x2100, GL_REPLACE = 0x1E01,
            GL_RGBA = 0x1908, GL_RGB = 0x1907, GL_UNSIGNED_BYTE = 0x1401, GL_FLOAT = 0x1406, GL_INT = 0x1404,
            GL_LINEAR_MIPMAP_LINEAR = 0x2703;
    public static final int GL_PROJECTION = 0x1701, GL_MODELVIEW = 0x1700, GL_PROJECTION_MATRIX = 0x0BA7,
            GL_MODELVIEW_MATRIX = 0x0BA6, GL_VIEWPORT = 0x0BA2;
    public static final int GL_COLOR_BUFFER_BIT = 0x4000, GL_DEPTH_BUFFER_BIT = 0x0100, GL_STENCIL_BUFFER_BIT = 0x0400,
            GL_ALL_ATTRIB_BITS = 0xFFFFF, GL_ENABLE_BIT = 0x2000, GL_CURRENT_BIT = 0x0001, GL_LINE_BIT = 0x0004;
    public static final int GL_ALWAYS = 0x0207, GL_NEVER = 0x0200, GL_EQUAL = 0x0202, GL_NOTEQUAL = 0x0205, GL_LESS = 0x0201,
            GL_LEQUAL = 0x0203, GL_GREATER = 0x0204, GL_GEQUAL = 0x0206, GL_KEEP = 0x1E00, GL_INCR = 0x1E02,
            GL_FRONT_AND_BACK = 0x0408, GL_FILL = 0x1B02, GL_LINE = 0x1B01, GL_FRONT = 0x0404, GL_BACK = 0x0405;
    public static final int GL_COMPILE = 0x1300, GL_COMPILE_AND_EXECUTE = 0x1301, GL_VENDOR = 0x1F00, GL_RENDERER = 0x1F01,
            GL_VERSION = 0x1F02, GL_TRUE = 1, GL_FALSE = 0;

    private GL11() {
    }

    public static void glBegin(int mode) {
        LegacyGL.begin(mode);
    }

    public static void glEnd() {
        LegacyGL.end();
    }

    public static void glVertex2f(float x, float y) {
        LegacyGL.vertex(x, y, 0);
    }

    public static void glVertex2d(double x, double y) {
        LegacyGL.vertex(x, y, 0);
    }

    public static void glVertex2i(int x, int y) {
        LegacyGL.vertex(x, y, 0);
    }

    public static void glVertex3f(float x, float y, float z) {
        LegacyGL.vertex(x, y, z);
    }

    public static void glVertex3d(double x, double y, double z) {
        LegacyGL.vertex(x, y, z);
    }

    public static void glVertex3i(int x, int y, int z) {
        LegacyGL.vertex(x, y, z);
    }

    public static void glTexCoord2f(float u, float v) {
        LegacyGL.texCoord(u, v);
    }

    public static void glTexCoord2d(double u, double v) {
        LegacyGL.texCoord((float) u, (float) v);
    }

    public static void glNormal3f(float x, float y, float z) {
    }

    public static void glNormal3d(double x, double y, double z) {
    }

    public static void glColor4f(float r, float g, float b, float a) {
        LegacyGL.color(r, g, b, a);
    }

    public static void glColor4d(double r, double g, double b, double a) {
        LegacyGL.color((float) r, (float) g, (float) b, (float) a);
    }

    public static void glColor3f(float r, float g, float b) {
        LegacyGL.color(r, g, b, 1.0F);
    }

    public static void glColor3d(double r, double g, double b) {
        LegacyGL.color((float) r, (float) g, (float) b, 1.0F);
    }

    public static void glColor4ub(byte r, byte g, byte b, byte a) {
        LegacyGL.color((a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF);
    }

    public static void glLineWidth(float width) {
        LegacyGL.lineWidth(width);
    }

    public static void glPointSize(float size) {
        LegacyGL.pointSize(size);
    }

    public static void glEnable(int cap) {
        LegacyGL.setEnabled(cap, true);
    }

    public static void glDisable(int cap) {
        LegacyGL.setEnabled(cap, false);
    }

    public static boolean glIsEnabled(int cap) {
        return LegacyGL.isEnabled(cap);
    }

    public static boolean glGetBoolean(int cap) {
        return LegacyGL.isEnabled(cap);
    }

    public static void glScissor(int x, int y, int w, int h) {
        LegacyGL.scissor(x, y, w, h);
    }

    public static void glPushMatrix() {
        LegacyGL.pushMatrix();
    }

    public static void glPopMatrix() {
        LegacyGL.popMatrix();
    }

    public static void glTranslatef(float x, float y, float z) {
        LegacyGL.translate(x, y, z);
    }

    public static void glTranslated(double x, double y, double z) {
        LegacyGL.translate((float) x, (float) y, (float) z);
    }

    public static void glScalef(float x, float y, float z) {
        LegacyGL.scale(x, y, z);
    }

    public static void glScaled(double x, double y, double z) {
        LegacyGL.scale((float) x, (float) y, (float) z);
    }

    public static void glRotatef(float angle, float x, float y, float z) {
        LegacyGL.rotate(angle, x, y, z);
    }

    public static void glRotated(double angle, double x, double y, double z) {
        LegacyGL.rotate((float) angle, (float) x, (float) y, (float) z);
    }

    public static void glLoadIdentity() {
        LegacyGL.loadIdentity();
    }

    public static int glGenLists(int range) {
        return LegacyGL.genLists(range);
    }

    public static void glNewList(int list, int mode) {
        LegacyGL.newList(list);
    }

    public static void glEndList() {
        LegacyGL.endList();
    }

    public static void glCallList(int list) {
        LegacyGL.callList(list);
    }

    public static void glDeleteLists(int list, int range) {
        LegacyGL.deleteLists(list, range);
    }

    // state without an equivalent in the 1.21 renderer: accepted and ignored
    public static void glBlendFunc(int src, int dst) {
        LegacyGL.blendFunc(src, dst, src, dst);
    }

    public static void glShadeModel(int mode) {
    }

    public static void glHint(int target, int mode) {
    }

    public static void glDepthMask(boolean flag) {
        LegacyGL.depthMask(flag);
    }

    public static void glDepthFunc(int func) {
    }

    public static void glAlphaFunc(int func, float ref) {
    }

    public static void glColorMask(boolean r, boolean g, boolean b, boolean a) {
    }

    public static void glPolygonMode(int face, int mode) {
    }

    public static void glPolygonOffset(float factor, float units) {
    }

    public static void glCullFace(int mode) {
    }

    public static void glTexEnvi(int target, int pname, int param) {
    }

    public static void glTexParameteri(int target, int pname, int param) {
    }

    public static void glTexParameterf(int target, int pname, float param) {
    }

    public static int glGetTexParameteri(int target, int pname) {
        return GL_LINEAR;
    }

    public static void glStencilFunc(int func, int ref, int mask) {
    }

    public static void glStencilOp(int fail, int zfail, int zpass) {
    }

    public static void glStencilMask(int mask) {
    }

    public static void glClearStencil(int s) {
    }

    public static void glClear(int mask) {
    }

    public static void glClearColor(float r, float g, float b, float a) {
    }

    public static void glPushAttrib(int mask) {
    }

    public static void glPopAttrib() {
    }

    public static void glMatrixMode(int mode) {
    }

    public static void glFlush() {
    }

    public static void glFinish() {
    }

    public static void glGetFloatv(int pname, FloatBuffer params) {
    }

    public static void glGetFloat(int pname, FloatBuffer params) {
    }

    public static void glGetIntegerv(int pname, IntBuffer params) {
    }

    public static void glGetInteger(int pname, IntBuffer params) {
    }

    public static int glGetInteger(int pname) {
        return 0;
    }

    public static String glGetString(int name) {
        return com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().name();
    }

    // raw textures: the 1.21 renderer has no int texture names; see LegacyTextures
    public static int glGenTextures() {
        return LegacyTextures.gen();
    }

    public static void glBindTexture(int target, int texture) {
        LegacyTextures.bind(texture);
    }

    public static void glDeleteTextures(int texture) {
        LegacyTextures.delete(texture);
    }

    public static void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, ByteBuffer pixels) {
        LegacyTextures.upload(width, height, pixels);
    }

    public static void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, IntBuffer pixels) {
        LegacyTextures.uploadArgb(width, height, pixels);
    }
}
