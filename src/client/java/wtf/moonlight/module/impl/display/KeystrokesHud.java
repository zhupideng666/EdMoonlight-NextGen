package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;

/** 普通按键显示（WASD / LMB RMB + CPS / 空格），由 KeystrokesWidget 绘制。 */
@ModuleInfo(
   name = "Keystrokes",
   category = Categor.Display
)
public class KeystrokesHud extends Module {
  /** Default = 黑块白字；Jello = Sigma 5 KeyStrokes（WASD + L / R，松开时圆形波纹）。 */
   public final ListValue mode = new ListValue("Mode", new String[]{"Default", "Jello"}, "Default", this);
   public final BoolValue mouse = new BoolValue("Mouse", true, this, () -> this.mode.is("Default"));
   public final BoolValue cps = new BoolValue("CPS", true, this, () -> this.mode.is("Default") && this.mouse.get());
   public final BoolValue space = new BoolValue("Space", true, this, () -> this.mode.is("Default"));
   public final BoolValue jelloBlur = new BoolValue("Jello Blur", true, this, () -> this.mode.is("Jello"));
}
