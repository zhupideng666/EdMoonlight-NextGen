package wtf.moonlight.util.render.m3;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.MoonPipelines;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * Material 3 wavy linear progress indicator: travelling wavy active indicator, 4 px gap, flat track and a stop
 * indicator at the end. Same spring motion and appear-from-0 behaviour as {@link M3WavyProgress}.
 */
public final class M3WavyLinear implements AutoCloseable {
    public static final float THICKNESS = 3, AMPLITUDE = 2, WAVELENGTH = 16, GAP = 4;
    /** Logical height of the drawn strip, centred on the track. */
    public static final float HEIGHT = THICKNESS + AMPLITUDE * 2 + 2;
    private static final double WAVE_SPEED = WAVELENGTH; // logical px per second
    private static final Set<M3WavyLinear> LIVE = Collections.newSetFromMap(new WeakHashMap<>());
    private double progress, target, velocity, amplitudePlayhead;
    private boolean initialized, dirty = true;
    private int primary, track, pixelsW, pixelsH;
    private float logicalW;
    private long lastNanos, lastUpload, epochNanos = System.nanoTime();
    private BufferedImage image;
    private Graphics2D graphics;
    private DynamicTexture texture;

    public M3WavyLinear() {
        LIVE.add(this);
    }

    public void setProgress(float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Progress must be finite");
        target = M3WavyShape.clamp(value);
        if (!initialized) {
            progress = 0;
            velocity = 0;
            amplitudePlayhead = 0;
            lastNanos = 0;
            lastUpload = 0;
            initialized = true;
            dirty = true;
        }
    }

    public void reset() {
        initialized = false;
        progress = velocity = amplitudePlayhead = 0;
        lastNanos = lastUpload = 0;
        dirty = true;
    }

    /** Draws the indicator with its track centred on {@code centerY}. */
    public void draw(float x, float centerY, float width, int activeColor, int trackColor, float alpha) {
        if (RenderContext.graphics() == null || Draw2D.pass() != Draw2D.Pass.NORMAL || alpha <= 0 || width <= 0) return;
        long now = System.nanoTime();
        advance(now);
        int scale = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        int wantW = Math.max(32, Math.min(2048, (int) Math.ceil(width * scale * 2)));
        int wantH = Math.max(8, (int) Math.ceil(HEIGHT * scale * 2));
        if (texture == null || wantW != pixelsW || wantH != pixelsH || width != logicalW) allocate(wantW, wantH, width);
        if (primary != activeColor || track != trackColor) {
            primary = activeColor;
            track = trackColor;
            dirty = true;
        }
        // The wave travels continuously, so it is re-rastered every upload slot (capped at 60 Hz).
        boolean moving = amplitudePlayhead > 0;
        if ((dirty || moving) && (lastUpload == 0 || now - lastUpload >= 16_666_667L)) {
            raster(now);
            lastUpload = now;
            dirty = false;
        }
        int a = Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        int tint = a << 24 | a << 16 | a << 8 | a;
        TextureSetup setup = TextureSetup.singleTexture(texture.getTextureView(),
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        Draw2D.texture(MoonPipelines.SHAPE_TEX_PREMUL, setup, x, centerY - HEIGHT / 2, width, HEIGHT, 0, 0, 1, 1, tint);
    }

    private void advance(long now) {
        double dt = lastNanos == 0 ? 0 : Math.min(0.1, Math.max(0, (now - lastNanos) / 1e9));
        lastNanos = now;
        double old = progress, oldAmplitude = amplitudePlayhead;
        double omega = Math.sqrt(50), offset = progress - target;
        double c = velocity + omega * offset, decay = Math.exp(-omega * dt);
        progress = M3WavyShape.clamp(target + (offset + c * dt) * decay);
        velocity = (velocity - omega * c * dt) * decay;
        if (Math.abs(progress - target) < 1e-7 && Math.abs(velocity) < 1e-7) {
            progress = target;
            velocity = 0;
        }
        boolean wavy = progress >= 0.1 && progress <= 0.9;
        amplitudePlayhead = M3WavyShape.clamp(amplitudePlayhead + (wavy ? 1 : -1) * dt / 0.5);
        dirty |= old != progress || oldAmplitude != amplitudePlayhead;
    }

    private void allocate(int w, int h, float width) {
        release();
        pixelsW = w;
        pixelsH = h;
        logicalW = width;
        image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        texture = new DynamicTexture(() -> "EdMoonlight M3 wavy linear", new NativeImage(w, h, false));
        dirty = true;
        lastUpload = 0;
    }

    private void raster(long now) {
        graphics.setComposite(AlphaComposite.Clear);
        graphics.fillRect(0, 0, pixelsW, pixelsH);
        graphics.setComposite(AlphaComposite.SrcOver);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.scale(pixelsW / (double) logicalW, pixelsH / (double) HEIGHT);
            double amplitude = AMPLITUDE * (progress >= 0.1 && progress <= 0.9
                ? M3WavyShape.standard(amplitudePlayhead) : M3WavyShape.accelerate(amplitudePlayhead));
            paint(g, (now - epochNanos) / 1e9, amplitude);
        } finally {
            g.dispose();
        }
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        NativeImage nativeImage = texture.getPixels();
        for (int y = 0; y < pixelsH; y++) {
            for (int x = 0; x < pixelsW; x++) nativeImage.setPixel(x, y, pixels[y * pixelsW + x]);
        }
        texture.upload();
    }

    private void paint(Graphics2D g, double seconds, double amplitude) {
        double cy = HEIGHT / 2.0, half = THICKNESS / 2.0, length = logicalW;
        double end = progress * length;
        BasicStroke stroke = new BasicStroke(THICKNESS, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        g.setStroke(stroke);
        // Track: from the gap after the active indicator to the end; hidden once the indicator reaches it.
        double trackStart = progress <= 0 ? 0 : end + GAP;
        if (trackStart < length - THICKNESS && alphaOf(track) > 0) {
            g.setColor(new Color(track, true));
            g.draw(new Line2D.Double(trackStart + half, cy, length - half, cy));
            // Stop indicator: a primary dot at the end of the track.
            if (alphaOf(primary) > 0) {
                double r = half * 0.75;
                g.setColor(new Color(primary, true));
                g.fill(new Ellipse2D.Double(length - half - r, cy - r, r * 2, r * 2));
            }
        }
        if (end <= 0 || alphaOf(primary) == 0) return;
        g.setColor(new Color(primary, true));
        if (end < THICKNESS) {
            // Tiny progress shrinks the cap instead of showing a full-width dot.
            double r = half * end / THICKNESS;
            g.fill(new Ellipse2D.Double(end / 2 - r, cy - r, r * 2, r * 2));
            return;
        }
        double from = half, to = end - half;
        if (amplitude <= 0.001) {
            g.draw(new Line2D.Double(from, cy, to, cy));
            return;
        }
        double phase = seconds * WAVE_SPEED / WAVELENGTH * Math.PI * 2;
        Path2D.Double wave = new Path2D.Double();
        double step = 0.25;
        for (double px = from; ; px += step) {
            double xx = Math.min(px, to);
            double yy = cy + amplitude * Math.sin(xx / WAVELENGTH * Math.PI * 2 - phase);
            if (xx == from) wave.moveTo(xx, yy); else wave.lineTo(xx, yy);
            if (xx >= to) break;
        }
        g.draw(wave);
    }

    private static int alphaOf(int color) {
        return color >>> 24;
    }

    static void closeAll() {
        for (M3WavyLinear indicator : LIVE) indicator.close();
    }

    @Override
    public void close() {
        release();
        reset();
    }

    /** Frees the GPU texture and raster; animation state is kept. */
    private void release() {
        if (texture != null) texture.close();
        if (graphics != null) graphics.dispose();
        texture = null;
        graphics = null;
        image = null;
        pixelsW = pixelsH = 0;
        lastUpload = 0;
        lastNanos = 0;
        dirty = true;
    }
}
