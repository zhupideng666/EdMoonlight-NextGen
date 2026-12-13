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
  // Scaffold（Edge 底版）自己不按疾跑键，靠这里按；以前跳过 Scaffold 是因为旧 Scaffold 的 Sprint addon 自己按。
  // 打开过界面后原版会松开所有按键，不每 tick 按回去搭路就一直不疾跑
  // Scaffold Sprint Mode = Vulcan：搭路时不疾跑
      if (this.getModule(Scaffold.class).blocksSprint()) {
         Keys.setState(Keys.code(mc.options.keySprint), false);
         return;
      }

      Keys.setState(Keys.code(mc.options.keySprint), true);
      boolean scaffold = this.isEnabled(Scaffold.class);
      if (this.omni.get()) {
  // 搭路时背对前进方向，Omni 会一直疾跑后退（Grim 只允许疾跑时前进）
         mc.player.edPlayer().omniSprint = !scaffold && MovementUtil.isMoving();
      }

      if (this.silent.get()) {
         mc.player.wasSprinting = false;
      }

      if (this.rotate.get() && !scaffold) {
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
