package wtf.moonlight.module.impl.display;

import java.awt.Color;
import java.util.Optional;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.TeamColor;

/**
 * 侧边栏记分板。原版的 extractScoreboardSidebar 被取消，由 ScoreboardWidget 绘制（可在 HUD 编辑器里拖动、缩放）；
 * 模块关闭 = 不显示记分板（与 1.8 一致，HUD 编辑器里的 Hide 也是关模块）。
 */
@ModuleInfo(
   name = "Scoreboard",
   category = Categor.Display
)
public class ScoreboardMod extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
  /** 样式：Default = 原版版式；Modern = 与 Key Bind / Potion 同款卡片；JS 脚本可以加样式（hud.style("scoreboard", ...)）。 */
   public final ListValue style = new ListValue("Style", new String[]{"Default", "Modern", "Jello"}, "Default", this);
  /** Jello（Sigma 5 Scoreboard）：原版版式 + 背后模糊。 */
   public final BoolValue jelloBlur = new BoolValue("Jello Blur", true, this, () -> this.style.is("Jello"));
   public final BoolValue background = new BoolValue("Background", true, this);
   public final ColorValue backgroundColor = new ColorValue(
      "Background Color", new Color(0, 0, 0, 75), this, () -> this.background.get() && this.style.is("Default")
   );
   public final SliderValue cornerRadius = new SliderValue(
      "Corner Radius", 0.0F, 0.0F, 10.0F, 0.5F, this, () -> this.background.get() && this.style.is("Default")
   );
   public final BoolValue accentBar = new BoolValue("Accent Bar", false, this, () -> this.style.is("Default"));

  // ---- Elements ----
   private final LabelValue groupElements = this.group("Elements");
   public final BoolValue hideTitle = new BoolValue("Hide Title", false, this);
   public final ListValue titleAlign = new ListValue("Title Align", new String[]{"Center", "Left", "Right"}, "Center", this, () -> !this.hideTitle.get());
   public final ListValue titleColor = new ListValue("Title Color", new String[]{"Server", "Theme", "White"}, "Server", this, () -> !this.hideTitle.get());
   public final BoolValue titleBackground = new BoolValue(
      "Title Background", true, this, () -> this.background.get() && !this.hideTitle.get() && this.style.is("Default")
   );
  /** 1.8 起的名字：显示每行右侧的分数（默认关，原版是红色数字）。 */
   public final BoolValue redNumbers = new BoolValue("Red Numbers", false, this);
   public final ListValue scoreColor = new ListValue("Score Color", new String[]{"Server", "Red", "Theme", "White"}, "Server", this, () -> this.redNumbers.get());
  /** 把服务器地址那一行（如 www.example.net）换成自定义文字，主题色渐变。 */
   public final BoolValue replaceIp = new BoolValue("Replace IP", false, this);
   public final StringValue ipText = new StringValue("IP Text", "EdMoonlight", this, () -> this.replaceIp.get());

  // ---- Text ----
   private final LabelValue groupText = this.group("Text");
   public final ListValue font = new ListValue("Font", new String[]{"Minecraft", "Inter", "Product Sans"}, "Minecraft", this);
   public final SliderValue fontSize = new SliderValue("Font Size", 16.0F, 12.0F, 22.0F, 1.0F, this, () -> !this.font.is("Minecraft"));
   public final BoolValue textShadow = new BoolValue("Text Shadow", true, this);

  // ---- Layout ----
   private final LabelValue groupLayout = this.group("Layout");
   public final ListValue textAlign = new ListValue("Text Align", new String[]{"Left", "Center", "Right"}, "Left", this);
   public final SliderValue maxLines = new SliderValue("Max Lines", 15.0F, 1.0F, 15.0F, 1.0F, this);
   public final SliderValue lineSpacing = new SliderValue("Line Spacing", 0.0F, 0.0F, 6.0F, 0.5F, this);
   public final SliderValue padding = new SliderValue("Padding", 2.0F, 0.0F, 10.0F, 0.5F, this);
   public final BoolValue smoothResize = new BoolValue("Smooth Resize", true, this);

   public ScoreboardMod() {
      this.setEnabled(true);
   }

  /** 原版侧边栏一律交给 ScoreboardWidget（模块开 = 我们画，关 = 隐藏）。 */
   public static boolean replacesVanilla() {
      return Client.INSTANCE != null && Client.INSTANCE.getModuleManager() != null
         && Client.INSTANCE.getModuleManager().getModule(ScoreboardMod.class) != null;
   }

  /** 与原版 Hud.extractScoreboardSidebar 相同：队伍颜色对应的侧边栏优先，否则普通侧边栏。 */
   public static Objective currentObjective() {
      if (mc.level == null || mc.player == null) {
         return null;
      }

      Scoreboard scoreboard = mc.level.getScoreboard();
      Objective teamObjective = null;
      PlayerTeam team = scoreboard.getPlayersTeam(mc.player.getScoreboardName());
      if (team != null) {
         Optional<TeamColor> color = team.getColor();
         if (color.isPresent()) {
            teamObjective = scoreboard.getDisplayObjective(color.get().displaySlot());
         }
      }

      return teamObjective != null ? teamObjective : scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
   }
}
