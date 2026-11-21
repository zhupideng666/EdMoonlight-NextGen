package wtf.moonlight.module.impl.movement;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.player.RemixMove;

/**
 * Remix 1.6.3 HighJump（移植 Cubecraft 与 MCC 模式）。
 * Cubecraft：开启时原地发非落地包累计自伤，下一 tick 把 Y 速度设为 Jump Height，开启期间 timer 0.8。
 * MCC：掉到 Y≤0 时向上 9 格速度弹回。
 */
@ModuleInfo(
   name = "HighJump",
   category = Categor.Movement
)
public class HighJump extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Cubecraft", "MCC", "Vulcan 2.7.5"}, "Cubecraft", this);
   private final SliderValue jumpHeight = new SliderValue("Jump Height", 3.7F, 0.0F, 9.0F, 0.1F, this, () -> this.mode.is("Cubecraft"));
   // LiquidBounce (CCBlueX) HighJump Vulcan（Vulcan 2.7.5）：起跳 Y 速度 = Motion，100 tick 后 Y 速度清零；
   // Glide 开着时之后下落按 -0.155（偶数 tick）/ -0.1 缓降直到落地。LB 注明仍会少量标记。
   private final SliderValue vulcanMotion = new SliderValue("Motion", 0.8F, 0.2F, 10.0F, 0.1F, this, () -> this.mode.is("Vulcan 2.7.5"));
   private final BoolValue vulcanGlide = new BoolValue("Glide", false, this, () -> this.mode.is("Vulcan 2.7.5"));
   private int vulcanTicks = -1;
   private boolean shouldGlide;
   private boolean pendingBoost;

   @Override
   public void onEnable() {
      this.pendingBoost = false;
      this.vulcanTicks = -1;
      this.shouldGlide = false;
      if (mc.player == null || !this.mode.is("Cubecraft")) {
         return;
      }

      float fallen = 0.0F;
      float height = (float)RemixMove.fallDamageHeight();

      while (fallen < height) {
         RemixMove.sendOffset(0.0, false);
         fallen += 0.06F;
      }

      RemixMove.sendOffset(0.0, true);
      this.pendingBoost = true;
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      switch (this.mode.getValue()) {
         case "Vulcan 2.7.5":
            if (this.vulcanTicks >= 0 && ++this.vulcanTicks >= 100) {
               this.vulcanTicks = -1;
               RemixMove.setMotionY(0.0);
               this.shouldGlide = true;
            }

            if (this.vulcanGlide.get() && this.shouldGlide) {
               if (mc.player.onGround()) {
                  this.shouldGlide = false;
               } else if (mc.player.fallDistance > 0) {
                  if (mc.player.tickCount % 2 == 0) {
                     RemixMove.setMotionY(-0.155);
                  }
               } else {
                  RemixMove.setMotionY(-0.1);
               }
            }
            break;
         case "MCC":
            if (mc.player.getY() <= 0.0) {
               RemixMove.setMotionY(9.0);
            }
            break;
         case "Cubecraft":
            if (this.pendingBoost) {
               RemixMove.setMotionY(this.jumpHeight.getValue());
               this.pendingBoost = false;
            }

            GameTimer.setSpeed(0.8F);
      }
   }

   @EventTarget
   public void onJump(wtf.moonlight.events.player.JumpEvent event) {
      if (this.mode.is("Vulcan 2.7.5")) {
         event.setMotionY(this.vulcanMotion.getValue());
         this.vulcanTicks = 0;
         this.shouldGlide = false;
      }
   }
}
