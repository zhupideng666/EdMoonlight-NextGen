package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import wtf.moonlight.events.misc.MouseOverEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "Reach",
   category = Categor.Combat
)
public final class Reach extends Module {
   public final SliderValue range = new SliderValue("Range", 3.0F, 3.0F, 6.0F, 0.1F, this);

   /** Extends vanilla entity picking for manual attacks and the crosshair. */
   @EventTarget
   public void onMouseOver(MouseOverEvent event) {
      if (mc.player != null && mc.level != null) {
         event.setRange(Math.max(event.getRange(), this.range.getValue()));
      }
   }
}
