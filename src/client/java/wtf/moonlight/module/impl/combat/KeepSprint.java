package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.KeepSprintEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;

@ModuleInfo(
   name = "KeepSprint",
   category = Categor.Combat
)
public class KeepSprint extends Module {
   @EventTarget
   public void onKeepSprint(KeepSprintEvent event) {
      event.setCancelled(true);
   }
}
