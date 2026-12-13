package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.player.RotationUtil;

/**
 *  Disabler's Grim packet guards, 等价实现
 * These repair outgoing packet state; they do not turn off server-side checks.
 *
 * <p>The dispatch hook runs after event buffers and also sees NoEvent replay. Tracking
 * attempted sends in PacketEvent would mistake cancelled packets for server state.
 * DuplicateRotPlace is optional because changing an already chosen look can change
 * whether a scaffold ray hits its block. The source's double yaw nudge and stale
 * pre-nudge rotation history are deliberately corrected here.
 */
public final class AltGrimDisabler extends Mode<Disabler> {
    private final BoolValue badPacketsA = this.bool("Grim BadPackets A (Alt)", true);
    private final BoolValue badPacketsD = this.bool("Grim BadPackets D (Alt)", true);
    private final BoolValue badPacketsY = this.bool("Grim BadPackets Y (Alt)", true);
    private final BoolValue duplicateRotPlace = this.bool("Grim Duplicate RotPlace (Alt)", false);
    private final BoolValue onlyRemoteServer = this.bool("Only Remote Server (Alt)", false);

    private static volatile AltGrimDisabler active;
    private Connection connection;
    private int lastSentSlot = -1;
    private boolean rotationKnown;
    private boolean rotated;
    private float yaw;
    private float pitch;
    private float yawDiff;
    private float pitchDiff;
    private float lastPlacedYawDiff = Float.NaN;
    private float lastPlacedPitchDiff = Float.NaN;

    public AltGrimDisabler(String name, Disabler parent) {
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
        if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket) {
            this.reset();
        } else if (packet instanceof ClientboundSetHeldSlotPacket held) {
            if (mc.getConnection() != null) this.connection = mc.getConnection().getConnection();
            this.lastSentSlot = held.slot();
        } else if (packet instanceof ClientboundPlayerPositionPacket) {
  // A correction establishes a new look independently of our outgoing history.
            this.resetRotation();
        }
    }

  /**
  * Called once by ConnectionMixin for outgoing client connection packets, after
  * RotationUtil.prepareDispatch and before submission accounting. Null cancels a
  * duplicate slot packet; replacements preserve position and collision flags.
  */
    public static Packet<?> prepareDispatch(Packet<?> packet) {
        AltGrimDisabler mode = active;
        if (mode == null || !mode.getParent().isEnabled() || !mode.isSelected()) return packet;
        return mode.prepare(packet);
    }

    private synchronized Packet<?> prepare(Packet<?> packet) {
        if (mc.player == null || mc.level == null || mc.getConnection() == null
                || !mc.player.isAlive() || mc.player.isSpectator()
                || this.onlyRemoteServer.get() && mc.hasSingleplayerServer()) {
            this.reset();
            return packet;
        }
        Connection currentConnection = mc.getConnection().getConnection();
        if (this.connection != currentConnection) {
            this.reset();
            this.connection = currentConnection;
        }

        if (packet instanceof ServerboundSetCarriedItemPacket held) {
            int slot = held.getSlot();
            if (this.badPacketsY.get() && (slot < 0 || slot > 8)) {
                slot = Mth.clamp(slot, 0, 8);
                packet = new ServerboundSetCarriedItemPacket(slot);
            }
            if (this.badPacketsA.get() && slot >= 0 && slot <= 8 && slot == this.lastSentSlot) return null;
            this.lastSentSlot = slot >= 0 && slot <= 8 ? slot : -1;
            return packet;
        }

        if (packet instanceof ServerboundUseItemOnPacket) {
            if (this.rotated) {
                this.lastPlacedYawDiff = this.yawDiff;
                this.lastPlacedPitchDiff = this.pitchDiff;
                this.rotated = false;
            }
            return packet;
        }
        if (!(packet instanceof ServerboundMovePlayerPacket move) || !move.hasRotation()) return packet;

        float nextYaw = move.getYRot(0.0F);
        float nextPitch = move.getXRot(0.0F);
        if (this.badPacketsD.get()) {
  // Mth.clamp(NaN) is still NaN: use a finite known angle in that case.
            if (Float.isNaN(nextPitch)) nextPitch = this.rotationKnown ? this.pitch : mc.player.getXRot();
            if (Float.isNaN(nextPitch)) nextPitch = 0.0F;
            nextPitch = Mth.clamp(nextPitch, -90.0F, 90.0F);
        }
        if (Float.isFinite(nextYaw) && Float.isFinite(nextPitch)) {
            if (this.rotationKnown) {
                float nextYawDiff = Math.abs(Mth.wrapDegrees(nextYaw - this.yaw));
                float nextPitchDiff = Math.abs(nextPitch - this.pitch);
                if (this.duplicateRotPlace.get()) {
                    if (nextYawDiff > 1.0E-5F && repeated(nextYawDiff, this.lastPlacedYawDiff)) {
                        nextYaw = shiftOneCount(nextYaw, this.yaw, true);
                    }
                    if (nextPitchDiff > 2.0F && repeated(nextPitchDiff, this.lastPlacedPitchDiff)) {
                        nextPitch = shiftOneCount(nextPitch, this.pitch, false);
                    }
                }
  // Commit the angle that will actually be sent, including any nudge.
                this.yawDiff = Math.abs(Mth.wrapDegrees(nextYaw - this.yaw));
                this.pitchDiff = Math.abs(nextPitch - this.pitch);
                this.rotated = true;
            }
            this.yaw = nextYaw;
            this.pitch = nextPitch;
            this.rotationKnown = true;
        } else {
            this.resetRotation();
        }
        if (nextYaw == move.getYRot(0.0F) && nextPitch == move.getXRot(0.0F)) return packet;
        return move.hasPosition()
                ? new ServerboundMovePlayerPacket.PosRot(move.getX(0.0), move.getY(0.0), move.getZ(0.0),
                        nextYaw, nextPitch, move.isOnGround(), move.horizontalCollision())
                : new ServerboundMovePlayerPacket.Rot(nextYaw, nextPitch, move.isOnGround(), move.horizontalCollision());
    }

    private static boolean repeated(float delta, float placedDelta) {
        return Math.abs(delta - placedDelta) < 1.0E-4F;
    }

    private static float shiftOneCount(float current, float previous, boolean isYaw) {
        double step = RotationUtil.sensitivityStep();
        if (!Double.isFinite(step) || step <= 0.0) return current;
        double delta = isYaw ? Mth.wrapDegrees(current - previous) : current - previous;
        int cells = (int)Math.round(delta / step);
        int direction = delta >= 0.0 ? 1 : -1;
        float shifted = RotationUtil.applySensitivityCounts(previous, cells + direction);
        if (!isYaw && (shifted < -90.0F || shifted > 90.0F)) {
            shifted = RotationUtil.applySensitivityCounts(previous, cells - direction);
        }
        return isYaw || shifted >= -90.0F && shifted <= 90.0F ? shifted : current;
    }

    private void reset() {
        this.connection = null;
        this.lastSentSlot = -1;
        this.resetRotation();
    }

    private void resetRotation() {
        this.rotationKnown = false;
        this.rotated = false;
        this.yaw = this.pitch = this.yawDiff = this.pitchDiff = 0.0F;
        this.lastPlacedYawDiff = this.lastPlacedPitchDiff = Float.NaN;
    }
}
