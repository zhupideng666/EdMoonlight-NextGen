package wtf.moonlight.module.impl.player;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.HitResult;

import com.cubk.EventTarget;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.player.BlockUtil;

@ModuleInfo(
   name = "AutoPlace",
   category = Categor.Player
)
public class AutoPlace extends Module {
   private final BoolValue placeUnderWhileOffground = new BoolValue("Place under while ground", false, this);

   @Override
   public void onDisable() {
      mc.options.keyUse.setDown(Mouse.isButtonDown(1));
   }

   @EventTarget
   public void onRender(Render2DEvent event) {
      if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) {
         Direction facing = mc.hitResult.getDirection();
         boolean canPlaceOffGround = this.placeUnderWhileOffground.get()
            && !mc.player.onGround()
            && BlockUtil.isAirOrLiquid(BlockPos.containing(mc.player.getX(), mc.player.getY() - 1.0, mc.player.getZ()));
         if ((facing == Direction.UP || facing == Direction.DOWN) && !canPlaceOffGround) {
            mc.options.keyUse.setDown(Mouse.isButtonDown(1));
         } else {
            mc.options.keyUse.setDown(true);
            mc.rightClickDelay = 0;
         }
      }
   }
}
