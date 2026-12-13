package wtf.moonlight.module.impl.player.nofall;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.player.NoFall;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Edge 3.0.0 (ShiftRecode) NoFall: let Grim reset the fall instead of spoofing the ground.
 *
 * <ol>
 *  <li>WAIT_CONTACT: falling far enough to take damage. The first outgoing movement packet that says onGround is
 *  dropped and START_FALL_FLYING is sent instead. Without an elytra Grim treats that as invalid and sets the
 *  player back (a server teleport, which resets the server's fall distance).</li>
 *  <li>WAIT_CORRECTION: every movement packet is dropped until the teleport (S08) arrives.</li>
 *  <li>WAIT_CONFIRM: the accept-teleport with that id goes out.</li>
 *  <li>REPLACE_POSITION: the PosRot vanilla sends after a teleport is replaced by the same position +1e-8 with
 *  onGround=false, the local fall distance is reset and the next tick sends a full position.</li>
 * </ol>
 * 40 ticks without progress aborts. A wearable glider in the chest slot aborts (START_FALL_FLYING would be valid).
 */
public class GrimResyncNoFall extends Mode<NoFall> {
    private enum State { IDLE, WAIT_CONTACT, WAIT_CORRECTION, WAIT_CONFIRM, REPLACE_POSITION }

    private static volatile GrimResyncNoFall active;
    private static java.lang.reflect.Field positionReminderField;

    private LocalPlayer trackedPlayer;
    private volatile State state = State.IDLE;
    private int stateTicks;
    private volatile int correctionId;
    private boolean forcePositionUpdate;

    public GrimResyncNoFall(String name, NoFall parent) {
        super(name, parent);
    }

  /** Disabler Grim Post must not hold the setback while the resync waits for it (Edge isValidEx). */
    public static boolean isBusy() {
        GrimResyncNoFall mode = active;
        return mode != null && mode.getParent().isEnabled() && mode.isSelected() && mode.inSequence();
    }

    private boolean inSequence() {
        State s = this.state;
        return s == State.WAIT_CORRECTION || s == State.WAIT_CONFIRM || s == State.REPLACE_POSITION;
    }

    @Override
    public void onEnable() {
        this.resetAll();
        active = this;
    }

    @Override
    public void onDisable() {
        if (mc.player != null && mc.player == this.trackedPlayer && (this.inSequence() || this.forcePositionUpdate)) {
            setPositionReminder(mc.player, 20);
        }
        this.resetAll();
        if (active == this) active = null;
    }

    @EventTarget
    public void onWorld(WorldEvent event) {
        this.resetAll();
    }

    @EventTarget
    public void onTick(PlayerTickEvent event) {
        if (event.getState() != PlayerTickEvent.State.PRE) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.isAlive()) {
            this.resetAll();
            return;
        }
        if (player != this.trackedPlayer) {
            this.resetAll();
            this.trackedPlayer = player;
        }
        if (this.forcePositionUpdate) {
            setPositionReminder(player, 20);
            this.forcePositionUpdate = false;
        }
        if (this.inSequence()) {
            if (++this.stateTicks > 40) {
                setPositionReminder(player, 20);
                this.idle();
            }
        } else if (falling(player) && this.wouldTakeDamage(player)) {
            if (this.state == State.IDLE) this.state = State.WAIT_CONTACT;
        } else if (this.state == State.WAIT_CONTACT) {
            this.idle();
        }
    }

    @EventTarget
    @EventPriority(-200)
    public void onPacket(PacketEvent event) {
        if (event.isCancelled()) return;
        if (event.getState() == PacketEvent.State.INCOMING) {
            if (event.getPacket() instanceof ClientboundPlayerPositionPacket teleport) {
                LocalPlayer player = mc.player;
                Connection connection = mc.getConnection() == null ? null : mc.getConnection().getConnection();
  // INCOMING runs on the netty thread unless Grim Post replays it; switch to the main thread like Edge
                mc.execute(() -> {
                    if (player != null && player == mc.player && player == this.trackedPlayer && mc.getConnection() != null
                            && mc.getConnection().getConnection() == connection && this.inSequence()) {
                        this.correctionId = teleport.id();
                        this.stateTicks = 0;
                        this.state = State.WAIT_CONFIRM;
                    }
                });
            }
            return;
        }

        LocalPlayer player = mc.player;
        if (player == null || player != this.trackedPlayer || mc.level == null || mc.getConnection() == null) {
            this.resetAll();
            return;
        }
        if (event.getPacket() instanceof ServerboundMovePlayerPacket move) {
            if (this.state == State.WAIT_CONTACT && move.isOnGround()) {
                if (LivingEntity.canGlideUsing(player.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST)) {
                    this.idle();
                    return;
                }
                this.state = State.WAIT_CORRECTION;
                this.stateTicks = 0;
                event.setCancelled(true);
                PacketUtils.sendPacketNoEvent(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            } else if (this.state == State.REPLACE_POSITION && move instanceof ServerboundMovePlayerPacket.PosRot) {
                double x = move.getX(player.getX());
                double y = move.getY(player.getY()) + 1.0E-8;
                double z = move.getZ(player.getZ());
                event.setCancelled(true);
                try {
                    PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(x, y, z,
                            move.getYRot(player.getYRot()), move.getXRot(player.getXRot()), false, false));
                    player.setPos(x, y, z);
                    player.setOnGround(false);
                    player.horizontalCollision = false;
                    player.minorHorizontalCollision = false;
                    player.verticalCollision = false;
                    player.verticalCollisionBelow = false;
                    player.resetFallDistance();
                    this.forcePositionUpdate = true;
                } finally {
                    this.idle();
                }
            } else if (this.inSequence()) {
                event.setCancelled(true);
            }
        } else if (this.state == State.WAIT_CONFIRM && event.getPacket() instanceof ServerboundAcceptTeleportationPacket confirm
                && confirm.getId() == this.correctionId) {
            event.setCancelled(true);
            PacketUtils.sendPacketNoEvent(confirm);
            this.stateTicks = 0;
            this.state = State.REPLACE_POSITION;
        }
    }

    private static boolean falling(LocalPlayer player) {
        return !player.onGround() && !player.isPassenger() && !player.getAbilities().mayfly && !player.getAbilities().flying
                && !player.isFallFlying() && !player.isInWater() && !player.isInLava() && !player.onClimbable()
                && player.getDeltaMovement().y < 0.0;
    }

    private boolean wouldTakeDamage(LocalPlayer player) {
        if (player.is(EntityTypeTags.FALL_DAMAGE_IMMUNE)) return false;
        float fall = (float) (player.fallDistance + Math.max(0.0, -player.getDeltaMovement().y));
        if (fall < this.getParent().fallDistance.getValue()) return false;
        float over = fall - (float) player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
        return Math.ceil(over * player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER)) > 0.0;
    }

    private void idle() {
        this.state = State.IDLE;
        this.stateTicks = 0;
        this.correctionId = 0;
    }

    private void resetAll() {
        this.trackedPlayer = null;
        this.forcePositionUpdate = false;
        this.idle();
    }

    private static void setPositionReminder(LocalPlayer player, int value) {
        try {
            if (positionReminderField == null) {
                positionReminderField = LocalPlayer.class.getDeclaredField("positionReminder");
                positionReminderField.setAccessible(true);
            }
            positionReminderField.setInt(player, value);
        } catch (ReflectiveOperationException ignored) {
        }
    }
}
