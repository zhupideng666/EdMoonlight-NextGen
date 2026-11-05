package wtf.moonlight.util.render;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

/** 1.8-style view of the GUI scale, backed by the 1.21 {@link Window}. */
public final class ScaledResolution {
    private final int scaledWidth;
    private final int scaledHeight;
    private final double scaledWidthD;
    private final double scaledHeightD;
    private final int scaleFactor;

    public ScaledResolution(Minecraft mc) {
        Window window = mc.getWindow();
        this.scaleFactor = window.getGuiScale();
        this.scaledWidth = window.getGuiScaledWidth();
        this.scaledHeight = window.getGuiScaledHeight();
        this.scaledWidthD = (double) window.getWidth() / this.scaleFactor;
        this.scaledHeightD = (double) window.getHeight() / this.scaleFactor;
    }

    public int getScaledWidth() {
        return this.scaledWidth;
    }

    public int getScaledHeight() {
        return this.scaledHeight;
    }

    public double getScaledWidth_double() {
        return this.scaledWidthD;
    }

    public double getScaledHeight_double() {
        return this.scaledHeightD;
    }

    public int getScaleFactor() {
        return this.scaleFactor;
    }
}
