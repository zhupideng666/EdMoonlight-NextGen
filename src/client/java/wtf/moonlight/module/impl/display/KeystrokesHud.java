package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;

/** 普通按键显示（WASD / LMB RMB + CPS / 空格），由 KeystrokesWidget 绘制。 */
@ModuleInfo(
   name = "Keystrokes",
   category = Categor.Display
)
public class KeystrokesHud extends Module {
   public final BoolValue mouse = new BoolValue("Mouse", true, this);
   public final BoolValue cps = new BoolValue("CPS", true, this, this.mouse::get);
   public final BoolValue space = new BoolValue("Space", true, this);
}
