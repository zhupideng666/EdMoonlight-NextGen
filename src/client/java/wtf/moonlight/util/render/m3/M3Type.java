package wtf.moonlight.util.render.m3;

import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;

/** Type roles for the MD3 HUDs (Product Sans stands in for Google Sans) and optical vertical centring. */
public final class M3Type {
    public static final float TITLE = 18, BODY = 15, LABEL = 13;
    // Product Sans cap height is about 0.7 em; font sizes are in half GUI units.
    private static final float CAP = 0.7F / 2;

    private M3Type() {
    }

    public static FontRenderer title() {
        return Fonts.psBold.get(TITLE);
    }

    public static FontRenderer bodyStrong() {
        return Fonts.psBold.get(BODY);
    }

    public static FontRenderer body() {
        return Fonts.psRegular.get(BODY);
    }

    public static FontRenderer label() {
        return Fonts.psRegular.get(LABEL);
    }

    /** The drawString y that puts the cap height of {@code font} (rendered at {@code size}) centred on {@code centerY}. */
    public static float centered(FontRenderer font, float size, float centerY) {
        return centerY + CAP * size / 2 - font.baselineDrop();
    }
}
