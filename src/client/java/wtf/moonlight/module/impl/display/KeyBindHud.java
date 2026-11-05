package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;

/** 绑定按键列表（原 Interface → Elements → Key Bind），由 KeyBindWidget 绘制。 */
@ModuleInfo(
   name = "Key Bind",
   category = Categor.Display
)
public class KeyBindHud extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Type 1"}, "Type 1", this);
}
