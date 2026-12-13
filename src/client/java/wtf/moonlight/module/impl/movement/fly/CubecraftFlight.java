package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.ModernMove;

/**
 * Modern 1.6.3 Flight 的 CUBECRAFT 模式：开启时在地面发 3 个下沉 2 格的落地包，
 * 500ms 后按 tick 奇偶交替“上 0.0625 冲 2.0 / 下 0.06251 停”，timer 1.2/0.4 交替。
 */
public class CubeCraftFlight extends Mode<Fly> {
   private final BoolValue stopMotion = this.bool("Stop Motion", false);
   private final TimerUtil timer = new TimerUtil();
   private double speed;

   public CubeCraftFlight(String name, Fly parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.speed = 0.0;
      if (mc.player != null && mc.player.onGround()) {
         for (int i = 0; i < 3; i++) {
            PacketUtils.sendPacket(ModernMove.pos(mc.player.getX(), mc.player.getY() - 2.0, mc.player.getZ(), true));
         }
      }

      this.timer.reset();
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
      if (mc.player != null) {
         ModernMove.setMotionY(0.0);
         if (this.stopMotion.get()) {
            ModernMove.setMotion(0.0);
         }
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      GameTimer.setSpeed(mc.player.tickCount % 2 == 0 ? 1.2F : 0.4F);
      event.setY(0.0);
      if (MovementUtil.isMoving() && this.timer.hasTimeElapsed(500L)) {
         if (mc.player.onGround()) {
            event.setX(0.0);
            event.setZ(0.0);
            mc.player.jumpFromGround();
            event.setY(mc.player.getDeltaMovement().y);
         } else if (mc.player.tickCount % 2 == 0) {
            event.setY(0.0625);
            this.speed = 2.0;
         } else {
            event.setY(-0.06251);
            this.speed = 0.0;
         }
      } else {
         this.speed = 0.0;
      }

      ModernMove.setSpeed(event, this.speed);
   }
}
