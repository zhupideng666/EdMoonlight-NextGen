package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;

/** 背包物品面板，由 InventoryWidget 绘制。 */
@ModuleInfo(
   name = "Inventory HUD",
   category = Categor.Display
)
public class InventoryHud extends Module {
  /** Default = EdMoonlight 卡片；Jello = Sigma 5 InventoryHUD（护甲 + 副手一行、3×9 背包、模糊暗卡）。 */
   public final ListValue mode = new ListValue("Mode", new String[]{"Default", "Jello"}, "Default", this);
   public final BoolValue jelloBlur = new BoolValue("Jello Blur", true, this, () -> this.mode.is("Jello"));
   public final BoolValue jelloArmor = new BoolValue("Armor", true, this, () -> this.mode.is("Jello"));
   public final BoolValue jelloOffhand = new BoolValue("Offhand", true, this, () -> this.mode.is("Jello"));
  /** 在背包三行下面再画一行快捷栏，当前手持格用主题色描边。 */
   public final BoolValue hotbar = new BoolValue("Hotbar", false, this, () -> this.mode.is("Default"));
  /** 物品移动/交换的飞行动画、出现/消失/数量变化动画、选中框滑动。 */
   public final BoolValue animations = new BoolValue("Animations", true, this, () -> this.mode.is("Default"));
  /** 格子里的物品数量或种类变化时，格子短暂亮一下主题色。 */
   public final BoolValue flash = new BoolValue("Change Flash", true, this, () -> this.mode.is("Default"));
  /** 有耐久且已损耗的物品在格子底部画耐久条。 */
   public final BoolValue durability = new BoolValue("Durability", true, this);
}
