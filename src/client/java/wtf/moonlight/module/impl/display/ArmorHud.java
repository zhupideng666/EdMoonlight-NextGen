package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;

/** 盔甲耐久（原 Interface → Elements → Armor HUD），由 ArmorStatusWidget 绘制。 */
@ModuleInfo(
   name = "Armor HUD",
   category = Categor.Display
)
public class ArmorHud extends Module {
   /** 样式：Default = 内置；Lua 脚本可以加样式（hud.style("armor", ...)）。 */
   public final wtf.moonlight.module.values.impl.ListValue style = new wtf.moonlight.module.values.impl.ListValue("Style", new String[]{"Default"}, "Default", this);

   public ArmorHud() {
      this.setEnabled(true);
   }
}
