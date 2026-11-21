package wtf.moonlight.module.impl.display;

import com.cubk.EventTarget;
import java.util.Arrays;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.island.impl.IslandRenderer;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** 灵动岛（原 Interface → Elements → Island）。 */
@ModuleInfo(
   name = "Island",
   category = Categor.Display
)
public class IslandHud extends Module {
   public final ListValue style = new ListValue("Style", new String[]{"Black", "Theme"}, "Black", this);
   public final BoolValue bounce = new BoolValue("Bounce", true, this);
   public final MultiBoolValue addons = new MultiBoolValue(
      "Addons",
      Arrays.asList(new BoolValue("Module Toggles", true), new BoolValue("Tab List", true), new BoolValue("Tab Name Colors", false)),
      this
   );
   public final SliderValue offset = new SliderValue("Offset", 6.0F, 0.0F, 60.0F, 1.0F, this);

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("island") && !IslandRenderer.INSTANCE.inDropdown()) {
         return;
      }

      IslandRenderer.INSTANCE.render(new ScaledResolution(mc), true, event.getShaderType() == Shader2DEvent.ShaderType.BLUR);
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      // JS 脚本样式（hud.style("island", ...)）；ClickGUI 打开时岛要显示设置卡片，照常用内置画法
      if (!IslandRenderer.INSTANCE.inDropdown() && wtf.moonlight.script.HudStyles.draw("island", IslandRenderer.INSTANCE::scriptContext)) {
         return;
      }

      IslandRenderer.INSTANCE.render(event.scaledResolution(), false);
   }
}
