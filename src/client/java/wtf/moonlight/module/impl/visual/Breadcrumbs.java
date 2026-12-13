package wtf.moonlight.module.impl.visual;

import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayDeque;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.classic.ClassicTrail;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "Breadcrumbs",
   category = Categor.Visual
)
public final class Breadcrumbs extends Module {
   private final ArrayDeque<Vec3> path = new ArrayDeque<>();
  // Default = 原有面包屑；其余Classic Trail
   private final ListValue mode = new ListValue("Mode", new String[]{"Default", "Line (Classic)", "Prime (Classic)"}, "Default", this);
   private final BoolValue timeoutBool = new BoolValue("Timeout", true, this, () -> this.mode.is("Default"));
   private final SliderValue timeout = new SliderValue("Time", 15.0F, 1.0F, 150.0F, 0.1F, this, () -> this.mode.is("Default"));
  // Classic Trail 设置
   private final SliderValue particleAmount = new SliderValue("Particle Amount", 15.0F, 1.0F, 500.0F, 1.0F, this, this::isClassic);
   private final BoolValue seeThroughWalls = new BoolValue("Walls", true, this, () -> this.mode.is("Prime (Classic)"));
   private final ListValue colorMode = new ListValue("Color Mode", new String[]{"Sync", "Custom"}, "Sync", this, this::isClassic);
   private final ColorValue color = new ColorValue("Color", Color.WHITE, this, () -> this.isClassic() && this.colorMode.is("Custom"));
   private final ClassicTrail classic = new ClassicTrail();

   private boolean isClassic() {
      return ModeNames.hasTag(this.mode.getValue(), ModeNames.TAG_CLASSIC);
   }

   @Override
   public void onEnable() {
      this.path.clear();
      this.classic.clear();
   }

   @Override
   public void onDisable() {
      this.classic.clear();
   }

   @EventTarget
   public void onPreMotion(MotionEvent e) {
      if (e.isPre()) {
         if (this.isClassic()) {
            this.classic.onPreMotion(this.particleAmount.getValue().intValue());
            return;
         }

         if (mc.player.xOld != mc.player.getX() || mc.player.yOld != mc.player.getY() || mc.player.zOld != mc.player.getZ()
            )
          {
            this.path.add(new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
         }

         if (this.timeoutBool.get()) {
            while (this.path.size() > this.timeout.getValue().intValue()) {
               this.path.removeFirst();
            }
         }
      }
   }

   @EventTarget
   public void onRender3DEvent(Render3DEvent e) {
      if (this.isClassic()) {
  // Sync = HUD.mainColor 单色（Pair.of(c) 两端同色）
         Color c = this.colorMode.is("Custom") ? this.color.getValue() : new Color(this.getModule(Interface.class).color(0));
         this.classic.render(this.mode.getValue(), this.seeThroughWalls.get(), c, c);
         return;
      }

      RenderUtil.renderBreadCrumbs(this.path);
   }
}
