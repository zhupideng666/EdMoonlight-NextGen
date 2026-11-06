package wtf.moonlight.module.impl.display;



import java.awt.Color;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "Scoreboard",
   category = Categor.Display
)
public class ScoreboardMod extends Module {
   /** 样式：Default = 原版记分板；Lua 脚本可以加样式（hud.style("scoreboard", ...)）。 */
   public final wtf.moonlight.module.values.impl.ListValue style = new wtf.moonlight.module.values.impl.ListValue("Style", new String[]{"Default"}, "Default", this);

   public final BoolValue redNumbers = new BoolValue("Red Numbers", false, this);
   public final BoolValue textShadow = new BoolValue("Text Shadow", true, this);
   public final SliderValue yOffset = new SliderValue("Y Offset", 0.0F, 1.0F, 250.0F, 5.0F, this);
   public final BoolValue background = new BoolValue("Background", true, this);
   public final ColorValue backgroundColor = new ColorValue("Background Color", new Color(0, 0, 0, 75), this, () -> this.background.get());
   public final BoolValue hideTitle = new BoolValue("Hide Title", false, this);

   public ScoreboardMod() {
      this.setEnabled(true);
   }
}
