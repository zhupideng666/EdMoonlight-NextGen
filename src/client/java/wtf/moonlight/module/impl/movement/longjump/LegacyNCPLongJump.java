package wtf.moonlight.module.impl.movement.longjump;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.TeleportEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Legacy Client LongJump —— NCP：地面原地起跳（水平速度清零），离地第一 tick 按当前速度 × NCP Boost strafe，
 * 之后每 tick 按当前速度 strafe；Auto Disable 时第二次落地关闭，Lag Check 被拉回时关闭。
 */
public class LegacyNCPLongJump extends Mode<LongJump> {
   private final SliderValue ncpBoost = this.number("NCP Boost", 20.0, 10.0, 40.0, 0.5);
   private final BoolValue autoDisable = this.bool("Auto Disable", true);
   private final BoolValue lagCheck = this.bool("Lag Check", true);
   private boolean jumped;
   private boolean hasJumped;
   private boolean canBoost;

   public LegacyNCPLongJump(String name, LongJump parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.jumped = false;
      this.hasJumped = false;
      this.canBoost = false;
   }

   @Override
   public void onDisable() {
      if (mc.player != null && !mc.player.isShiftKeyDown()) {
         MovementUtil.stopXZ();
      }
   }

  /** 1.8：keyBindJump.pressed = false，跳跃只由模块触发。 */
   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      event.setJumping(false);
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player.onGround()) {
         this.jumped = true;
         if (this.hasJumped && this.autoDisable.get()) {
            this.toggle();
            return;
         }

         mc.player.jumpFromGround();
         this.hasJumped = true;
         this.canBoost = true;
      }

      if (mc.player.onGround() || mc.player.getAbilities().flying) {
         this.jumped = false;
         MovementUtil.stopXZ();
         return;
      }

      MovementUtil.strafe(MovementUtil.getSpeed() * (this.canBoost ? this.ncpBoost.getValue() : 1.0));
      this.canBoost = false;
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      if (!MovementUtil.isMoving() && this.jumped) {
         MovementUtil.stopXZ();
         event.setX(0.0);
         event.setZ(0.0);
      }
   }

   @EventTarget
   public void onTeleport(TeleportEvent event) {
      if (this.lagCheck.get()) {
         DebugUtil.sendMessage("Disabling LongJump due to lag back");
         this.toggle();
      }
   }
}
