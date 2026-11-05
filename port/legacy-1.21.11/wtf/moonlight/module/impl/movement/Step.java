// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;

import com.cubk.EventTarget;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.player.PostStepEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "Step",
   category = Categor.Movement
)
public class Step extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"NCP"}, "NCP", this);
   public final SliderValue timer = new SliderValue("Timer", 1.0F, 0.05F, 1.0F, 0.05F, this);
   public final SliderValue delay = new SliderValue("Delay", 1000.0F, 0.0F, 2500.0F, 100.0F, this);
   private final double[] MOTION = new double[]{0.42, 0.75, 1.0};
   private long lastStep = 0L;
   private boolean stepped = false;

   @Override
   public void onDisable() {
      mc.player.setStepHeight(0.6F);
      GameTimer.setSpeed(1.0F);
      this.lastStep = 0L;
   }

   @EventTarget
   public void onPostStep(PostStepEvent event) {
      if (this.mode.getValue().equals("NCP")
         && event.getHeight() == 1.0F
         && mc.player.onGround()
         && !PlayerUtil.inLiquid()
         && !this.isEnabled(Speed.class)
         && !this.isEnabled(Scaffold.class)
         && !mc.options.keyJump.isDown()) {
         Block block = PlayerUtil.getBlock(mc.player.getX(), mc.player.getY(), mc.player.getZ());
         if (block instanceof StairBlock || block instanceof SlabBlock) {
            return;
         }

         this.lastStep = System.currentTimeMillis() + 300L;
         GameTimer.setSpeed(this.timer.getValue());

         for (double motion : this.MOTION) {
            GameTimer.setSpeed(this.timer.getValue());
            this.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(mc.player.getX(), mc.player.getY() + motion, mc.player.getZ(), false, mc.player.horizontalCollision));
         }
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (this.mode.getValue().equals("NCP")
         && mc.player.onGround()
         && !PlayerUtil.inLiquid()
         && this.isEnabled(Speed.class)
         && mc.player.horizontalCollision) {
         mc.player.jumpFromGround();
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (this.stepped) {
         GameTimer.setSpeed(1.0F);
         mc.player.setStepHeight(0.6F);
         this.stepped = false;
      }

      if (System.currentTimeMillis() > this.lastStep && !this.isEnabled(Speed.class) && !this.isEnabled(Scaffold.class)) {
         mc.player.setStepHeight(1.0F);
         this.lastStep = 0L;
         this.stepped = true;
      }
   }
}
