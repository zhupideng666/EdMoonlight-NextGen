package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** 附近玩家雷达（原 Interface → Elements → PlayerList），由 PlayerListWidget 绘制。 */
@ModuleInfo(
   name = "PlayerList",
   category = Categor.Display
)
public class PlayerListHud extends Module {
   // 最多显示行数（超出部分在聊天栏里悬停滚轮滚动）
   /** 样式：Default = 雷达卡片；Lua 脚本可以加样式（hud.style("playerlist", ...)）。 */
   public final ListValue style = new ListValue("Style", new String[]{"Default"}, "Default", this);
   public final SliderValue rows = new SliderValue("Rows", 8.0F, 3.0F, 20.0F, 1.0F, this);
   public final ListValue sort = new ListValue("Sort", new String[]{"Distance", "Name"}, "Distance", this);
   public final BoolValue avatars = new BoolValue("Avatars", true, this);
   public final BoolValue animations = new BoolValue("Animations", true, this);

   public PlayerListHud() {
      this.setEnabled(true);
   }
}
