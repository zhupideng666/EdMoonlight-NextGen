package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * AutoGapple / BackTrack / Timer / Blink 的进度条，由 ProgressBarWidget 绘制；关掉就不显示。
 * 样式照原版还原：Southside（AutoGapple 条、BalancedTimer 滑出框）和 Xylitol（CivBreak 条、Scaffold 计数框）。
 * 原版是固定尺寸，所以 Width 只给 EdMoonlight；原版没有进度色的样式（两个文字框）不显示 Color。
 */
@ModuleInfo(
   name = "Progress Bar",
   category = Categor.Display
)
public class ProgressBarHud extends Module {
   public final ListValue style = new ListValue("Style", new String[]{"EdMoonlight", "Southside", "Southside Flat", "Xylitol", "Xylitol Counter"}, "EdMoonlight", this);
   public final SliderValue width = new SliderValue("Width", 120.0F, 60.0F, 240.0F, 5.0F, this, () -> this.style.is("EdMoonlight"));
   public final ListValue value = new ListValue("Value", new String[]{"Auto", "Percent", "Decimal", "None"}, "Auto", this);
   // Original = 样式原版的配色（Southside 紫→青 colorSwitch、Xylitol HUD.color 明暗呼吸）；EdMoonlight 的原版就是主题渐变
   public final ListValue color = new ListValue(
      "Fill Color", new String[]{"Original", "Theme", "Static", "Health"}, "Original", this, () -> !this.style.is("Southside Flat") && !this.style.is("Xylitol Counter")
   );
   // Xylitol 条原版没有任何底板
   public final BoolValue background = new BoolValue("Background", true, this, () -> !this.style.is("Xylitol"));

   public ProgressBarHud() {
      this.setEnabled(true);
   }
}
