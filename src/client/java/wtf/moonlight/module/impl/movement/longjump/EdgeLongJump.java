package wtf.moonlight.module.impl.movement.longjump;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.PostStrafeEvent;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Edge 3.0.0 (ShiftRecode) LongJump2. Differs from "Grim" (PrimeGrim): the burst claims onGround=true
 * (10 status packets, with events), vertical motion is added (+0.42) instead of set, and the timer is a setting.
 *
 * <p>Tick 0 (after moveRelative): jump. Tick 1: 10× StatusOnly(onGround) and the next movement packet is dropped
 * → WAITING: motion zeroed, every movement packet dropped, off after 20 ticks. A setback (S08) → BOOSTING.
 * Every movement tick: timer, pitch +rand·0.1, vy +0.42. Own velocity with vy &lt; 0 turns it off.
 */
public final class EdgeLongJump extends Mode<LongJump> {
    private enum Phase { STARTING, CORRECTED, BOOSTING, WAITING }

    private final SliderValue timer = this.number("Edge Timer", 2.0, 1.0, 3.0, 0.05);
    private volatile Phase phase = Phase.STARTING;
    private int jumpTicks;
    private int waitingTicks;
    private volatile boolean cancelNextMove;

    public EdgeLongJump(String name, LongJump parent) {
        super(name, parent);
    }

    @Override
    public void onEnable() {
        this.reset();
    }

    @Override
    public void onDisable() {
        GameTimer.setSpeed(1.0F);
        this.reset();
    }

    @EventTarget
    public void onPostStrafe(PostStrafeEvent event) {
        if (mc.player == null) return;
        if (this.jumpTicks == 0) {
            mc.player.jumpFromGround();
        } else if (this.jumpTicks == 1) {
            for (int i = 0; i < 10; i++) {
                PacketUtils.sendPacket(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
            }
            this.cancelNextMove = true;
            this.phase = Phase.WAITING;
        }
        this.jumpTicks++;
    }

    @EventTarget
    public void onPacket(PacketEvent event) {
        if (mc.player == null) return;
        if (event.getState() == PacketEvent.State.OUTGOING) {
            if (event.getPacket() instanceof ServerboundMovePlayerPacket && this.cancelNextMove) {
                this.cancelNextMove = false;
                event.setCancelled(true);
            }
        } else if (event.getPacket() instanceof ClientboundSetEntityMotionPacket motion
                && motion.id() == mc.player.getId() && motion.movement().y < 0.0) {
            mc.execute(() -> this.getParent().setEnabled(false));
        } else if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
            this.phase = Phase.CORRECTED;
        }
    }

    @EventTarget
    public void onMotion(MotionEvent event) {
        if (!event.isPre() || mc.player == null) return;
        GameTimer.setSpeed(this.timer.getValue());
        event.setPitch(event.getPitch() + (float) (Math.random() * 0.1));
        mc.player.setDeltaMovement(mc.player.getDeltaMovement().add(0.0, 0.42, 0.0));
        if (this.phase == Phase.CORRECTED) {
            this.phase = Phase.BOOSTING;
            this.waitingTicks = 0;
        } else if (this.phase == Phase.WAITING) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().scale(0.0));
            this.cancelNextMove = true;
            if (++this.waitingTicks > 20) this.getParent().setEnabled(false);
        }
    }

    private void reset() {
        this.phase = Phase.STARTING;
        this.jumpTicks = 0;
        this.waitingTicks = 0;
        this.cancelNextMove = false;
    }
}
