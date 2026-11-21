package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import java.util.concurrent.ThreadLocalRandom;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RemixMove;

/**
 * Remix 1.6.3 Flight 的 CUBECRAFT2 模式：开启时自伤，受伤前原地不动；
 * 受伤后地面起跳 ×2.145 加速，空中锁 Y（偶数 tick 微抬），按 Hypixel 式摩擦衰减。
 * 空中按跳跃/潜行 ±1.25 升降。
 */
public class Cubecraft2Flight extends Mode<Fly> {
   private final SliderValue speedValue = this.number("Speed", 2.0, 0.1, 9.5, 0.1);
   private final SliderValue timerValue = this.number("Timer", 2.0, 1.0, 10.0, 0.1);
   private final BoolValue timerBoost = this.bool("Timer Boost", false);
   private final SliderValue timerDuration = this.number("Timer Duration", 400.0, 50.0, 1000.0, 50.0, () -> !this.timerBoost.get());
   private final ListValue damageMode = this.list("Damage Mode", new String[]{"Vanilla", "NCP", "Hypixel J", "Hypixel MP", "Hypixel D"}, "Hypixel D");
   private final TimerUtil timer = new TimerUtil();
   private boolean wasOnGround;
   private boolean damaged;
   private double lastDist;
   private double speed;
   private int airTicks;

   public Cubecraft2Flight(String name, Fly parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      if (mc.player != null && mc.player.onGround()) {
         damage(RemixMove.fallDamageHeight() + 1.0E-5, this.damageMode.getValue());
      }

      this.wasOnGround = false;
      this.damaged = false;
      this.lastDist = 0.0;
      this.speed = 0.0;
      this.airTicks = 0;
      this.timer.reset();
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      GameTimer.setSpeed(0.8F);
      if (!mc.player.onGround()) {
         RemixMove.setMotionY(0.0);
         if (this.airTicks % 2 == 0) {
            mc.player.setPos(mc.player.getX(), mc.player.getY() + ThreadLocalRandom.current().nextDouble(1.0E-14, 1.0E-9), mc.player.getZ());
         }

         this.airTicks++;
         if (!this.timerBoost.get() || this.timer.hasTimeElapsed(this.timerDuration.getValue().longValue())) {
            GameTimer.setSpeed(1.0F);
         }

         if (mc.options.keyJump.isDown()) {
            RemixMove.setMotionY(1.25);
         }

         if (mc.options.keyShift.isDown()) {
            RemixMove.setMotionY(-1.25);
         }
      }

      if (mc.player.hurtTime > 0) {
         this.damaged = true;
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre()) {
         return;
      }

      this.lastDist = RemixMove.lastDistance();
      if (this.damageMode.is("Hypixel D")) {
         if (this.airTicks == 6) {
            event.setOnGround(true);
         } else if (this.airTicks < 6) {
            event.setOnGround(false);
         }
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      if (!this.damaged) {
         event.setX(0.0);
         event.setZ(0.0);
         return;
      }

      if (!MovementUtil.isMoving()) {
         this.speed = RemixMove.base();
         this.wasOnGround = false;
         this.lastDist = 0.0;
         RemixMove.setSpeed(event, 0.0);
         return;
      }

      double base = RemixMove.base();
      if (mc.player.onGround()) {
         if (this.wasOnGround) {
            double jump = RemixMove.jumpMotion();
            RemixMove.setMotionY(jump);
            event.setY(jump);
            this.speed *= 2.145F;
            if (this.timerBoost.get() && !this.timer.hasTimeElapsed(this.timerDuration.getValue().longValue())) {
               GameTimer.setSpeed(this.timerValue.getValue());
            }
         } else {
            this.speed = RemixMove.rawBase() * this.speedValue.getValue();
         }
      } else if (this.wasOnGround) {
         this.speed = this.lastDist - 0.66 * (this.lastDist - base);
      } else {
         double a = this.lastDist - this.lastDist / 160.0;
         double b = this.lastDist - (this.lastDist - base) / 33.3;
         double c = this.lastDist - (this.lastDist - base) * 0.02;
         this.speed = Math.max(a, Math.max(b, c)) - 1.0E-5;
      }

      this.speed = Math.max(this.speed, base);
      RemixMove.setSpeed(event, this.speed);
      this.wasOnGround = mc.player.onGround();
   }

   /** Remix Flight 自伤：按模式发上下抖动的非落地包累计下落距离，最后（除 Hypixel D）补一个落地包。 */
   static void damage(double height, String mode) {
      double[] offsets;
      switch (mode) {
         case "Hypixel J":
            offsets = new double[]{RemixMove.jumpMotion(), 0.1040803780930446};
            break;
         case "Hypixel MP":
            offsets = new double[]{0.06F, 0.1040803780930446};
            break;
         case "NCP":
         case "Hypixel D":
            offsets = new double[]{0.06249, 0.0};
            break;
         default:
            offsets = new double[]{height, 0.0};
      }

      double fallen = 0.0;
      double last = 0.0;

      while (fallen < height) {
         for (double offset : offsets) {
            RemixMove.sendOffset(offset, false);
            if (last > offset) {
               fallen += last - offset;
            }

            last = offset;
         }
      }

      if (mode.equals("Hypixel MP")) {
         RemixMove.sendOffset(RemixMove.jumpMotion(), false);
         RemixMove.sendOffset(0.1040803780930446, false);
      }

      if (!mode.equals("Hypixel D")) {
         RemixMove.sendOffset(0.0, true);
      }
   }
}
