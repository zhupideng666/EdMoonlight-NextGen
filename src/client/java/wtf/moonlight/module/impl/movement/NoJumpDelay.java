// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;



import com.cubk.EventTarget;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;

@ModuleInfo(
   name = "NoJumpDelay",
   category = Categor.Movement
)
public class NoJumpDelay extends Module {
   @EventTarget
   public void onUpdate(UpdateEvent event) {
      mc.player.noJumpDelay = 0;
   }
}
