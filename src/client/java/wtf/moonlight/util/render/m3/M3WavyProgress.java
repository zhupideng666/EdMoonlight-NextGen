/*
 * Copyright (C) 2020, 2024 The Android Open Source Project
 * Copyright 2026 M3 Wavy Minecraft adaptation contributors
 * SPDX-License-Identifier: Apache-2.0
 * See META-INF/licenses/m3-wavy/{NOTICE,LICENSE}.
 */
package wtf.moonlight.util.render.m3;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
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

/** Material 3 geometry and motion, submitted through Minecraft's backend-independent GUI pipeline. */
public final class M3WavyProgress implements AutoCloseable {
    private static final Set<M3WavyProgress> LIVE = Collections.newSetFromMap(new WeakHashMap<>());
    private final M3WavyShape shape = new M3WavyShape();
    private double progress, target, velocity, amplitudePlayhead;
    private boolean initialized, indeterminate, dirty = true;
    private int primary, track, side;
    private long lastNanos, epochNanos = System.nanoTime(), lastUpload;
    private BufferedImage image;
    private Graphics2D graphics;
    private DynamicTexture texture;

    public M3WavyProgress() {
        LIVE.add(this);
    }

    public void setProgress(float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Progress must be finite");
        target = M3WavyShape.clamp(value);
        if (!initialized) {
            // Appearing rings grow from 0 to the value through the spring below.
            progress = 0;
            velocity = 0;
            amplitudePlayhead = 0;
            lastNanos = 0;
            lastUpload = 0;
            initialized = true;
            dirty = true;
        }
    }

    /** The next {@link #setProgress} starts the appear animation again from 0. */
    public void reset() {
        initialized = false;
        progress = velocity = amplitudePlayhead = 0;
        lastNanos = lastUpload = 0;
        dirty = true;
    }

    public void setIndeterminate(boolean value) {
        if (indeterminate != value) {
            indeterminate = value;
            epochNanos = System.nanoTime();
            dirty = true;
        }
    }

    public void draw(float x, float y, float size, int activeColor, int trackColor, float alpha) {
        if (RenderContext.graphics() == null || Draw2D.pass() != Draw2D.Pass.NORMAL || alpha <= 0 || size <= 0) return;
        long now = System.nanoTime();
        advance(now);
        int scale = Minecraft.getInstance().getWindow().getGuiScale();
        int wanted = Math.max(32, Math.min(512, (int)Math.ceil(size * Math.max(1, scale) * 2)));
        if (wanted != side || texture == null) allocate(wanted);
        if (primary != activeColor || track != trackColor) {
            primary = activeColor;
            track = trackColor;
            dirty = true;
        }
        // Reuse the image and GPU texture. Animated uploads are capped at 60 Hz.
        if ((dirty || indeterminate) && (lastUpload == 0 || now - lastUpload >= 16_666_667L)) {
            raster(now);
            lastUpload = now;
            dirty = false;
        }
        int a = Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        // Premultiplied source: opacity scales RGB as well as alpha.
        int tint = a << 24 | a << 16 | a << 8 | a;
        TextureSetup setup = TextureSetup.singleTexture(texture.getTextureView(),
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        Draw2D.texture(MoonPipelines.SHAPE_TEX_PREMUL, setup, x, y, size, size, 0, 0, 1, 1, tint);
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

    private void allocate(int pixels) {
        release();
        side = pixels;
        image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB_PRE);
        graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        texture = new DynamicTexture(() -> "EdMoonlight M3 wavy progress", new NativeImage(side, side, false));
        dirty = true;
        lastUpload = 0;
    }

    private void raster(long now) {
        graphics.setComposite(AlphaComposite.Clear);
        graphics.fillRect(0, 0, side, side);
        graphics.setComposite(AlphaComposite.SrcOver);
        Graphics2D g = (Graphics2D)graphics.create();
        try {
            g.scale(side / M3WavyShape.SIZE, side / M3WavyShape.SIZE);
            double amplitude = progress >= 0.1 && progress <= 0.9
                ? M3WavyShape.standard(amplitudePlayhead) : M3WavyShape.accelerate(amplitudePlayhead);
            shape.paint(g, (now - epochNanos) / 1e9, progress, indeterminate, amplitude, primary, track);
        } finally {
            g.dispose();
        }
        int[] pixels = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        NativeImage nativeImage = texture.getPixels();
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) nativeImage.setPixel(x, y, pixels[y * side + x]);
        }
        texture.upload();
    }

    /** World changes and shutdown release all GPU resources; a subsequent draw may allocate again. */
    public static void closeAll() {
        for (M3WavyProgress indicator : LIVE) indicator.close();
        M3WavyLinear.closeAll();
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
        side = 0;
        lastUpload = 0;
        lastNanos = 0;
        dirty = true;
    }
}
