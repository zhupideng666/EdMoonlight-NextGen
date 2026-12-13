package wtf.moonlight.module.impl.combat;

import java.lang.reflect.Field;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.LivingEntity;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.player.MovementUtil;

@ModuleInfo(
   name = "MoreKB",
   category = Categor.Combat
)
public class MoreKB extends Module {
   private static final Field SPRINT_TRIGGER_TIME;
   private final ListValue mode = new ListValue("Mode", new String[]{"Legit Fast", "Packet", "Grim"}, "Legit Fast", this);
   private final BoolValue onlyGround = new BoolValue("Only Ground", true, this);
   public int ticks;
   private LivingEntity target = null;

   static {
      try {
         SPRINT_TRIGGER_TIME = LocalPlayer.class.getDeclaredField("sprintTriggerTime");
         SPRINT_TRIGGER_TIME.setAccessible(true);
      } catch (NoSuchFieldException e) {
         throw new ExceptionInInitializerError(e);
      }
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (event.getTargetEntity() != null && event.getTargetEntity() instanceof LivingEntity t) {
         this.target = t;
         this.ticks = 2;
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      if (this.target != null && MovementUtil.isMoving()) {
         if (!this.onlyGround.get() || mc.player.onGround()) {
            String var2 = this.mode.getValue();
            switch (var2) {
               case "Legit Fast":
                  try {
                     SPRINT_TRIGGER_TIME.setInt(mc.player, 0);
                  } catch (IllegalAccessException e) {
                     throw new RuntimeException(e);
                  }
                  break;
               case "Packet":
                  this.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
                  this.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
                  break;
               case "Grim":
                  if (mc.player.wasSprinting && !Critical.stuckWorking && !this.getModule(AutoGapple.class).burstsMovePackets()) {
                     this.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
                     this.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
                  }
            }
         }

         this.target = null;
      }
   }
}
