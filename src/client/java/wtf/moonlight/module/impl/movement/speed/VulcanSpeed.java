package wtf.moonlight.module.impl.movement.speed;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Modern (1.21.11) Speed —— Vulcan：移动时落地自动跳，每 tick 按当前速度重新 strafe；
 * Damage Boost 在 hurtTime==1 时速度翻倍；LagBack Check 被拉回时关闭 Speed。
 * 原版直接调 jump()，这里改走跳跃输入（1.21.2+ 服务端按 PlayerInput 判断跳跃）。
 */
public class VulcanSpeed extends Mode<Speed> {
   private final BoolValue damageBoost = this.bool("Damage Boost", false);
   private final BoolValue lagBackCheck = this.bool("LagBack Check", true);

   public VulcanSpeed(String name, Speed parent) {
      super(name, parent);
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (MovementUtil.isMoving() && mc.player.onGround() && !mc.options.keyJump.isDown()) {
         event.setJumping(true);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre()) {
         return;
      }

      if (this.damageBoost.get() && mc.player.hurtTime == 1) {
         MovementUtil.strafe(MovementUtil.getSpeed() * 2.0);
      }

      MovementUtil.strafe(MovementUtil.getSpeed());
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (this.lagBackCheck.get() && event.getState() == PacketEvent.State.INCOMING && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         DebugUtil.sendMessage("Vulcan Speed: lag detected");
         this.toggle();
      }
   }
}
