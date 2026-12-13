package wtf.moonlight.module.impl.player;

import com.cubk.EventTarget;
import com.cubk.EventPriority;
import java.util.IdentityHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.Client;
import wtf.moonlight.core.ext.PacketBreakGameModeExt;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.player.GrimRotation;

/**  PacketBreak: retained START, predicted break time and post-break look hold, ported to 26.2. */
@ModuleInfo(name = "PacketBreak", category = Categor.Player)
public final class PacketBreak extends Module {
    private final SliderValue range = new SliderValue("Range", 4.5F, 1.0F, 6.0F, 0.1F, this);
    private final BoolValue rotate = new BoolValue("Rotate", true, this);
    private final SliderValue rotationSpeed = new SliderValue("Rotation Speed", 45, 1, 180, 1, this, rotate::get);
    private final BoolValue hold = new BoolValue("Hold", true, this);
    private final SliderValue extraPercent = new SliderValue("Extra %", 10, 0, 50, 1, this);
    private final SliderValue endHold = new SliderValue("End Hold", 2, 0, 4, 1, this, rotate::get);
    private final BoolValue swing = new BoolValue("Swing", true, this);
    private BlockPos target;
    private Direction face;
    private Vec3 aim;
    private float accumulated;
    private float maximumDamage;
    private int elapsedTicks;
    private boolean landed;
    private float[] heldRotation;
    private int holdTicks;
    private float[] ownedRotation;
    private ItemStack startedItem = ItemStack.EMPTY;
    private final IdentityHashMap<ServerboundPlayerActionPacket, ItemStack> pendingStarts = new IdentityHashMap<>();

    @Override
    public void onDisable() { clear(true); pendingStarts.clear(); }

    @EventTarget
    public void onWorld(WorldEvent event) {
  // Never replay an old world's ABORT into a new dimension/connection.
        clear(false);
        pendingStarts.clear();
    }

    private boolean canMine() {
        return mc.player != null && mc.level != null && mc.gameMode != null && mc.getConnection() != null
            && mc.player.isAlive() && !mc.player.isSpectator() && !mc.player.hasInfiniteMaterials()
            && !isEnabled(FastBreak.class);
    }

    @EventTarget
    @EventPriority(-5)
    public void onPacket(PacketEvent event) {
        if (event.getState() != PacketEvent.State.OUTGOING || event.isCancelled()
            || !(event.getPacket() instanceof ServerboundPlayerActionPacket packet) || !canMine()) return;
        if (packet.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
            HitResult realHit = realViewHit();
            if (!(realHit instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !hit.getBlockPos().equals(packet.getPos())) return;
  // Commit only at dispatch: Blink and other cancellation/buffering can defer this START.
            if (pendingStarts.size() >= 16) pendingStarts.clear();
            pendingStarts.put(packet, mc.player.getMainHandItem().copy());
        } else if (target != null && target.equals(packet.getPos())) {
            if (packet.getAction() == ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK) {
                if (hold.get()) event.setCancelled(true);
                else clear(false);
            } else if (packet.getAction() == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK) {
  // Completion belongs to our prediction window, including when another module emits STOP.
                event.setCancelled(true);
            }
        }
    }

  /** Suppress vanilla progress/STOP while this module owns that START session. */
    public boolean controls(BlockPos pos) {
        if (target != null && mc.player != null
            && !ItemStack.isSameItemSameComponents(startedItem, mc.player.getMainHandItem())) clear(true);
        return isEnabled() && canMine() && target != null && target.equals(pos);
    }

    public static void onPacketDispatched(ServerboundPlayerActionPacket packet) {
        var modules = Client.INSTANCE.getModuleManager();
        PacketBreak module = modules == null ? null : modules.getModule(PacketBreak.class);
        if (module == null || !module.isEnabled()) return;
        if (module.target != null && module.target.equals(packet.getPos())
            && (packet.getAction() == ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK
                || packet.getAction() == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK)) {
  // NoEvent/Blink replay skips onPacket. A dispatched ABORT really ended the server session.
            module.clear(false);
            return;
        }
        ItemStack item = module.pendingStarts.remove(packet);
        if (item == null || !module.canMine()) return;
        module.clear(true);
        module.target = packet.getPos().immutable();
        module.face = packet.getDirection();
        module.startedItem = item;
        module.landed = mc.player.onGround();
    }

  /** Attack selection follows the camera while the mining rotation is silent. Includes entity occlusion. */
    public HitResult attackHit(HitResult original) {
        return isEnabled() && rotate.get() && (target != null || heldRotation != null) && canMine()
            ? realViewHit() : original;
    }

    private double reach() {
        return Math.min(range.getValue(), mc.player.blockInteractionRange());
    }

    private HitResult realViewHit() {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = Vec3.directionFromRotation(mc.player.getXRot(), mc.player.getYRot());
        double blockReach = reach();
        double entityReach = mc.player.entityInteractionRange();
        double searchReach = Math.max(blockReach, entityReach);
        Vec3 end = eye.add(look.scale(searchReach));
        BlockHitResult block = mc.level.clip(new ClipContext(eye, eye.add(look.scale(blockReach)),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        double closest = block.getType() == HitResult.Type.BLOCK ? eye.distanceToSqr(block.getLocation()) : searchReach * searchReach;
        var entity = ProjectileUtil.getEntityHitResult(mc.player, eye, end,
            mc.player.getBoundingBox().expandTowards(look.scale(searchReach)).inflate(1),
            other -> !other.isSpectator() && other.isPickable(), closest);
        return entity != null && eye.distanceToSqr(entity.getLocation()) <= entityReach * entityReach ? entity : block;
    }

    @EventTarget
    public void onUpdate(UpdateEvent event) {
        if (!canMine()) { clear(true); return; }
        if (heldRotation != null) {
            if (holdTicks-- > 0 && rotate.get()) { ownRotation(heldRotation); return; }
            releaseRotation();
            heldRotation = null;
        }
        if (target == null) return;
        if (!ItemStack.isSameItemSameComponents(startedItem, mc.player.getMainHandItem())) { clear(true); return; }
        var state = mc.level.getBlockState(target);
        if (state.isAir() || state.getDestroySpeed(mc.level, target) < 0
            || !mc.level.getWorldBorder().isWithinBounds(target)
            || mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(target)) > reach() * reach()) {
            clear(true);
            return;
        }
        if (rotate.get()) {
            if (!aimAtTarget()) { clear(true); return; }
        } else {
            releaseRotation();
        }
        landed |= mc.player.onGround();
        float[] wire = wireRotation();
  // Count progress only once the server has received a look that intersects the selected block.
        BlockHitResult wireHit = trace(wire);
        if (rotate.get() && wireHit == null) return;
        float damage = state.getDestroyProgress(mc.player, mc.level, target);
        if (landed && !mc.player.onGround()) damage *= 5;
        if (!(damage > 0) || !Float.isFinite(damage)) { clear(true); return; }
        maximumDamage = Math.max(maximumDamage, damage);
        accumulated = Math.min(1, accumulated + damage);
        elapsedTicks++;
        int predicted = Math.max(1, (int)Math.ceil(1.0 / maximumDamage));
        int extra = Math.max(1, (int)Math.ceil(predicted * extraPercent.getValue() / 100.0));
        float progress = Math.min(accumulated, (float)elapsedTicks / (predicted + extra));
        mc.level.destroyBlockProgress(mc.player.getId(), target, Math.min(9, (int)(progress * 10)));
        if (swing.get()) mc.player.swing(InteractionHand.MAIN_HAND);
        else PacketUtils.sendPacket(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
        if (accumulated >= 1 && elapsedTicks >= (long)predicted + extra) {
            BlockPos finished = target;
            Direction finishFace = wireHit != null ? wireHit.getDirection() : face;
  // Match vanilla: local removal and sequenced STOP share a prediction window, so server ACK can roll back.
            try (var prediction = mc.level.getBlockStatePredictionHandler().startPredicting()) {
                mc.gameMode.destroyBlock(finished);
                PacketUtils.sendPacketNoEvent(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, finished, finishFace, prediction.currentSequence()));
            }
            clearProgress();
            target = null;
            aim = null;
            holdTicks = rotate.get() ? endHold.getValue().intValue() : 0;
            heldRotation = holdTicks > 0 ? wire.clone() : null;
            if (heldRotation == null) releaseRotation();
            else ownRotation(heldRotation);
        }
    }

    private float[] wireRotation() {
        float[] wire = RotationUtil.serverRotation;
        return wire != null && wire.length >= 2 ? wire.clone() : new float[]{mc.player.getYRot(), mc.player.getXRot()};
    }

    private BlockHitResult trace(float[] rotation) {
        Vec3 eye = mc.player.getEyePosition();
        BlockHitResult hit = mc.level.clip(new ClipContext(eye,
            eye.add(Vec3.directionFromRotation(rotation[1], rotation[0]).scale(reach())),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(target) ? hit : null;
    }

    private boolean aimAtTarget() {
        if (aim == null || trace(RotationUtil.getRotations(aim)) == null) {
            var shape = mc.level.getBlockState(target).getShape(mc.level, target);
            if (shape.isEmpty()) return false;
            Vec3 eye = mc.player.getEyePosition();
            float[] base = wireRotation();
            double best = Double.POSITIVE_INFINITY;
            aim = null;
  // Face samples are bounded by the target's shape; no world/entity scan.
            for (AABB localBox : shape.toAabbs()) {
                AABB box = localBox.move(target);
                for (Direction side : Direction.values()) {
                    if (side.getStepX() * (eye.x - box.getCenter().x)
                        + side.getStepY() * (eye.y - box.getCenter().y)
                        + side.getStepZ() * (eye.z - box.getCenter().z) <= 0) continue;
                    for (double u : new double[]{0.2, 0.5, 0.8}) {
                        for (double v : new double[]{0.2, 0.5, 0.8}) {
                            Vec3 point = facePoint(box, side, u, v);
                            float[] rotation = RotationUtil.getRotations(point);
                            BlockHitResult hit = trace(rotation);
                            if (hit == null || hit.getDirection() != side) continue;
                            double score = Math.abs(Mth.wrapDegrees(rotation[0] - base[0])) + 1.5 * Math.abs(rotation[1] - base[1]);
                            if (score < best) { best = score; aim = point; face = side; }
                        }
                    }
                }
            }
            if (aim == null) return false;
        }
        float[] base = wireRotation();
        float[] desired = RotationUtil.getRotations(aim);
        float speed = rotationSpeed.getValue();
  // NextGen's existing Grim smoother already implements source-style inertia/GCD and tracks dispatched deltas.
        ownRotation(GrimRotation.step(base, desired, speed, speed));
        return true;
    }

    private static Vec3 facePoint(AABB box, Direction side, double u, double v) {
        double x = Mth.lerp(u, box.minX + 1E-4, box.maxX - 1E-4);
        double y = Mth.lerp(u, box.minY + 1E-4, box.maxY - 1E-4);
        double z = Mth.lerp(v, box.minZ + 1E-4, box.maxZ - 1E-4);
        return switch (side) {
            case DOWN -> new Vec3(x, box.minY, z);
            case UP -> new Vec3(x, box.maxY, z);
            case NORTH -> new Vec3(x, Mth.lerp(v, box.minY + 1E-4, box.maxY - 1E-4), box.minZ);
            case SOUTH -> new Vec3(x, Mth.lerp(v, box.minY + 1E-4, box.maxY - 1E-4), box.maxZ);
            case WEST -> new Vec3(box.minX, y, z);
            case EAST -> new Vec3(box.maxX, y, z);
        };
    }

    private void ownRotation(float[] rotation) {
        RotationUtil.setRotation(rotation, MovementCorrection.SILENT, 1, false);
        ownedRotation = RotationUtil.currentRotation;
    }

    private void releaseRotation() {
        RotationUtil.releaseRotation(ownedRotation);
        ownedRotation = null;
    }

    private void clearProgress() {
        if (target != null && mc.level != null && mc.player != null) mc.level.destroyBlockProgress(mc.player.getId(), target, -1);
        if (target != null && mc.gameMode instanceof PacketBreakGameModeExt gameMode) gameMode.ed$finishPacketBreak(target);
        accumulated = maximumDamage = 0;
        elapsedTicks = 0;
        landed = false;
    }

    private void clear(boolean abort) {
        if (abort && target != null && mc.player != null && mc.level != null && mc.getConnection() != null) {
            PacketUtils.sendPacketNoEvent(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, target, face));
        }
        clearProgress();
        target = null;
        startedItem = ItemStack.EMPTY;
        aim = null;
        heldRotation = null;
        holdTicks = 0;
        releaseRotation();
    }
}
