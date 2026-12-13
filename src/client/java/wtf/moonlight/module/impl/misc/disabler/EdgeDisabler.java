package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerSlotStateChangedPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.ContainerInput;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.DebugUtil;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Edge 3.0.0 (ShiftRecode) Disabler, the parts NextGen did not have yet.
 *
 * <p>ACA: Perfect Rotation (yaw/pitch deltas that are exact multiples of 0.1° or 0.25° get one ulp / 1e-4 added),
 * Aim Step (one axis still while the other moves &gt;1°: nudge the still axis by 1e-4), Equal Rotation and
 * Duplicate Look (identical consecutive look). Grim: BadPackets B (interact with self), W (interact with an
 * entity the client does not know), P (container click button invalid for its click type),
 * Y (slot-state packet slot outside 0-8).
 *
 * <p>Runs from ConnectionMixin after RotationUtil/Alt preparation, so it sees the rotation that is really sent,
 * including NoEvent sends. Edge ran it in its SEND event; tracking the dispatched packet keeps its history
 * equal to what the server received.
 */
public final class EdgeDisabler extends Mode<Disabler> {
    private final BoolValue perfectRotation = this.bool("ACA Perfect Rotation (Edge)", true);
    private final BoolValue aimStep = this.bool("ACA Aim Step (Edge)", true);
    private final BoolValue equalRotation = this.bool("ACA Equal Rotation (Edge)", false);
    private final BoolValue duplicateLook = this.bool("Grim Duplicate Look (Edge)", false);
    private final BoolValue badPacketsB = this.bool("Grim BadPackets B (Edge)", false);
    private final BoolValue badPacketsW = this.bool("Grim BadPackets W (Edge)", false);
    private final BoolValue badPacketsP = this.bool("Grim BadPackets P (Edge)", false);
    private final BoolValue badPacketsY = this.bool("Grim BadPackets Y (Edge)", false);

    private static volatile EdgeDisabler active;
    private boolean rotationKnown;
    private boolean teleportPending;
    private float lastYaw;
    private float lastPitch;

    public EdgeDisabler(String name, Disabler parent) {
        super(name, parent);
    }

    @Override
    public synchronized void onEnable() {
        this.reset();
        active = this;
    }

    @Override
    public synchronized void onDisable() {
        if (active == this) active = null;
        this.reset();
    }

    @EventTarget
    public synchronized void onWorld(WorldEvent event) {
        this.reset();
    }

    @EventTarget
    @EventPriority(Integer.MAX_VALUE)
    public synchronized void onPacket(PacketEvent event) {
        if (event.getState() != PacketEvent.State.INCOMING || event.isCancelled()) return;
        Packet<?> packet = event.getPacket();
        if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket
                || packet instanceof ClientboundPlayerPositionPacket) {
  // a correction sets a new look on the server, independent of our history
            this.rotationKnown = false;
        }
    }

  /** ConnectionMixin outgoing hook. Null = drop the packet. */
    public static Packet<?> prepareDispatch(Packet<?> packet) {
        EdgeDisabler mode = active;
        if (mode == null || !mode.getParent().isEnabled() || !mode.isSelected()) return packet;
        return mode.prepare(packet);
    }

    private synchronized Packet<?> prepare(Packet<?> packet) {
        if (mc.player == null || mc.level == null) {
            this.reset();
            return packet;
        }
        if (packet instanceof ServerboundAcceptTeleportationPacket) {
            this.teleportPending = true;
            return packet;
        }
        if (packet instanceof ServerboundInteractPacket || packet instanceof ServerboundAttackPacket) {
  // 1.21.11 Interact also carried attacks; 26.2 split them
            int id = packet instanceof ServerboundAttackPacket attack ? attack.entityId() : ((ServerboundInteractPacket) packet).entityId();
            if (this.badPacketsB.get() && id == mc.player.getId()) return this.drop("BadPackets B");
            if (this.badPacketsW.get() && mc.level.getEntity(id) == null) return this.drop("BadPackets W");
            return packet;
        }
        if (packet instanceof ServerboundContainerClickPacket click) {
            if (this.badPacketsP.get() && !validButton(click.containerInput(), click.buttonNum())) return this.drop("BadPackets P");
            return packet;
        }
        if (packet instanceof ServerboundContainerSlotStateChangedPacket state) {
            if (this.badPacketsY.get() && (state.slotId() < 0 || state.slotId() > 8)) return this.drop("BadPackets Y");
            return packet;
        }
        if (!(packet instanceof ServerboundMovePlayerPacket move) || !move.hasRotation()) return packet;

        float yaw = move.getYRot(0.0F);
        float pitch = move.getXRot(0.0F);
        boolean teleport = this.teleportPending;
        this.teleportPending = false;
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            this.rotationKnown = false;
            return packet;
        }
        if (this.rotationKnown) {
  // Perfect Rotation first (Edge order), skipped on the look right after a teleport confirm
            if (this.perfectRotation.get() && !teleport) {
                float y = perfect(yaw, this.lastYaw, true);
                float p = perfect(pitch, this.lastPitch, false);
                if (y != yaw || p != pitch) this.log("Perfect Rotation");
                yaw = y;
                pitch = p;
            }
            double dYaw = Math.abs(Mth.wrapDegrees((double) this.lastYaw - yaw));
            double dPitch = Math.abs(this.lastPitch - pitch);
            if (this.aimStep.get()) {
                if (dYaw < 1.0E-5 && dPitch > 1.0) {
                    yaw += 1.0E-4F;
                    this.log("Aim Step");
                } else if (dPitch < 1.0E-5 && dYaw > 1.0) {
                    pitch = nudgePitch(pitch);
                    this.log("Aim Step");
                }
            }
            if (this.equalRotation.get() && yaw == this.lastYaw && pitch == this.lastPitch) {
                yaw += 0.001F;
                pitch = nudgePitch(pitch);
                this.log("Equal Rotation");
            }
            if (this.duplicateLook.get() && yaw == this.lastYaw && pitch == this.lastPitch && yaw != 0.0F) {
                yaw += (float) ThreadLocalRandom.current().nextDouble(1.0E-4, 1.0E-3);
            }
        }
        this.lastYaw = yaw;
        this.lastPitch = pitch;
        this.rotationKnown = true;
        if (yaw == move.getYRot(0.0F) && pitch == move.getXRot(0.0F)) return packet;
        return move.hasPosition()
                ? new ServerboundMovePlayerPacket.PosRot(move.getX(0.0), move.getY(0.0), move.getZ(0.0),
                        yaw, pitch, move.isOnGround(), move.horizontalCollision())
                : new ServerboundMovePlayerPacket.Rot(yaw, pitch, move.isOnGround(), move.horizontalCollision());
    }

  /** Edge computeFloat: a delta that is an exact multiple of 0.1 or 0.25 gets max(1e-4, ulp) added. */
    private static float perfect(float value, float last, boolean yaw) {
        if (!yaw && (value < -90.0F || value > 90.0F)) return value;
        double delta = yaw ? Math.abs(Mth.wrapDegrees((double) Mth.wrapDegrees(value) - Mth.wrapDegrees(last)))
                : Math.abs((double) value - last);
        if (delta <= 1.0E-10 || !multipleOf(delta, 0.1) && !multipleOf(delta, 0.25)) return value;
        float step = Math.max(1.0E-4F, Math.ulp(value));
        if (step >= 0.25F) return value;
        float out = value + step;
        if (!yaw && out > 90.0F) out = value - step;
        return out;
    }

    private static boolean multipleOf(double value, double unit) {
        double q = value / unit;
        return Math.abs(q - Math.rint(q)) <= 1.0E-10;
    }

    private static float nudgePitch(float pitch) {
        return pitch + (pitch >= 90.0F ? -1.0E-4F : 1.0E-4F);
    }

    private static boolean validButton(ContainerInput type, int button) {
        return switch (type) {
            case PICKUP, QUICK_MOVE, CLONE -> button >= 0 && button <= 2;
            case SWAP -> button >= 0 && button <= 8 || button == 40;
            case THROW -> button == 0 || button == 1;
            case QUICK_CRAFT -> button >= 0 && button <= 10 && button != 3 && button != 7;
            case PICKUP_ALL -> button == 0;
        };
    }

    private Packet<?> drop(String check) {
        this.log(check);
        return null;
    }

    private void log(String check) {
        if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.DISABLER)) DebugUtil.sendMessage("§7[Disabler] " + check);
    }

    private void reset() {
        this.rotationKnown = false;
        this.teleportPending = false;
        this.lastYaw = this.lastPitch = 0.0F;
    }
}
