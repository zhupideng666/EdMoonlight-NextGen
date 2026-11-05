package wtf.moonlight.module.impl.combat;

import net.minecraft.world.entity.LivingEntity;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.MoveMathEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.MovementUtil;

@ModuleInfo(
   name = "Critical",
   category = Categor.Combat
)
public class Critical extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Jump", "AutoFreeze", "AutoSpeed", "Grim"}, "Jump", this);
   private final BoolValue predictReceive = new BoolValue("Predict Receive", false, this, () -> this.mode.is("Grim"));
   private final SliderValue stuckTick = new SliderValue("Stuck Tick", 2.0F, 0.0F, 10.0F, this, () -> this.mode.is("Grim"));
   private boolean attacking;
   public static boolean isAttacking;
   private boolean skipTick;
   public boolean stuckEnabled;
   public static boolean stuckWorking = false;
   private static java.lang.reflect.Field positionReminder;

   private static int positionUpdateTicks() {
      try {
         if (positionReminder == null) {
            positionReminder = net.minecraft.client.player.LocalPlayer.class.getDeclaredField("positionReminder");
            positionReminder.setAccessible(true);
         }

         return positionReminder.getInt(mc.player);
      } catch (ReflectiveOperationException e) {
         return 0;
      }
   }

   @Override
   public void onEnable() {
      this.stuckEnabled = false;
      isAttacking = false;
      this.skipTick = false;
   }

   @Override
   public void onDisable() {
      isAttacking = false;
      stuckWorking = false;
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (mc.player.onGround() && event.getTargetEntity() instanceof LivingEntity entity) {
         if (entity.hurtTime == 9) {
            mc.player.crit(entity);
         }

         this.attacking = true;
      }

      isAttacking = true;
   }

   @EventTarget
   public void onMoveMath(MoveMathEvent event) {
      if (this.mode.is("Grim") && isAttacking && !this.skipTick && !this.isEnabled(AutoGapple.class)) {
         if (positionUpdateTicks() < this.stuckTick.getValue() && mc.player.getDeltaMovement().y < 0.0 && !mc.player.onGround() && mc.player.hurtTime < 9) {
            isAttacking = false;
            stuckWorking = true;
            mc.player.setSprinting(false);
            event.setCancelled(true);
         }
      } else {
         stuckWorking = false;
         this.skipTick = false;
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      String var2 = this.mode.getValue();
      switch (var2) {
         case "AutoFreeze":
            if (this.getModule(KillAura.class).target != null && mc.player.onGround()) {
               mc.player.jumpFromGround();
            }

            if (mc.player.fallDistance > 0.0F) {
               this.getModule(Stuck.class).setEnabled(true);
               this.stuckEnabled = true;
            }

            if (this.getModule(KillAura.class).target == null && this.stuckEnabled) {
               this.getModule(Stuck.class).setEnabled(false);
               this.stuckEnabled = false;
            }
            break;
         case "AutoSpeed":
            if (this.getModule(KillAura.class).target != null) {
               if (this.isDisabled(Speed.class)) {
                  this.getModule(Speed.class).setEnabled(true);
               } else if (!MovementUtil.isMoving() && mc.player.onGround()) {
                  mc.player.jumpFromGround();
               }
            } else if (this.isEnabled(Speed.class)) {
               this.getModule(Speed.class).setEnabled(false);
            }
      }
   }

   @EventTarget
   public void onVelocity(VelocityEvent event) {
      this.skipTick = true;
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (this.mode.is("Jump") && this.attacking && mc.player.onGround()) {
         mc.player.jumpFromGround();
         this.attacking = false;
      }
   }
}
