// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;



import com.cubk.EventTarget;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.player.MovementUtil;

@ModuleInfo(
   name = "Strafe",
   category = Categor.Movement
)
public class Strafe extends Module {
   public final BoolValue ground = new BoolValue("Ground", true, this);
   public final BoolValue air = new BoolValue("Air", true, this);

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player.onGround() && this.ground.get()) {
         MovementUtil.strafe();
      }

      if (!mc.player.onGround() && this.air.get()) {
         MovementUtil.strafe();
      }
   }
}
