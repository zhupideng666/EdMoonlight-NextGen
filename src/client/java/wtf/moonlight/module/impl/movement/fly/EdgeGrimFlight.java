package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import wtf.moonlight.component.ServerHoldComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.packet.PacketUtils;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Edge 3.0.0 (ShiftRecode) GrimFly.
 *
 * <p>Every incoming ping (transaction) is held while flying and handed over when the server sets us back (S08).
 * On every second movement tick START_FALL_FLYING is sent while flight is wanted (no elytra needed).
 * Heights: Flat = start at y%1 ≈ 0.24919 (the slab-step height Edge uses) and keep flying;
 * Custom = hold at the height where jump/sneak was released (or the first setback y), Select Max Velocity takes
 * the peak of a jump that reached |vy| ≥ 0.4; Always = fly every second tick. Sneak stops flying.
 *
 * <p>Disabler Grim Post does not hold packets on START_FALL_FLYING ticks
 * (every 4th tick for the first 20, then every 2nd): {@link #postBlocked()}.
 */
public final class EdgeGrimFlight extends Mode<Fly> {
    private final ListValue height = this.list("Edge Height", new String[]{"Flat", "Custom", "Always"}, "Flat");
    private final BoolValue selectMaxVelocity = this.bool("Select Max Velocity (Edge)", false, () -> !this.height.is("Custom"));

    private static volatile EdgeGrimFlight active;
    private volatile int tickCounter;
    private final ConcurrentLinkedQueue<Packet<?>> pendingPings = new ConcurrentLinkedQueue<>();
    private boolean shouldFly;
    private volatile boolean reachedPeak;
    private volatile double peakY;
    private boolean wasCustom;
    private boolean jumpWasPressed;
    private boolean sneakWasPressed;
    private boolean waitingForDescent;
    private double maxJumpY;
    private boolean risingPhase;

    public EdgeGrimFlight(String name, Fly parent) {
        super(name, parent);
    }

  /** Edge Disabler.isValidEx: Grim Post is skipped on this mode's START_FALL_FLYING ticks. */
    public static boolean postBlocked() {
        EdgeGrimFlight mode = active;
        if (mode == null || !mode.getParent().isEnabled() || !mode.isSelected()) return false;
        int t = mode.tickCounter;
        return t % 2 == 0 && (t >= 20 || t % 4 == 0);
    }

    @Override
    public void onEnable() {
        this.reset();
        active = this;
    }

    @Override
    public void onDisable() {
        this.releasePings();
        this.reset();
        if (active == this) active = null;
    }

    @EventTarget
    public void onWorld(WorldEvent event) {
        this.pendingPings.clear();
        this.reset();
    }

    @EventTarget
    public void onPacket(PacketEvent event) {
        if (mc.player == null || event.getState() != PacketEvent.State.INCOMING || event.isCancelled()) return;
        if (event.getPacket() instanceof ClientboundPingPacket ping) {
            event.setCancelled(true);
            this.pendingPings.add(ping);
        } else if (event.getPacket() instanceof ClientboundPlayerPositionPacket teleport) {
            if (this.height.is("Custom") && !this.reachedPeak) {
                this.peakY = PositionMoveRotation.calculateAbsolute(PositionMoveRotation.of(mc.player), teleport.change(), teleport.relatives()).position().y;
                this.reachedPeak = true;
            }
            this.releasePings();
        }
    }

    @EventTarget
    public void onMotion(MotionEvent event) {
        if (!event.isPre() || mc.player == null || mc.getConnection() == null) return;
        boolean custom = this.height.is("Custom");
        if (custom && !this.wasCustom) this.resetHeight();
        switch (this.height.getValue()) {
            case "Flat" -> {
                if (Math.abs(mc.player.getY() % 1.0 - 0.24919) < 1.0E-4) this.shouldFly = true;
            }
            case "Custom" -> this.customHeight();
            default -> this.shouldFly = true;
        }
        if (mc.options.keyShift.isDown()) this.shouldFly = false;
        this.wasCustom = custom;
        if (++this.tickCounter % 2 == 0 && this.shouldFly) {
            PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        }
    }

    private void customHeight() {
        boolean jump = mc.options.keyJump.isDown();
        boolean sneak = mc.options.keyShift.isDown();
        double y = mc.player.getY();
        if (this.selectMaxVelocity.get()) {
            if (jump && !this.jumpWasPressed) {
                this.maxJumpY = y;
                this.risingPhase = false;
            }
            if (jump) {
                if (!this.risingPhase && Math.abs(mc.player.getDeltaMovement().y) >= 0.4) this.risingPhase = true;
                if (this.risingPhase) {
                    this.maxJumpY = Math.max(this.maxJumpY, y);
                    if (y > this.peakY) {
                        this.peakY = y;
                        this.reachedPeak = true;
                    }
                }
            }
            if (!jump && this.jumpWasPressed && this.risingPhase) this.waitingForDescent = true;
            if (this.waitingForDescent) {
                this.maxJumpY = Math.max(this.maxJumpY, y);
                if (mc.player.getDeltaMovement().y <= 0.0) {
                    this.peakY = this.maxJumpY;
                    this.reachedPeak = true;
                    this.waitingForDescent = false;
                }
            }
        } else if (jump && y > this.peakY || !jump && this.jumpWasPressed) {
            this.peakY = y;
            this.reachedPeak = true;
        }
        if (!sneak && this.sneakWasPressed) {
            this.peakY = y;
            this.reachedPeak = true;
            this.waitingForDescent = false;
        }
        this.shouldFly = jump || this.reachedPeak && !this.waitingForDescent && y <= this.peakY;
        this.jumpWasPressed = jump;
        this.sneakWasPressed = sneak;
    }

  /** Handed over on the main thread, before the S08 itself is handled (it is scheduled after this). */
    private void releasePings() {
        if (this.pendingPings.isEmpty()) return;
        mc.execute(() -> {
            Packet<?> ping;
            while ((ping = this.pendingPings.poll()) != null) {
                ServerHoldComponent.handleOrHold(ping);
            }
        });
    }

    private void reset() {
        this.shouldFly = false;
        this.tickCounter = 0;
        this.wasCustom = false;
        this.resetHeight();
    }

    private void resetHeight() {
        this.reachedPeak = false;
        this.peakY = 0.0;
        this.jumpWasPressed = false;
        this.sneakWasPressed = false;
        this.waitingForDescent = false;
        this.maxJumpY = 0.0;
        this.risingPhase = false;
    }
}
