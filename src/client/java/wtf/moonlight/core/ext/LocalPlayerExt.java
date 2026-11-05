package wtf.moonlight.core.ext;

/** 1.8 EntityPlayerSP members on {@link net.minecraft.client.player.LocalPlayer} (implemented by LocalPlayerMixin). */
public interface LocalPlayerExt {
    /** Per-player client state. */
    final class Data {
        /** Sprint "Omni" (1.8 EntityPlayerSP.omniSprint). */
        public boolean omniSprint;
        /** Entity reach for the next crosshair pick (MouseOverEvent); negative = vanilla. */
        public double pickRange = -1.0;
        /** SlowDownEvent already scaled the input this tick (vanilla item-use slowdown is skipped). */
        public boolean slowDownApplied;
    }

    default Data edPlayer() {
        throw new AssertionError("LocalPlayerMixin not applied");
    }
}
