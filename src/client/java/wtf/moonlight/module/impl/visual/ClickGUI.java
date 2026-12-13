package wtf.moonlight.module.impl.visual;



import java.awt.Color;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * 打开 EdMoonlight 的 ClickGUI（Modules / HUD Editor / Config / Music）。
 * Mode 选择模块页布局：Modern = 三栏，Dropdown = 1.8.9 的浮动分类面板；其余页面共用。
 * 字段名保留 dropdown 前缀，旧配置照常读取。
 */
@ModuleInfo(
   name = "ClickGUI",
   category = Categor.Visual,
   key = 54
)
public class ClickGUI extends Module {
  /** Jello 深色色板；HUD 的 Jello 模式也跟这个开关。 */
   public final BoolValue jelloDark = new BoolValue("Dark Mode", false, this);
  /** Sigma 5 的 Tab 列表：背后模糊、底色 90 alpha、打开时 0.94 → 1 缩放（Sigma GuiManager 的 HQ Ingame Blur）。 */
   public final BoolValue jelloTab = new BoolValue("Jello Tab List", false, this);
   public final ColorValue color = new ColorValue("Color", new Color(150, 160, 255), this);
   /** 模块页布局：Modern = 三栏（分类 / 列表 / 设置），Dropdown = 1.8.9 的浮动分类面板，Jello = Sigma 5 的 Jello ClickGUI（独立界面）。 */
   public final ListValue dropdownMode = new ListValue("Mode", new String[]{"Modern", "Dropdown", "Jello"}, "Modern", this);
  // 缩放与 MC 的 GUI 缩放解耦（1.0 = GUI 缩放 2 时的大小），窗口放不下时自动缩小
   public final SliderValue dropdownScale = new SliderValue("Scale", 1.0F, 0.6F, 1.6F, 0.05F, this);
   public final BoolValue dropdownFit = new BoolValue("Fit Screen", true, this);
   public final SliderValue dropdownAlpha = new SliderValue("Panel Alpha", 235.0F, 120.0F, 255.0F, 1.0F, this);
   public final BoolValue dropdownAnimations = new BoolValue("Animations", true, this);
   public final BoolValue dropdownBackdrop = new BoolValue("Backdrop", true, this);
   public final BoolValue dropdownGlow = new BoolValue("Moon Glow", true, this);
   public final BoolValue dropdownGroups = new BoolValue("Group Settings", true, this);
  /** ESP 预览里的玩家：false = 站定（默认），true = 原地走路（摆腿摆臂、披风扬起）。预览卡右上角也能切换。 */
   public final BoolValue dropdownPreviewMotion = new BoolValue("Preview Motion", false, this);
   public final BoolValue dropdownCount = new BoolValue("Enabled Count", true, this);
   public final BoolValue dropdownSearch = new BoolValue("Search Bar", true, this);

   public ClickGUI() {
  // Lunar 的模组菜单也用右 Shift：Lunar 下默认改成 Insert（配置里保存的按键仍会覆盖这里）
      if (wtf.moonlight.util.LunarCompat.isLunar() && this.getKeyBind() == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT) {
         this.setKeyBind(org.lwjgl.glfw.GLFW.GLFW_KEY_INSERT);
      }
   }

   @Override
   public void onEnable() {
      mc.gui.setScreen(this.dropdownMode.is("Jello") ? wtf.moonlight.gui.click.jello.JelloGUI.get() : INSTANCE.getDropdownGUI());
      this.toggle();
      super.onEnable();
   }
}
