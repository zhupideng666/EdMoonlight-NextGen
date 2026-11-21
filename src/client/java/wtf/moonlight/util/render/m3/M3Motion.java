package wtf.moonlight.util.render.m3;

/** Reversible card visibility and a centre-out pop curve, independent of frame rate and graphics backend. */
public final class M3Motion {
    private float value, from;
    private long started;
    private boolean showing;

    public float update(boolean show, long now) {
        if (show != showing) {
            showing = show;
            from = value;
            started = now;
        }
        float t = Math.max(0, Math.min(1, (now - started) / 300_000_000.0F));
        float eased = show ? 1 - (1 - t) * (1 - t) * (1 - t) : t * t * (3 - 2 * t);
        value = from + ((show ? 1 : 0) - from) * eased;
        return value;
    }

    public void reset() {
        value = from = 0;
        started = 0;
        showing = false;
    }

    public static float pop(float progress) {
        // Visibility is already eased by the caller; scale reaches 1 without overshooting.
        return Math.max(0, Math.min(1, progress));
    }
}
