package wtf.moonlight.module.impl.player;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import wtf.moonlight.component.FreeLookComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.RotationUtil;

/** Lightweight manual speed bridging: only supplies crouch; reads the player's view without changing it. */
@ModuleInfo(name = "Eagle", category = Categor.Player)
public final class Eagle extends Module {
    private final BoolValue requireUse = new BoolValue("Require Right Click", true, this);
    private final SliderValue minPitch = new SliderValue("Min Pitch", 50, 35, 80, 1, this);
    private final SliderValue edgeMargin = new SliderValue("Edge Margin", 0.06F, 0.02F, 0.2F, 0.01F, this);
    private final SliderValue minSneakTicks = new SliderValue("Min Sneak Ticks", 1, 1, 5, 1, this);

    private boolean autoSneaking;
    private int sneakTicks;
    private Vec3 lastDirection = Vec3.ZERO;

    @Override
    public void onEnable() {
        this.reset();
    }

    @Override
    public void onDisable() {
        // Input is rebuilt from the real keys every tick; Eagle never holds KeyMapping.keyShift down.
        this.reset();
    }

    @EventTarget
    public void onWorld(WorldEvent event) {
        this.reset();
    }

    private void reset() {
        this.autoSneaking = false;
        this.sneakTicks = 0;
        this.lastDirection = Vec3.ZERO;
    }

    @EventTarget
    @EventPriority(30)
    public void onMoveInput(MoveInputEvent event) {
        if (!this.canBridge(event) || !this.hasBlocks()) {
            this.reset();
            return;
        }

        Vec3 direction = this.moveDirection(event);
        boolean moving = direction.lengthSqr() > 0;
        // A/D and S+A/D are valid. Walking forwards while looking down is not speed bridging.
        if (event.getForward() > 0 || !moving && !this.autoSneaking) {
            this.reset();
            return;
        }
        if (!moving) direction = this.lastDirection;

        List<AABB> supports = this.supports();
        if (supports.isEmpty()) {
            this.reset();
            return;
        }

        Vec3 movement = this.predictMovement(direction, moving);
        double margin = this.edgeMargin.getValue() + (this.autoSneaking ? 0.04 : 0);
        Vec3 caution = movement.lengthSqr() > 1.0E-6 ? movement.normalize() : direction;
        boolean safe = this.supportedPath(supports, movement, caution.scale(margin));
        if (!safe) {
            this.autoSneaking = true;
            this.sneakTicks++;
        } else if (this.autoSneaking && this.sneakTicks < Math.round(this.minSneakTicks.getValue())) {
            this.sneakTicks++;
        } else {
            this.autoSneaking = false;
            this.sneakTicks = 0;
        }

        this.lastDirection = direction;
        if (this.autoSneaking) {
            event.setSneaking(true);
        }
    }

    private boolean canBridge(MoveInputEvent event) {
        return mc.player != null && mc.level != null && mc.gameMode != null
            && mc.gui.screen() == null && mc.isWindowActive()
            && mc.player.isAlive() && !mc.player.isSpectator() && mc.player.onGround()
            && !mc.player.getAbilities().flying && !mc.player.isPassenger()
            && !mc.player.isInWater() && !mc.player.isInLava() && !mc.player.onClimbable()
            && !mc.player.isUsingItem() && !mc.gameMode.isDestroying() && !mc.options.keyAttack.isDown()
            && !event.isJumping() && !event.isSneaking()
            && mc.player.getXRot() >= this.minPitch.getValue()
            && (!this.requireUse.get() || mc.options.keyUse.isDown())
            && !this.isEnabled(Scaffold.class) && !FreeLookComponent.freelooking && !RotationUtil.shouldRotate();
    }

    private boolean hasBlocks() {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = mc.player.getItemInHand(hand);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem item
                && !item.getBlock().defaultBlockState().getCollisionShape(mc.level, mc.player.blockPosition()).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private Vec3 moveDirection(MoveInputEvent event) {
        double yaw = Math.toRadians(mc.player.getYRot());
        return new Vec3(event.getStrafe() * Math.cos(yaw) - event.getForward() * Math.sin(yaw), 0,
            event.getForward() * Math.cos(yaw) + event.getStrafe() * Math.sin(yaw)).normalize();
    }

    private Vec3 predictMovement(Vec3 direction, boolean moving) {
        Vec3 velocity = mc.player.getDeltaMovement().multiply(1, 0, 1);
        // Predict the next STANDING step even while crouching, so releasing sneak cannot immediately leave support.
        // Include velocity separately: changing keys at the edge does not instantly cancel existing momentum.
        return moving ? velocity.add(direction.scale(mc.player.getSpeed() * 0.98)) : velocity;
    }

    private List<AABB> supports() {
        List<AABB> result = new ArrayList<>();
        AABB feet = mc.player.getBoundingBox();
        int top = Mth.floor(feet.minY - 0.001);
        CollisionContext context = CollisionContext.of(mc.player);
        // Only the local footprint and the next step, using collision shapes (including slabs/stairs), not isAir().
        for (int x = Mth.floor(feet.minX - 0.8); x <= Mth.floor(feet.maxX + 0.8); x++) {
            for (int z = Mth.floor(feet.minZ - 0.8); z <= Mth.floor(feet.maxZ + 0.8); z++) {
                for (int y = top - 1; y <= top; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    for (AABB local : mc.level.getBlockState(pos).getCollisionShape(mc.level, pos, context).toAabbs()) {
                        AABB box = local.move(x, y, z);
                        if (box.maxY >= feet.minY - 0.08 && box.maxY <= feet.minY + 0.025) {
                            result.add(box);
                        }
                    }
                }
            }
        }
        return result;
    }

    private boolean supportedPath(List<AABB> supports, Vec3 movement, Vec3 margin) {
        double x = mc.player.getX(), z = mc.player.getZ();
        Vec3 step = movement.add(margin);
        int samples = Math.max(1, (int) Math.ceil(step.horizontalDistance() / 0.04));
        // Check the whole path, so a diagonal corner or a small gap cannot be skipped by the end point.
        for (int i = 0; i <= samples; i++) {
            double t = (double) i / samples;
            boolean supported = false;
            for (AABB box : supports) {
                if (x + step.x * t >= box.minX && x + step.x * t <= box.maxX
                    && z + step.z * t >= box.minZ && z + step.z * t <= box.maxZ) {
                    supported = true;
                    break;
                }
            }
            if (!supported) return false;
        }
        return true;
    }

}
