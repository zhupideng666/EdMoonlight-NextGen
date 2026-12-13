package wtf.moonlight.module.impl.movement.wallclimb;

import com.cubk.EventTarget;
import net.minecraft.util.Mth;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.movement.WallClimb;
import wtf.moonlight.module.submode.Mode;

/**
 * Edge 3.0.0 (ShiftRecode) Spider "Test".
 * Against a wall: sprint off; on the first tick (still on ground) the sent X/Z is pushed 1e-4 toward the input
 * direction (strafe counts as ±70°), so the server registers the wall contact; then every tick whose vertical
 * motion is ≤ 0 is sent as onGround and the player jumps again. Leaving the wall on the ground ends the climb.
 */
public final class EdgeWallClimb extends Mode<WallClimb> {
    private boolean climbing;

    public EdgeWallClimb(String name, WallClimb parent) {
        super(name, parent);
    }

    @Override
    public void onEnable() {
        this.climbing = false;
    }

    @EventTarget
    public void onMotion(MotionEvent event) {
        if (!event.isPre() || mc.player == null || mc.level == null) return;
        if (mc.player.horizontalCollision) {
            mc.player.setSprinting(false);
            if (!this.climbing && mc.player.onGround()) {
                this.climbing = true;
                float forward = mc.player.zza;
                float yaw = mc.player.getYRot() + (forward < 0.0F ? 180.0F : 0.0F);
                float scale = forward < 0.0F ? -0.5F : forward > 0.0F ? 0.5F : 1.0F;
                if (mc.player.xxa > 0.0F) yaw -= 70.0F * scale;
                else if (mc.player.xxa < 0.0F) yaw += 70.0F * scale;
                float rad = (float) Math.toRadians(yaw);
                event.setX(event.getX() + Mth.sin(rad) * 1.0E-4F);
                event.setZ(event.getZ() - Mth.cos(rad) * 1.0E-4F);
            }
            if (mc.player.getDeltaMovement().y <= 0.0 && this.climbing) {
                event.setOnGround(true);
                mc.player.jumpFromGround();
            }
        } else if (mc.player.onGround()) {
            this.climbing = false;
        }
    }
}
