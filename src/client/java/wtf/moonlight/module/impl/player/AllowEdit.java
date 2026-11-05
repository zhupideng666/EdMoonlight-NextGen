package wtf.moonlight.module.impl.player;



import com.cubk.EventTarget;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;

@ModuleInfo(
   name = "AllowEdit",
   category = Categor.Player
)
public class AllowEdit extends Module {
   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player != null) {
         mc.player.getAbilities().mayBuild = true;
      }
   }
}
