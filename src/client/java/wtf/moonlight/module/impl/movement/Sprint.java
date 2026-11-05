// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.input.Keys;

import net.minecraft.client.KeyMapping;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "Sprint",
   category = Categor.Movement
)
public class Sprint extends Module {
   private final BoolValue omni = new BoolValue("Omni", false, this);
   private final BoolValue silent = new BoolValue("Silent", false, this);
   private final BoolValue rotate = new BoolValue("Rotate", false, this);
   private final BoolValue onlyOnGround = new BoolValue("Only On Ground", true, this, this.rotate::get);

   public Sprint() {
      this.setEnabled(true);
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (!this.isEnabled(Scaffold.class)) {
         Keys.setState(Keys.code(mc.options.keySprint), true);
      }

      if (this.omni.get()) {
         mc.player.edPlayer().omniSprint = MovementUtil.isMoving();
      }

      if (this.silent.get()) {
         mc.player.wasSprinting = false;
      }

      if (this.rotate.get()) {
         if (this.onlyOnGround.get() && !mc.player.onGround()) {
            return;
         }

         float[] finalRotation = new float[]{MovementUtil.getRawDirection(), mc.player.xRot};
         RotationUtil.setRotation(finalRotation, MovementCorrection.SILENT);
      }
   }

   @Override
   public void onDisable() {
      Keys.setState(Keys.code(mc.options.keySprint), false);
      mc.player.edPlayer().omniSprint = false;
   }
}
