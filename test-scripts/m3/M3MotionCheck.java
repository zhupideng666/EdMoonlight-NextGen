package wtf.moonlight.util.render.m3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Checks visible motion across first appearance, interruption, reversal, and a long hidden interval. */
public final class M3MotionCheck {
    public static void main(String[] args) throws Exception {
        for (Object indicator : new Object[]{new M3WavyProgress(), new M3WavyLinear()}) {
            Method set = indicator.getClass().getMethod("setProgress", float.class);
            Method advance = indicator.getClass().getDeclaredMethod("advance", long.class);
            advance.setAccessible(true);
            set.invoke(indicator, 0.65F);
            require(value(indicator, "progress") == 0, "first appearance starts at zero");
            long now = 1_000_000_000L;
            double previous = 0;
            for (int i = 0; i < 180; i++) {
                advance.invoke(indicator, now += 16_666_667L);
                double current = value(indicator, "progress");
                require(current >= previous && current <= 0.650001, "sweep is continuous and bounded");
                previous = current;
            }
            require(Math.abs(previous - 0.65) < 0.001, "sweep reaches its target");
            set.invoke(indicator, 0.25F);
            require(value(indicator, "progress") == previous, "changing live values does not jump");
            for (int i = 0; i < 180; i++) advance.invoke(indicator, now += 16_666_667L);
            require(Math.abs(value(indicator, "progress") - 0.25) < 0.001, "live decrease reaches its target");
            indicator.getClass().getMethod("reset").invoke(indicator);
            set.invoke(indicator, 0.88F);
            advance.invoke(indicator, now + 30_000_000_000L);
            require(value(indicator, "progress") == 0, "reopening after a long pause starts at zero");
            ((AutoCloseable)indicator).close();
        }
        M3Motion motion = new M3Motion();
        long now = 1_000_000_000L;
        require(motion.update(true, now) == 0, "card begins at its centre point");
        float midway = motion.update(true, now += 100_000_000L);
        require(midway > 0 && midway < 1, "card opens over time");
        require(motion.update(false, now) == midway, "closing mid-pop is continuous");
        float closing = motion.update(false, now += 100_000_000L);
        require(closing < midway, "card contracts");
        require(motion.update(true, now) == closing, "reopening mid-close is continuous");
        require(motion.update(true, now += 300_000_000L) == 1, "card settles at full size");
        require(M3Motion.pop(0) == 0 && M3Motion.pop(1) == 1, "pop endpoints are exact");
        float lastScale = 0;
        for (int i = 0; i <= 300; i++) {
            float scale = M3Motion.pop(i / 300.0F);
            require(scale >= lastScale && scale <= 1, "pop grows monotonically without rebound");
            lastScale = scale;
        }
        motion.reset();
        require(motion.update(true, now) == 0, "changing styles replays the pop");
        System.out.println("PASS: ring/linear sweeps, live updates, replay, pop without rebound and interrupted transitions");
    }

    private static double value(Object indicator, String name) throws Exception {
        Field field = indicator.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getDouble(indicator);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
