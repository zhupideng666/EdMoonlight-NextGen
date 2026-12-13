package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.component.GrimPlaceComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * AntiCheatAddition packet shaping, after the ideas in Quiet's Disabler ("ACA Fast Switch", "ACA Inventory Frequency"),
 * re-derived from the ACA source the test server runs:
 * <ul>
 *  <li>Fastswitch flags a held-slot change that is not a neighbour (|a-b| > 1, 0&lt;-&gt;8 counts as a neighbour) within
 *  50 ms of the previous non-neighbour change, while in combat or right-clicking (25 VL). Neighbour changes return
 *  before the timer is updated, so a jump is sent as its neighbour steps in the same dispatch. Quiet paced one step
 *  per tick instead; that leaves the server on a wrong item for several ticks (Scaffold's spoofed block slot
 *  would place nothing), and Grim has no check on several slot packets per tick.</li>
 *  <li>Inventory.Frequency flags closing a container 350 ms or less after it opened. The close packet is held until
 *  360 ms after the matching open screen packet (Quiet used 150 ms from an older ACA).</li>
 * </ul>
 */
public final class AcaDisabler extends Mode<Disabler> {
    private static final long OPEN_CLOSE_TIME = 360L;

    private final BoolValue fastSwitch = this.bool("ACA Fast Switch", true);
    private final BoolValue inventoryFrequency = this.bool("ACA Inventory Frequency", true);

    private long openedAt;
    private int openedContainer = -1;
    private ServerboundContainerClosePacket heldClose;
    private boolean splitting;

    public AcaDisabler(String name, Disabler parent) {
        super(name, parent);
    }

    @Override
    public void onEnable() {
        this.reset();
    }

    @Override
    public void onDisable() {
        this.releaseClose();
        this.reset();
    }

    @EventTarget
    public void onWorld(WorldEvent event) {
        this.reset();
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (this.heldClose != null && System.currentTimeMillis() - this.openedAt >= OPEN_CLOSE_TIME) {
            this.releaseClose();
        }
    }

    @EventTarget
    @EventPriority(Integer.MIN_VALUE)
    public void onPacket(PacketEvent event) {
        Packet<?> packet = event.getPacket();
        if (event.getState() == PacketEvent.State.INCOMING) {
            if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket) {
                this.heldClose = null;
                this.reset();
            } else if (packet instanceof ClientboundOpenScreenPacket open) {
  // Opening a menu already replaces the old one on the server; a held close would now close the new one.
                this.heldClose = null;
                this.openedAt = System.currentTimeMillis();
                this.openedContainer = open.getContainerId();
            }
            return;
        }
        if (event.isCancelled() || mc.player == null || this.splitting) {
            return;
        }

        if (this.fastSwitch.get() && packet instanceof ServerboundSetCarriedItemPacket held && !BlinkComponent.blinking) {
            int from = GrimPlaceComponent.serverSlot();
            int to = held.getSlot();
            if (from < 0 || from > 8 || to < 0 || to > 8 || neighbour(from, to)) {
                return;
            }
  // Shortest way round the hotbar; every step is a neighbour for ACA, the last one is the real packet.
            int forward = Math.floorMod(to - from, 9);
            int step = forward <= 4 ? 1 : -1;
            event.setCancelled(true);
            this.splitting = true;
            try {
                for (int slot = Math.floorMod(from + step, 9); ; slot = Math.floorMod(slot + step, 9)) {
                    PacketUtils.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(slot));
                    if (slot == to) break;
                }
            } finally {
                this.splitting = false;
            }
            return;
        }

        if (this.inventoryFrequency.get() && packet instanceof ServerboundContainerClosePacket close
            && close.getContainerId() != 0 && close.getContainerId() == this.openedContainer
            && System.currentTimeMillis() - this.openedAt < OPEN_CLOSE_TIME) {
            event.setCancelled(true);
            this.heldClose = close;
            this.openedContainer = -1;
        }
    }

    private static boolean neighbour(int a, int b) {
        return Math.abs(a - b) <= 1 || a == 0 && b == 8 || a == 8 && b == 0;
    }

    private void releaseClose() {
        ServerboundContainerClosePacket close = this.heldClose;
        this.heldClose = null;
        if (close != null && mc.getConnection() != null) {
            PacketUtils.sendPacketNoEvent(close);
        }
    }

    private void reset() {
        this.openedAt = 0L;
        this.openedContainer = -1;
        this.splitting = false;
    }
}
