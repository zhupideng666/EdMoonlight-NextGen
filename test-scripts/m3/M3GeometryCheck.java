package wtf.moonlight.util.render.m3;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import javax.imageio.ImageIO;

/** Headless geometry/motion regression checks; does not claim an in-game test. */
public final class M3GeometryCheck {
    private static final int PRIMARY = 0xFF6750A4, TRACK = 0xFFE8DEF8;
    private static int checks;

    public static void main(String[] args) throws Exception {
        File out = new File(args.length == 0 ? "verification/output" : args[0]);
        out.mkdirs();
        BufferedImage zero = frame(0, 0, false);
        BufferedImage full = frame(0, 1, false);
        check(count(zero, TRACK) > 1000 && count(zero, PRIMARY) == 0, "0% is track only");
        check(count(full, PRIMARY) > 1000 && count(full, TRACK) == 0, "100% is active only");
        check(alphaAt(zero, 96, 4) > 240 && alphaAt(zero, 188, 96) > 240
                && alphaAt(zero, 96, 188) > 240 && alphaAt(zero, 4, 96) > 240, "0% track closes at all cardinal points");
        check(alphaAt(full, 96, 4) > 240 && alphaAt(full, 188, 96) > 240
                && alphaAt(full, 96, 188) > 240 && alphaAt(full, 4, 96) > 240, "100% active ring closes");
        for (double p : new double[] {0, 0.000001, 0.001, 0.01, 0.1, 0.65, 0.9, 0.99, 0.9999, 1}) {
            BufferedImage im = frame(0, p, false);
            check(alphaAt(im, 96, 96) == 0, "center is transparent: " + p);
            check(cornersEmpty(im), "corners remain transparent: " + p);
        }
        check(diff(frame(0, 0, true), frame(1.5, 0, true)) > 1000, "indeterminate animates");
        check(diff(frame(0, 0, true), frame(6, 0, true)) == 0, "6000ms cycle repeats exactly");
        check(diff(frame(0, 0, true), frame(5.999999, 0, true)) < 100, "cycle seam is continuous");
        check(M3WavyShape.standard(0) == 0 && M3WavyShape.standard(1) == 1, "easing endpoints");
        double last = 0;
        for (int i = 0; i <= 100; i++) {
            double next = M3WavyShape.standard(i / 100.0);
            check(next >= last && next <= 1, "easing is monotonic");
            last = next;
        }
        BufferedImage sheet = new BufferedImage(960, 500, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0xFFF7FF)); g.fillRect(0, 0, 960, 500);
        g.setColor(new Color(0x1D1B20)); g.setFont(new java.awt.Font("SansSerif", 1, 25));
        g.drawString("Material 3 Expressive / Circular Wavy", 32, 40);
        g.setFont(new java.awt.Font("SansSerif", 0, 16));
        double[] ps = {0, 0.05, 0.25, 0.65, 1};
        for (int i = 0; i < 5; i++) {
            int x = i * 184 + 20;
            g.drawImage(frame(0, ps[i], false), x + 18, 70, 144, 144, null);
            g.drawString("Determinate " + Math.round(ps[i] * 100) + "%", x + 16, 240);
            g.drawImage(frame(i * 1.2, 0, true), x + 18, 280, 144, 144, null);
            g.drawString(String.format(java.util.Locale.ROOT, "Retreat t=%.1fs", i * 1.2), x + 16, 450);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(out, "preview.png"));
        File frames = new File(out, "frames"); frames.mkdirs();
        for (int i = 0; i < 120; i++) ImageIO.write(frame(i * 0.05, 0, true), "png", new File(frames, String.format("%03d.png", i)));
        System.out.println("PASS: " + checks + " assertions; generated preview.png and 120 animation frames.");
    }

    private static BufferedImage frame(double seconds, double progress, boolean indeterminate) {
        BufferedImage im = new BufferedImage(192, 192, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(4, 4);
        new M3WavyShape().paint(g, seconds, progress, indeterminate,
                progress >= 0.1 && progress <= 0.9 ? 1 : 0, PRIMARY, TRACK);
        g.dispose();
        return im;
    }
    private static double value(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.getDouble(o);
    }
    private static int count(BufferedImage im, int color) {
        int n = 0;
        for (int y = 0; y < im.getHeight(); y++) for (int x = 0; x < im.getWidth(); x++) if (im.getRGB(x, y) == color) n++;
        return n;
    }
    private static int alphaAt(BufferedImage im, int x, int y) { return im.getRGB(x, y) >>> 24; }
    private static boolean cornersEmpty(BufferedImage im) {
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            if (alphaAt(im, x, y) != 0 || alphaAt(im, 191 - x, y) != 0
                    || alphaAt(im, x, 191 - y) != 0 || alphaAt(im, 191 - x, 191 - y) != 0) return false;
        }
        return true;
    }
    private static int diff(BufferedImage a, BufferedImage b) {
        int n = 0;
        for (int y = 0; y < 192; y++) for (int x = 0; x < 192; x++) if (a.getRGB(x, y) != b.getRGB(x, y)) n++;
        return n;
    }
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }
}
