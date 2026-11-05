package wtf.moonlight.util.render.legacy;

/** 1.8 vertex formats as used with {@link Tessellator.WorldRenderer#begin}. */
public final class DefaultVertexFormats {
    public record Format(boolean textured, boolean colored) {
    }

    public static final Format POSITION = new Format(false, false);
    public static final Format POSITION_COLOR = new Format(false, true);
    public static final Format POSITION_TEX = new Format(true, false);
    public static final Format POSITION_TEX_COLOR = new Format(true, true);
    public static final Format POSITION_TEX_COLOR_NORMAL = new Format(true, true);
    public static final Format POSITION_TEX_NORMAL = new Format(true, false);
    public static final Format POSITION_NORMAL = new Format(false, false);

    private DefaultVertexFormats() {
    }
}
