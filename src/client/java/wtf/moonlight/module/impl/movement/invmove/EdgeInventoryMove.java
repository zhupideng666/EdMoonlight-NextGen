package wtf.moonlight.module.impl.movement.invmove;

import com.cubk.EventTarget;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.movement.InvMove;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.packet.PacketUtils;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Edge 3.0.0 (ShiftRecode) InventoryMove.
 *
 * <p>While a container screen is open every outgoing PlayerInput packet is replaced by one with forward / back /
 * left / right off (jump, sneak and sprint kept): the server sees no movement keys with the container open, while
 * the client walks with the real keys. When the screen closes, sprint is stopped; 100 ms later an all-off input is
 * sent, then the held clicks / close (another all-off input right before the close), then sprint is restored.
 *
 * <p>Edge also held every container click until the close. That makes ChestStealer / InvManager wait for
 * confirmations that cannot come, so it is an option here (Delay Clicks, off by default).
 * Edge cancelled the close itself and kept the screen open for those 100 ms; here the screen closes at once and
 * only the packets wait, which leaves the server in the same state.
 */
public final class EdgeInventoryMove extends Mode<InvMove> {
    private static final Input NO_INPUT = new Input(false, false, false, false, false, false, false);

    private final BoolValue delayClicks = this.bool("Delay Clicks (Edge)", false);
    private final ConcurrentLinkedQueue<Packet<?>> clickQueue = new ConcurrentLinkedQueue<>();
    private volatile boolean inContainer;
    private volatile boolean interceptInput;
    private boolean closePending;
    private long closeAt;
    private boolean wasSprintingOnClose;
    private boolean sprintKeyHeldOnClose;

    public EdgeInventoryMove(String name, InvMove parent) {
        super(name, parent);
    }

    @Override
    public void onEnable() {
        this.reset();
    }

    @Override
    public void onDisable() {
        this.flush();
        this.reset();
    }

    @EventTarget
    public void onWorld(WorldEvent event) {
        this.reset();
    }

  /** Tick head: keys follow the physical keyboard inside containers. */
    @EventTarget
    public void onTick(TickEvent event) {
        if (mc.player != null && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            press(mc.options.keyUp);
            press(mc.options.keyDown);
            press(mc.options.keyLeft);
            press(mc.options.keyRight);
            press(mc.options.keyJump);
            press(mc.options.keySprint);
            press(mc.options.keyUse);
        }
    }

    @EventTarget
    public void onMotion(MotionEvent event) {
        if (mc.player == null) return;
        boolean container = mc.gui.screen() instanceof AbstractContainerScreen<?>;
        if (event.isPre()) {
            if (container) {
                this.inContainer = true;
                this.interceptInput = true;
                this.closePending = false;
            } else if (this.inContainer) {
  // the screen just closed: stop sprinting before the server learns about it
                this.inContainer = false;
                this.sprintKeyHeldOnClose = Keys.isPhysicallyDown(mc.options.keySprint);
                this.wasSprintingOnClose = mc.player.isSprinting() || this.sprintKeyHeldOnClose;
                mc.player.setSprinting(false);
                mc.options.keySprint.setDown(false);
                mc.options.keyUse.setDown(false);
                this.closePending = true;
                this.closeAt = System.currentTimeMillis();
            }
            if (this.closePending) mc.player.setSprinting(false);
        } else if (this.closePending && !container && System.currentTimeMillis() - this.closeAt >= 100L) {
            this.closePending = false;
            this.flush();
            this.reset();
        }
    }

    @EventTarget
    public void onPacket(PacketEvent event) {
        if (event.getState() != PacketEvent.State.OUTGOING) return;
        Packet<?> packet = event.getPacket();
        if ((this.inContainer || this.closePending)
                && (this.delayClicks.get() && packet instanceof ServerboundContainerClickPacket || packet instanceof ServerboundContainerClosePacket)) {
            event.setCancelled(true);
            this.clickQueue.add(packet);
        } else if (this.interceptInput && packet instanceof ServerboundPlayerInputPacket inputPacket) {
            Input input = inputPacket.input();
            event.setCancelled(true);
            PacketUtils.sendPacketNoEvent(new ServerboundPlayerInputPacket(
                    new Input(false, false, false, false, input.jump(), input.shift(), input.sprint())));
        }
    }

    private void flush() {
        if (mc.getConnection() == null) {
            this.clickQueue.clear();
            return;
        }
        PacketUtils.sendPacketNoEvent(new ServerboundPlayerInputPacket(NO_INPUT));
        Packet<?> packet;
        while ((packet = this.clickQueue.poll()) != null) {
            if (packet instanceof ServerboundContainerClosePacket) {
                PacketUtils.sendPacketNoEvent(new ServerboundPlayerInputPacket(NO_INPUT));
            }
            PacketUtils.sendPacketNoEvent(packet);
        }
        this.interceptInput = false;
        if (mc.player != null) {
  // vanilla thinks the real input was sent all along and only resends on change: send it now
            mc.player.connection.send(new ServerboundPlayerInputPacket(mc.player.input.keyPresses));
            if (this.wasSprintingOnClose && !mc.player.isShiftKeyDown() && !mc.player.isUsingItem()
                    && !mc.player.horizontalCollision && mc.player.input.getMoveVector().y > 0.0F
                    && Keys.isPhysicallyDown(mc.options.keyUp)) {
                mc.player.setSprinting(true);
            }
            if (this.sprintKeyHeldOnClose) mc.options.keySprint.setDown(true);
        }
        press(mc.options.keyUse);
    }

    private static void press(KeyMapping key) {
        key.setDown(Keys.isPhysicallyDown(key));
    }

    private void reset() {
        this.inContainer = false;
        this.interceptInput = false;
        this.closePending = false;
        this.wasSprintingOnClose = false;
        this.sprintKeyHeldOnClose = false;
        this.clickQueue.clear();
    }
}
