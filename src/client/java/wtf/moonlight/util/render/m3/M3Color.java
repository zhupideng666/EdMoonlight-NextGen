package wtf.moonlight.util.render.m3;

/**
 * Material 3 dark-scheme tokens. Neutral roles use the baseline scheme (seed #6750A4); accent roles are
 * tonal variants of the Interface theme colour, where "tone" is CIELAB L* as in the HCT colour space.
 */
public final class M3Color {
    public static final int SURFACE = 0xFF141218;
    public static final int SURFACE_CONTAINER_LOW = 0xFF1D1B20;
    public static final int SURFACE_CONTAINER = 0xFF211F26;
    public static final int SURFACE_CONTAINER_HIGH = 0xFF2B2930;
    public static final int SURFACE_CONTAINER_HIGHEST = 0xFF36343B;
    public static final int ON_SURFACE = 0xFFE6E0E9;
    public static final int ON_SURFACE_VARIANT = 0xFFCAC4D0;
    public static final int OUTLINE = 0xFF938F99;
    public static final int OUTLINE_VARIANT = 0xFF49454F;
    public static final int ERROR = 0xFFF2B8B5;
    public static final int ERROR_CONTAINER = 0xFF8C1D18;
    public static final int ON_ERROR_CONTAINER = 0xFFF9DEDC;

    // Shape scale (dp == GUI pixels here).
    public static final float SHAPE_EXTRA_SMALL = 4, SHAPE_SMALL = 8, SHAPE_MEDIUM = 12, SHAPE_LARGE = 16;

    private M3Color() {
    }

    /** Dark-scheme primary: tone 80. */
    public static int primary(int seed) {
        return tone(seed, 80, 1);
    }

    /** Dark-scheme primaryContainer: tone 30. */
    public static int primaryContainer(int seed) {
        return tone(seed, 30, 1);
    }

    /** Dark-scheme onPrimaryContainer: tone 90. */
    public static int onPrimaryContainer(int seed) {
        return tone(seed, 90, 1);
    }

    /** Dark-scheme secondaryContainer: tone 30 of a low-chroma variant of the seed hue. */
    public static int secondaryContainer(int seed) {
        return tone(seed, 30, 0.35);
    }

    /** Dark-scheme onSecondaryContainer: tone 90 at low chroma. */
    public static int onSecondaryContainer(int seed) {
        return tone(seed, 90, 0.35);
    }

    /** Multiplies the colour's alpha by {@code opacity}. */
    public static int alpha(int color, float opacity) {
        int a = Math.round(((color >>> 24) & 255) * Math.max(0, Math.min(1, opacity)));
        return a << 24 | color & 0xFFFFFF;
    }

    /** MD3 state layer / tonal overlay: {@code layer} drawn over {@code base} at {@code opacity}. */
    public static int overlay(int base, int layer, float opacity) {
        float t = Math.max(0, Math.min(1, opacity));
        int r = Math.round(((base >> 16) & 255) * (1 - t) + ((layer >> 16) & 255) * t);
        int g = Math.round(((base >> 8) & 255) * (1 - t) + ((layer >> 8) & 255) * t);
        int b = Math.round((base & 255) * (1 - t) + (layer & 255) * t);
        return base & 0xFF000000 | r << 16 | g << 8 | b;
    }

    /**
     * Re-maps {@code color} to CIELAB lightness {@code tone} with the same hue. Chroma is scaled by
     * {@code chroma} and then reduced until the colour fits in sRGB.
     */
    public static int tone(int color, double tone, double chroma) {
        double[] lab = lab(color);
        double a = lab[1] * chroma, b = lab[2] * chroma;
        for (int i = 0; i < 24; i++) {
            int rgb = rgb(tone, a, b);
            if (rgb != -1) return 0xFF000000 | rgb;
            a *= 0.88;
            b *= 0.88;
        }
        int rgb = rgb(tone, 0, 0);
        return 0xFF000000 | (rgb == -1 ? 0 : rgb);
    }

    private static double[] lab(int color) {
        double r = linear((color >> 16) & 255), g = linear((color >> 8) & 255), bl = linear(color & 255);
        double x = (0.41233895 * r + 0.35762064 * g + 0.18051042 * bl) / 0.95047;
        double y = 0.2126 * r + 0.7152 * g + 0.0722 * bl;
        double z = (0.01932141 * r + 0.11916382 * g + 0.95034478 * bl) / 1.08883;
        double fx = f(x), fy = f(y), fz = f(z);
        return new double[] {116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)};
    }

    /** Returns packed RGB, or -1 when the Lab colour is outside sRGB. */
    private static int rgb(double l, double a, double b) {
        double fy = (l + 16) / 116, fx = fy + a / 500, fz = fy - b / 200;
        double x = finv(fx) * 0.95047, y = finv(fy), z = finv(fz) * 1.08883;
        double r = 3.2404542 * x - 1.5371385 * y - 0.4985314 * z;
        double g = -0.9692660 * x + 1.8760108 * y + 0.0415560 * z;
        double bl = 0.0556434 * x - 0.2040259 * y + 1.0572252 * z;
        final double eps = 1e-4;
        if (r < -eps || g < -eps || bl < -eps || r > 1 + eps || g > 1 + eps || bl > 1 + eps) return -1;
        return gamma(r) << 16 | gamma(g) << 8 | gamma(bl);
    }

    private static double linear(int c) {
        double v = c / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static int gamma(double v) {
        v = Math.max(0, Math.min(1, v));
        double s = v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
        return (int) Math.round(s * 255);
    }

    private static double f(double t) {
        return t > 216.0 / 24389 ? Math.cbrt(t) : (24389.0 / 27 * t + 16) / 116;
    }

    private static double finv(double t) {
        double t3 = t * t * t;
        return t3 > 216.0 / 24389 ? t3 : (116 * t - 16) / (24389.0 / 27);
    }
}
