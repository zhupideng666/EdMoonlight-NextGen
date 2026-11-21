package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;

/** 绑定按键列表（原 Interface → Elements → Key Bind），由 KeyBindWidget 绘制。 */
@ModuleInfo(
   name = "Key Bind",
   category = Categor.Display
)
public class KeyBindHud extends Module {
   // 旧配置里的 "Type 1" 不在列表中，会自动落到默认的 Modern
   public final ListValue mode = new ListValue("Mode", new String[]{"Modern", "Classic"}, "Modern", this);
   public final BoolValue showDisabled = new BoolValue("Show Disabled", false, this, () -> this.mode.is("Modern"));
   public final BoolValue enabledFirst = new BoolValue("Enabled First", true, this, () -> this.mode.is("Modern") && this.showDisabled.get());
   public final BoolValue animations = new BoolValue("Animations", true, this, () -> this.mode.is("Modern"));
}
