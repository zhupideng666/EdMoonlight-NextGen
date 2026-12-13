package wtf.moonlight.module.impl.movement;

import net.minecraft.world.phys.AABB;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.ProgressBarRenderer;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw3D;

@ModuleInfo(
   name = "Blink",
   category = Categor.Misc
)
public class Blink extends Module {
   private final BoolValue showPrevPos = new BoolValue("Show Prev Pos", true, this);
   private final BoolValue showTraces = new BoolValue("Show Traces", true, this);
   private final SliderValue limitAmount = new SliderValue("Limit Amount", 2000.0F, 0.0F, 10000.0F, 100.0F, this);
   private final BoolValue clientSide = new BoolValue("Client Side", true, this);
   private final MultiBoolValue clientTypes = new MultiBoolValue("Client Types", Arrays.asList(new BoolValue("Allow Chat", true)), this, this.clientSide::get);
   private final BoolValue serverSide = new BoolValue("Server Side", false, this);
   private final MultiBoolValue serverTypes = new MultiBoolValue(
      "Server Types",
      Arrays.asList(new BoolValue("Receive Player Motion", true), new BoolValue("Server Entity", false), new BoolValue("Server World", false)),
      this,
      this.serverSide::get
   );
   private final BoolValue antiAim = new BoolValue("Anti Aim", false, this);
   private final SliderValue entityDistance = new SliderValue("Entity Distance", 6.0F, 3.0F, 10.0F, 0.1F, this, this.antiAim::get);
   private long packetTime;
   private final ProgressBarRenderer progressBar = new ProgressBarRenderer(20);

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.getModule(Blink.class).setEnabled(false);
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPost()) {
         PingSpoofComponent.spoof(
            Math.round(this.limitAmount.getValue() == 0.0F ? 1.0E9F : this.limitAmount.getValue()),
            this.clientSide.get(),
            this.serverSide.get(),
            this.clientTypes.isEnabled("Allow Chat"),
            this.serverTypes.isEnabled("Receive Player Motion"),
            this.serverTypes.isEnabled("Receive Player Motion"),
            this.serverTypes.isEnabled("Server Entity"),
            this.serverTypes.isEnabled("Server Entity"),
            this.serverTypes.isEnabled("Server World")
         );
         if (PingSpoofComponent.packets.peek() != null) {
            this.packetTime = System.currentTimeMillis() - PingSpoofComponent.packets.peek().getMillis();
         }

         if (this.antiAim.get()) {
            PingSpoofComponent.distanceToBlink(this.entityDistance.getValue().floatValue());
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      Double[] first;
      try {
         first = PingSpoofComponent.positions.isEmpty() ? null : PingSpoofComponent.positions.get(0);
      } catch (RuntimeException ignored) {
  // 网络线程同时在改列表
         first = null;
      }

  // 队列为空时原先每帧抛 IndexOutOfBounds
      if (this.showPrevPos.get() && first != null) {
  // 世界坐标（1.8 是减去相机位置的渲染坐标）
         AABB box = mc.player.getBoundingBox().inflate(0.1, 0.1, 0.1);
         AABB axis = box.move(first[0] - mc.player.getX(), first[1] - mc.player.getY(), first[2] - mc.player.getZ());
         RenderUtil.drawAxisAlignedBB(axis, true, new Color(255, 255, 255, 150).getRGB());
      }

      if (this.showTraces.get()) {
         ArrayList<Double[]> positions = PingSpoofComponent.positions;
         if (positions.size() < 2) {
            return;
         }

         int color = new Color(255, 255, 255, 204).getRGB();
         Double[] prev = null;
         for (Double[] pos : positions) {
            if (prev != null) {
               Draw3D.line(prev[0], prev[1], prev[2], pos[0], pos[1], pos[2], 5.0F, color);
            }
            prev = pos;
         }
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      float limit = this.limitAmount.getValue();
      float progress = limit <= 0.0F ? 0.0F : (float)this.packetTime / limit;
      this.progressBar.submit("Blink", progress, null, true);
   }

   @Override
   public void onDisable() {
      PingSpoofComponent.dispatch();
   }
}
