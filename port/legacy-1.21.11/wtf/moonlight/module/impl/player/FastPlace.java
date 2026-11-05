package wtf.moonlight.module.impl.player;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.world.item.BlockItem;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "FastPlace",
   category = Categor.Player
)
public class FastPlace extends Module {
   public final SliderValue speed = new SliderValue("Speed", 1.0F, 0.0F, 4.0F, this);

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (PlayerUtil.nullCheck()) {
         if (mc.player.getMainHandItem() != null) {
            if (InventoryUtil.isBlock(mc.player.getMainHandItem())) {
               mc.rightClickDelay = this.speed.getValue().intValue();
            }
         }
      }
   }
}
