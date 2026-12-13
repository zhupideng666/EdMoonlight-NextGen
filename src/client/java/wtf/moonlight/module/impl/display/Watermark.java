// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display;
import net.minecraft.resources.Identifier;
import wtf.moonlight.util.ProtocolUtil;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import com.cubk.EventTarget;
import java.awt.Color;
import java.text.DateFormat;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.render.HudIcon;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

@ModuleInfo(
   name = "Watermark",
   category = Categor.Display
)
public class Watermark extends Module {
   public static final String[] STYLES = new String[]{
      "EdMoonlight", "Text", "Styles 2", "Rect", "Nursultan", "Exhibition", "Exhibition 2", "Exhibition 3", "Nursultan 2", "NeverLose", "Novo", "Novo 2", "Novo 3", "OneTap",
  // Classic 的 TitleBar 样式（ClassicWatermarks）
      "Neon (Classic)", "Shit (Classic)", "NeverLose (Classic)", "OneTap (Classic)",
  // Surge-NG 的水印（SurgeWatermarks）
      "Surge", "Surge Icon",
  // Sigma 5 Jello 的 InfoHUD / Coords（JelloWatermarks）
      "Jello Info", "Jello Coords"
   };
  // 第一个 Watermark 实例的样式（与 HUD 编辑器里的实例样式双向同步，见 syncStyle）；其余实例在 HUD 编辑器里各自选
   public final ListValue watemarkMode = new ListValue("Watermark Mode", STYLES, "EdMoonlight", this);
  // NeverLose 样式的显示项：所有 NeverLose 样式的实例共用，在实例设置里显示
   public final MultiBoolValue nlOptions = new MultiBoolValue(
      "NeverLose Options",
      Arrays.asList(new BoolValue("User", true), new BoolValue("FPS", true), new BoolValue("Time", false)),
      this,
      () -> this.usesStyle("NeverLose")
   );
  // EdMoonlight 样式的显示项，同 nlOptions。
  // 灵动岛已经显示 客户端名 + 玩家名 + FPS，水印默认改显示岛上没有的 服务器 · 延迟 · 时间。
  // 名字从 "EdMoonlight Options" 改掉：旧配置存的是 "User, FPS"，读进来会和灵动岛一模一样，改名后旧值不再生效、用新默认
   public final MultiBoolValue edOptions = new MultiBoolValue(
      "EdMoonlight Info",
      Arrays.asList(
         new BoolValue("Server", true),
         new BoolValue("Ping", true),
         new BoolValue("Time", true),
         new BoolValue("Version", false),
         new BoolValue("User", false),
         new BoolValue("FPS", false)
      ),
      this,
      () -> this.usesStyle("EdMoonlight")
   );
  // Surge 水印下方的 TabGUI（方向键操作），所有 Surge 样式的实例共用
   public final BoolValue surgeTabGui = new BoolValue(
      "Surge TabGUI", true, this, () -> this.usesStyle("Surge") || this.usesStyle("Surge Icon")
   );
  // Jello Info（Sigma InfoHUD 的 Cords / Show Player / Show Armor）
   public final ListValue jelloCoords = new ListValue(
      "Coordinate Mode", new String[]{"None", "Normal", "Precise"}, "Normal", this, () -> this.usesStyle("Jello Info")
   );
   public final BoolValue jelloShowPlayer = new BoolValue("Show Player", true, this, () -> this.usesStyle("Jello Info"));
   public final BoolValue jelloShowArmor = new BoolValue("Show Armor", true, this, () -> this.usesStyle("Jello Info"));
   private final DateFormat clockFormat = new SimpleDateFormat("HH:mm");
  /** 上次同步时模块和第一个实例共同的样式；null = 还没同步过（以实例为准）。 */
   private String syncedStyle;
   private final DateFormat dateFormat = new SimpleDateFormat("hh:mm");
   private final DateFormat dateFormat2 = new SimpleDateFormat("hh:mm:ss");
   private final DecimalFormat bpsFormat = new DecimalFormat("0.00");
   private final DecimalFormat fpsFormat = new DecimalFormat("0");
   protected Interface setting;

   public Watermark() {
      this.setEnabled(true);
   }

  /** 模块上选的样式，或者任一水印实例用的样式。 */
   private boolean usesStyle(String style) {
      return this.watemarkMode.is(style) || wtf.moonlight.gui.hud.HudManager.get().anyWatermark(style);
   }

  /**
  * ClickGUI 里的 Watermark Mode 与第一个水印实例的样式双向同步（HudManager 每帧调用）。
  * 哪边变了就以哪边为准；第一次同步以实例为准（实例样式是 HUD 配置里存的）。
  */
  /** 没有水印实例时：ClickGUI 里改了 Watermark Mode 返回 true（HudManager 据此建一个实例）。 */
   public boolean styleChangedWithoutInstance() {
      String mod = this.watemarkMode.getValue();
      if (this.syncedStyle == null) {
         this.syncedStyle = mod;
         return false;
      }

      if (!mod.equals(this.syncedStyle)) {
         this.syncedStyle = mod;
         return true;
      }

      return false;
   }

   public void syncStyle(wtf.moonlight.gui.hud.WatermarkHud first) {
      if (first == null) {
         return;
      }

      String mod = this.watemarkMode.getValue();
      String inst = first.style.getValue();
      if (this.syncedStyle == null) {
         this.watemarkMode.setValue(inst);
         this.syncedStyle = inst;
      } else if (!mod.equals(this.syncedStyle)) {
         first.style.setValue(mod);
         this.syncedStyle = mod;
      } else if (!inst.equals(this.syncedStyle)) {
         this.watemarkMode.setValue(inst);
         this.syncedStyle = inst;
      }
   }

  /** Surge TabGUI 的方向键（游戏内没开界面时）。 */
   @EventTarget
   public void onKey(wtf.moonlight.events.misc.KeyPressEvent event) {
      if (this.surgeTabGui.get() && (wtf.moonlight.gui.hud.HudManager.get().anyWatermark("Surge") || wtf.moonlight.gui.hud.HudManager.get().anyWatermark("Surge Icon"))) {
         wtf.moonlight.gui.widget.impl.SurgeWatermarks.onKey(event.getKey());
      }
   }

   @Override
   public void onEnable() {
      this.setting = INSTANCE.getModuleManager().getModule(Interface.class);
      super.onEnable();
   }

  /**
  * 水印改由 HUD 编辑器里的 Watermark 实例绘制（可多个、可拖动、可缩放），模块本身不再自己画。
  * 这里保留各样式的绘制代码：drawStyle 在原样式的固定坐标里画，调用方负责平移到实例位置。
  */
   public void drawStyle(String style) {
      this.setting = INSTANCE.getModuleManager().getModule(Interface.class);
      if (mc.player == null) {
         return;
      }

      if (wtf.moonlight.gui.widget.impl.ClassicWatermarks.is(style)) {
         wtf.moonlight.gui.widget.impl.ClassicWatermarks.draw(style);
         return;
      }

      if (wtf.moonlight.gui.widget.impl.SurgeWatermarks.is(style)) {
         wtf.moonlight.gui.widget.impl.SurgeWatermarks.draw(style);
         return;
      }

      if (wtf.moonlight.gui.widget.impl.JelloWatermarks.is(style)) {
         wtf.moonlight.gui.widget.impl.JelloWatermarks.draw(style);
         return;
      }

      {
         String clientName = this.setting.clientName.getValue();
         {
            String var3 = style;
            switch (var3) {
               case "EdMoonlight":
                  this.drawEdMoonlight(clientName, false);
                  break;
               case "Text":
                  Fonts.interBold.get(30.0F).drawStringWithShadow(clientName, 10.0F, 10.0F, this.setting.color(0));
                  break;
               case "Styles 2": {
                  String dateString2 = this.dateFormat2.format(new Date());
                  String stylesname = this.getString(dateString2);
                  int x = 7;
                  int y = 7;
                  int width = Fonts.interSemiBold.get(17.0F).getStringWidth("") + Fonts.interSemiBold.get(17.0F).getStringWidth(stylesname) + 5;
                  int height = Fonts.interSemiBold.get(17.0F).getHeight() + 3;
                  RoundedUtil.drawRound(x, y, width, height, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true));
                  Fonts.interSemiBold
                     .get(17.0F)
                     .drawString(
                        stylesname, (float)(Fonts.interBold.get(17.0F).getStringWidth("") + x + 2), y + 4.5F, new Color(this.setting.color(1)).getRGB()
                     );
                  break;
               }
               case "Nursultan":
                  RoundedUtil.drawRound(
                     7.0F, 7.5F, 20 + Fonts.interMedium.get(15.0F).getStringWidth(INSTANCE.getVersion()) + 5, 15.0F, 4.0F, new Color(this.setting.bgColor(0))
                  );
                  HudIcon.draw(HudIcon.Kind.MOON, 17.0F, 15.0F, 9.0F, this.setting.color(0) | 0xFF000000);
                  RenderUtil.drawRect(25.0F, 10.5F, 1.0F, 8.5F, new Color(47, 47, 47).getRGB());
                  Fonts.interMedium.get(15.0F).drawString(INSTANCE.getVersion(), 29.0F, 13.0F, this.setting.color(0));
                  RenderUtil.drawRect(
                     27 + Fonts.interMedium.get(15.0F).getStringWidth(INSTANCE.getVersion()) + 2.5F + 11.0F + 15.0F,
                     10.5F,
                     1.0F,
                     8.5F,
                     new Color(47, 47, 47).getRGB()
                  );
                  RoundedUtil.drawRound(
                     27 + Fonts.interMedium.get(15.0F).getStringWidth(INSTANCE.getVersion()) + 2.5F + 11.0F,
                     7.5F,
                     Fonts.interMedium.get(15.0F).getStringWidth(mc.player.getName().getString()) + 25,
                     15.0F,
                     4.0F,
                     new Color(this.setting.bgColor(0))
                  );
                  HudIcon.draw(
                     HudIcon.Kind.USER,
                     27 + Fonts.interMedium.get(15.0F).getStringWidth(INSTANCE.getVersion()) + 2.5F + 11.0F + 10.0F,
                     15.0F,
                     9.0F,
                     this.setting.color(0) | 0xFF000000
                  );
                  Fonts.interMedium
                     .get(15.0F)
                     .drawString(
                        mc.player.getName(),
                        27 + Fonts.interMedium.get(15.0F).getStringWidth(INSTANCE.getVersion()) + 2.5F + 11.0F + 15.0F + 5.0F,
                        13.0F,
                        -1
                     );
                  break;
               case "Exhibition": {
                  boolean shouldChange = RenderUtil.COLOR_PATTERN.matcher(clientName).find();
                  String text = shouldChange
                     ? "§r" + clientName
                     : (clientName.isEmpty() ? "" : clientName.charAt(0) + "§r§f" + clientName.substring(1)) + " §7[§f" + mc.getFps() + " FPS§7]§r ";
                  RenderUtil.drawVanillaShadow(mc.font, text, 2.0F, 2.0F, this.setting.color());
                  break;
               }
               case "Exhibition 2": {
                  boolean shouldChange = RenderUtil.COLOR_PATTERN.matcher(clientName).find();
                  String text = shouldChange
                     ? "§r" + clientName
                     : (clientName.isEmpty() ? "" : clientName.charAt(0) + "§r§f" + clientName.substring(1)) + " §7[§f" + mc.getFps() + " FPS§7]§r ";
                  Fonts.Tahoma.get(15.0F).drawStringWithShadow(text, 1.0F, 2.0F, this.setting.color());
                  break;
               }
               case "Exhibition 3": {
                  String text = "§7§l§o§n"
                     + clientName
                     + "§r §7[§f"
                     + ProtocolUtil.targetVersion().getName()
                     + "§7]§r §7[§f"
                     + mc.getFps()
                     + " FPS§7]§r ";
                  RenderUtil.drawVanillaShadow(mc.font, text, 2.0F, 2.0F, this.setting.color());
                  break;
               }
               case "Nursultan 2":
                  float posX = 7.0F;
                  float posY = 7.5F;
                  float fontSize = 15.0F;
                  float iconSize = 5.0F;
                  float rectWidth = 10.0F;
                  String title = " | EdMoonlight";
                  float titleWidth = Fonts.interMedium.get(fontSize).getStringWidth(title);
                  RoundedUtil.drawRound(
                     posX, posY, rectWidth + iconSize * 2.5F + titleWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  HudIcon.draw(HudIcon.Kind.MOON, posX + 9.5F, posY + 7.5F, 9.0F, this.setting.color() | 0xFF000000);
                  Fonts.interMedium.get(fontSize).drawString(title, posX + rectWidth + iconSize * 1.5F, posY + rectWidth / 2.0F + 1.5F, this.setting.color());
                  String playerName = mc.player.getName().getString();
                  float playerNameWidth = Fonts.interMedium.get(fontSize).getStringWidth(playerName);
                  float playerNameX = posX + rectWidth + iconSize * 2.5F + titleWidth + iconSize;
                  RoundedUtil.drawRound(
                     playerNameX, posY, rectWidth + iconSize * 2.5F + playerNameWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  HudIcon.draw(HudIcon.Kind.USER, playerNameX + 9.5F, posY + 7.5F, 9.0F, this.setting.color() | 0xFF000000);
                  Fonts.interMedium.get(fontSize).drawString(playerName, playerNameX + iconSize * 1.5F + rectWidth, posY + rectWidth / 2.0F + 1.5F, -1);
                  int fps = mc.getFps();
                  String fpsText = fps + " Fps";
                  float fpsTextWidth = Fonts.interMedium.get(fontSize).getStringWidth(fpsText);
                  float fpsX = playerNameX + rectWidth + iconSize * 2.5F + playerNameWidth + iconSize;
                  RoundedUtil.drawRound(
                     fpsX, posY, rectWidth + iconSize * 2.5F + fpsTextWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  HudIcon.draw(HudIcon.Kind.GAUGE, fpsX + 9.5F, posY + 7.5F, 9.0F, this.setting.color() | 0xFF000000);
                  Fonts.interMedium.get(fontSize).drawString(fpsText, fpsX + rectWidth + iconSize * 1.5F, posY + rectWidth / 2.0F + 1.5F, -1);
                  String playerPosition = (int)mc.player.getX() + " " + (int)mc.player.getY() + " " + (int)mc.player.getZ();
                  float positionTextWidth = Fonts.interMedium.get(fontSize).getStringWidth(playerPosition);
                  float positionY = posY + 15.0F + iconSize;
                  RoundedUtil.drawRound(
                     posX, positionY, rectWidth + iconSize * 2.5F + positionTextWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  HudIcon.draw(HudIcon.Kind.PIN, posX + 9.5F, positionY + 7.5F, 9.0F, this.setting.color() | 0xFF000000);
                  Fonts.interMedium.get(fontSize).drawString(playerPosition, posX + iconSize * 1.5F + rectWidth, positionY + rectWidth / 2.0F + 1.5F, -1);
                  String pingText = mc.getConnection().getPlayerInfo(mc.player.getUUID()).getLatency() + " Ping";
                  float pingTextWidth = Fonts.interMedium.get(fontSize).getStringWidth(pingText);
                  float pingX = posX + rectWidth + iconSize * 2.5F + positionTextWidth + iconSize;
                  RoundedUtil.drawRound(
                     pingX, positionY, rectWidth + iconSize * 2.5F + pingTextWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  HudIcon.draw(HudIcon.Kind.SIGNAL, pingX + 9.5F, positionY + 7.5F, 9.0F, this.setting.color() | 0xFF000000);
                  Fonts.interMedium.get(fontSize).drawString(pingText, pingX + iconSize * 1.5F + rectWidth, positionY + rectWidth / 2.0F + 1.5F, -1);
                  break;
               case "Novo": {
                  float x = 1.0F;
                  String name = clientName;

                  for (int i = 0; i < name.length(); i++) {
                     if (i == 0) {
                        Fonts.sfui.get(20.0F).drawStringWithShadow(String.valueOf(name.charAt(i)), x, 4.0F, this.setting.color(0));
                     } else {
                        Fonts.sfui.get(20.0F).drawStringWithShadow("" + ChatFormatting.WHITE + name.charAt(i), x, 4.0F, this.setting.color(0));
                     }

                     x += Fonts.sfui.get(20.0F).getStringWidth(name.charAt(i) + "");
                  }

                  Fonts.sfui
                     .get(20.0F)
                     .drawStringWithShadow(
                        ChatFormatting.GRAY + " (" + ChatFormatting.WHITE + this.dateFormat.format(new Date()) + ChatFormatting.GRAY + ")",
                        x,
                        4.0F,
                        this.setting.color()
                     );
                  break;
               }
               case "Novo 3": {
                  float x = 1.0F;
                  String name = clientName;

                  for (int i = 0; i < name.length(); i++) {
                     if (i == 0) {
                        Fonts.sfui.get(20.0F).drawStringWithShadow(String.valueOf(name.charAt(i)), x, 2.0F, this.setting.color(0));
                     } else {
                        Fonts.sfui.get(20.0F).drawStringWithShadow("" + ChatFormatting.WHITE + name.charAt(i), x, 2.0F, this.setting.color(0));
                     }

                     x += Fonts.sfui.get(20.0F).getStringWidth(name.charAt(i) + "");
                  }

                  Fonts.sfui
                     .get(20.0F)
                     .drawStringWithShadow(
                        ChatFormatting.GRAY
                           + " ["
                           + ChatFormatting.WHITE
                           + this.fpsFormat.format(mc.getFps())
                           + " FPS"
                           + ChatFormatting.GRAY
                           + "] ["
                           + ChatFormatting.WHITE
                           + this.bpsFormat.format(MovementUtil.getBPS())
                           + " BPS"
                           + ChatFormatting.GRAY
                           + "]",
                        x,
                        2.0F,
                        this.setting.color()
                     );
                  break;
               }
               case "Rect": {
                  String rectText = ChatFormatting.WHITE
                     + " - "
                     + this.dateFormat.format(new Date())
                     + " - "
                     + mc.player.getName().getString()
                     + " - "
                     + this.fpsFormat.format(mc.getFps())
                     + " FPS";
                  float x = 9.0F;
                  String name = clientName;
                  RenderUtil.drawRect(
                     x - 2.5F,
                     5.5F,
                     2
                        + Fonts.sfui
                           .get(18.0F)
                           .getStringWidth(
                              clientName
                                 + " - "
                                 + this.dateFormat.format(new Date())
                                 + " - "
                                 + mc.player.getName().getString()
                                 + " - "
                                 + this.fpsFormat.format(mc.getFps())
                                 + " FPS"
                           ),
                     12.0F,
                     this.setting.bgColor()
                  );
                  if (this.setting.colorMode.is("Fade")) {
                     RenderUtil.drawHorizontalGradientSideways(
                        x - 2.5F,
                        5.5,
                        2 + Fonts.sfui.get(18.0F).getStringWidth(clientName + rectText),
                        1.0,
                        this.setting.getMainColor().getRGB(),
                        this.setting.getSecondColor().getRGB()
                     );
                  } else if (this.setting.colorMode.is("Dynamic")) {
                     RenderUtil.drawHorizontalGradientSideways(
                        x - 2.5F,
                        5.5,
                        2 + Fonts.sfui.get(18.0F).getStringWidth(clientName + rectText),
                        1.0,
                        this.setting.getMainColor().getRGB(),
                        ColorUtil.darker(this.setting.getMainColor().getRGB(), 0.25F)
                     );
                  } else {
                     RenderUtil.drawHorizontalGradientSideways(
                        x - 2.5F, 5.5, 2 + Fonts.sfui.get(18.0F).getStringWidth(clientName + rectText), 1.0, this.setting.color(0), this.setting.color(90)
                     );
                  }

                  for (int i = 0; i < name.length(); i++) {
                     String newstr = "" + ChatFormatting.WHITE + name.charAt(i);
                     if (!this.setting.colorMode.is("Fade") && !this.setting.colorMode.is("Dynamic")) {
                        if (i == 0) {
                           Fonts.sfui.get(18.0F).drawStringWithShadow(String.valueOf(name.charAt(i)), x - 1.0F, 9.0F, this.setting.color(0));
                        } else {
                           Fonts.sfui.get(18.0F).drawStringWithShadow(newstr, x - 1.0F, 9.0F, this.setting.color(0));
                        }
                     } else if (i == 0) {
                        Fonts.sfui.get(18.0F).drawStringWithShadow(String.valueOf(name.charAt(i)), x - 1.0F, 9.0F, this.setting.getMainColor().getRGB());
                     } else {
                        Fonts.sfui.get(18.0F).drawStringWithShadow(newstr, x - 1.0F, 9.0F, this.setting.color(0));
                     }

                     x += Fonts.sfui.get(18.0F).getStringWidth(name.charAt(i) + "");
                  }

                  Fonts.sfui.get(18.0F).drawStringWithShadow(rectText, x - 1.0F, 9.0F, this.setting.color());
                  break;
               }
               case "OneTap":
                  String onetapinfo = this.oneTapInfo();
                  RenderUtil.drawRect(5.0F, 5.0F, Fonts.interSemiBold.get(14.0F).getStringWidth(onetapinfo) + 4, 12.5F, this.setting.bgColor());
                  RenderUtil.drawRoundedRect(5.0F, 5.0F, Fonts.interSemiBold.get(14.0F).getStringWidth(onetapinfo) + 4, 2.0F, 1.0F, this.setting.color(0));
                  Fonts.interSemiBold.get(14.0F).drawStringWithShadow(onetapinfo, 7.0F, 11.0F, Color.WHITE.getRGB());
                  break;
               case "Novo 2":
                  String novo2Info = clientName
                     + " "
                     + ChatFormatting.GRAY
                     + "("
                     + ChatFormatting.WHITE
                     + this.dateFormat.format(new Date())
                     + ChatFormatting.GRAY
                     + ")"
                     + ChatFormatting.WHITE
                     + " - "
                     + INSTANCE.getVersion()
                     + " Build";
                  RenderUtil.drawRect(
                     5.0F,
                     5.0F,
                     Fonts.interSemiBold.get(20.0F).getStringWidth(novo2Info) + 4,
                     Fonts.interSemiBold.get(20.0F).getHeight() + Fonts.interSemiBold.get(20.0F).getHeight() / 2.0F,
                     this.setting.bgColor()
                  );
                  RenderUtil.drawRect(5.0F, 5.0F, Fonts.interSemiBold.get(20.0F).getStringWidth(novo2Info) + 4, 1.0F, this.setting.color(0));
                  Fonts.interSemiBold.get(20.0F).drawStringWithShadow(novo2Info, 7.0F, 11.0F, Color.WHITE.getRGB());
            }
         }
      }
   }

  /** 自定义字体文字的可见范围（drawString 的 y 处：capTop = -3.01 + 0.131s，底部按降部估）。 */
   private static float[] textBox(wtf.moonlight.gui.font.FontRenderer font, String text, float x, float y) {
      float s = font.getSize();
      float top = y - 3.01F + 0.131F * s;
      float bottom = y - 3.02F + 0.507F * s + 0.12F * s;
      return new float[]{x, top, font.getStringWidth(text), bottom - top};
   }

  /** 原版字体文字的可见范围。 */
   private static float[] vanillaBox(String text, float x, float y) {
      return new float[]{x, y, mc.font.width(text) + 1, mc.font.lineHeight};
   }

   private static float[] union(float[] a, float[] b) {
      float l = Math.min(a[0], b[0]);
      float t = Math.min(a[1], b[1]);
      float r = Math.max(a[0] + a[2], b[0] + b[2]);
      float btm = Math.max(a[1] + a[3], b[1] + b[3]);
      return new float[]{l, t, r - l, btm - t};
   }

  /** 各样式在原固定坐标里的大致包围盒 {x, y, w, h}，供实例把左上角对齐到自己的位置。NeverLose 由 WatermarkWidget 处理。 */
   public float[] styleBounds(String style) {
      this.setting = INSTANCE.getModuleManager().getModule(Interface.class);
      if (mc.player == null) {
         return new float[]{0.0F, 0.0F, 60.0F, 14.0F};
      }

      String clientName = this.setting.clientName.getValue();
      try {
         if (wtf.moonlight.gui.widget.impl.ClassicWatermarks.is(style)) {
            return wtf.moonlight.gui.widget.impl.ClassicWatermarks.bounds(style);
         }

         if (wtf.moonlight.gui.widget.impl.SurgeWatermarks.is(style)) {
            return wtf.moonlight.gui.widget.impl.SurgeWatermarks.bounds(style);
         }

         if (wtf.moonlight.gui.widget.impl.JelloWatermarks.is(style)) {
            return wtf.moonlight.gui.widget.impl.JelloWatermarks.bounds(style);
         }

         switch (style) {
            case "EdMoonlight":
               return new float[]{ED_X, ED_Y, this.edLayout(clientName)[0], ED_BOX_H};
            case "Text":
               return textBox(Fonts.interBold.get(30.0F), clientName, 10.0F, 10.0F);
            case "Styles 2": {
               String s = this.getString(this.dateFormat2.format(new Date()));
               return new float[]{7.0F, 7.0F, Fonts.interSemiBold.get(17.0F).getStringWidth(s) + 5, Fonts.interSemiBold.get(17.0F).getHeight() + 3};
            }
            case "Nursultan": {
               float vw = Fonts.interMedium.get(15.0F).getStringWidth(INSTANCE.getVersion());
               float right = 27 + vw + 2.5F + 11.0F + Fonts.interMedium.get(15.0F).getStringWidth(mc.player.getName().getString()) + 25;
               return new float[]{7.0F, 7.5F, right - 7.0F, 15.0F};
            }
            case "Exhibition":
            case "Exhibition 3": {
               boolean shouldChange = RenderUtil.COLOR_PATTERN.matcher(clientName).find();
               String text = style.equals("Exhibition")
                  ? (shouldChange ? "§r" + clientName : clientName + " [" + mc.getFps() + " FPS] ")
                  : clientName + " [" + ProtocolUtil.targetVersion().getName() + "] [" + mc.getFps() + " FPS] ";
               return vanillaBox(text, 2.0F, 2.0F);
            }
            case "Exhibition 2": {
               String text = clientName + " [" + mc.getFps() + " FPS] ";
               return textBox(Fonts.Tahoma.get(15.0F), text, 1.0F, 2.0F);
            }
            case "Nursultan 2": {
               float fs = 15.0F;
               float titleW = Fonts.interMedium.get(fs).getStringWidth(" | EdMoonlight");
               float nameW = Fonts.interMedium.get(fs).getStringWidth(mc.player.getName().getString());
               float fpsW = Fonts.interMedium.get(fs).getStringWidth(mc.getFps() + " Fps");
               float row1 = (10.0F + 12.5F + titleW) + 5.0F + (10.0F + 12.5F + nameW) + 5.0F + (10.0F + 12.5F + fpsW);
               String pos = (int)mc.player.getX() + " " + (int)mc.player.getY() + " " + (int)mc.player.getZ();
               float posW = Fonts.interMedium.get(fs).getStringWidth(pos);
               float pingW = Fonts.interMedium.get(fs).getStringWidth("000 Ping");
               float row2 = (10.0F + 12.5F + posW) + 5.0F + (10.0F + 12.5F + pingW);
               return new float[]{7.0F, 7.5F, Math.max(row1, row2), 35.0F};
            }
            case "Novo":
            case "Novo 3": {
               String rest = style.equals("Novo")
                  ? " (" + this.dateFormat.format(new Date()) + ")"
                  : " [" + this.fpsFormat.format(mc.getFps()) + " FPS] [" + this.bpsFormat.format(MovementUtil.getBPS()) + " BPS]";
               return textBox(Fonts.sfui.get(20.0F), clientName + rest, 1.0F, style.equals("Novo") ? 4.0F : 2.0F);
            }
            case "Rect": {
               String s = clientName + " - " + this.dateFormat.format(new Date()) + " - " + mc.player.getName().getString() + " - " + this.fpsFormat.format(mc.getFps()) + " FPS";
               return new float[]{6.5F, 5.5F, 2 + Fonts.sfui.get(18.0F).getStringWidth(s), 12.0F};
            }
            case "OneTap":
               return new float[]{5.0F, 5.0F, Fonts.interSemiBold.get(14.0F).getStringWidth(this.oneTapInfo()) + 4, 12.5F};
            case "Novo 2": {
               wtf.moonlight.gui.font.FontRenderer f = Fonts.interSemiBold.get(20.0F);
               String s = clientName + " (" + this.dateFormat.format(new Date()) + ") - " + INSTANCE.getVersion() + " Build";
               return new float[]{5.0F, 5.0F, f.getStringWidth(s) + 4, f.getHeight() + f.getHeight() / 2.0F};
            }
            default:
               return new float[]{0.0F, 0.0F, 60.0F, 14.0F};
         }
      } catch (Exception var5) {
         return new float[]{0.0F, 0.0F, 60.0F, 14.0F};
      }
   }

  // ---------------- EdMoonlight 样式 ----------------
  // 月亮铭牌：左边一颗真实渲染的月球（主菜单同一个 menu_moon 着色器，相位 = 今天真实的月相），
  // 比铭牌高、压在铭牌左端上方；铭牌从月亮背后伸出来，两行字：
  //  ( ◐ )╮ E̲d̲Moonlight
  //  (  )╯ hypixel.net · 42 ms · 19:42
  // 暗面 = 铭牌底色 + 一点地照，新月时只剩一圈淡淡的轮廓光；亮面越多月晕越亮。
   private static final float ED_X = 6.0F;
   private static final float ED_Y = 6.0F;
  /** 月亮半径；整个水印的高度 = 月亮直径。 */
   private static final float ED_MOON_R = 15.0F;
   private static final float ED_PLATE_H = 24.0F;
   private static final float ED_RADIUS = 7.0F;
   private static final float ED_PAD = 9.0F;
   private static final float ED_TEXT_GAP = 8.0F;
   private static final float ED_BOX_H = ED_MOON_R * 2.0F;
  /** 参考新月：2000-01-06 18:14 UTC；朔望月 29.530588853 天。 */
   private static final long NEW_MOON_EPOCH = 947182440000L;
   private static final double SYNODIC_DAYS = 29.530588853;
   private static final Color MOON_TINT = new Color(250, 247, 240);

   private static wtf.moonlight.gui.font.FontRenderer edTitle() {
      return Fonts.interBold.get(17.0F);
   }

   private static wtf.moonlight.gui.font.FontRenderer edText() {
      return Fonts.interMedium.get(12.0F);
   }

  /** 同 PlayerListWidget.textOffset：cap 高度在中线上垂直居中时 drawString 的 y 偏移。 */
   private static float edOffset(float size) {
      float capTop = -3.01F + 0.131F * size;
      float baseline = -3.02F + 0.507F * size;
      return -(baseline - capTop) / 2.0F - capTop;
   }

  /**
  * 今天的月相：{光照方位 dir（度，0 = 右），相位角（0 = 满月，180 = 新月），亮面比例}。
  * 北半球看：上弦（盈）亮在右，下弦（亏）亮在左；光稍微从上方来，像夜空里斜挂的月亮。
  */
  /** gametest 用：>= 0 时固定月龄（0 = 新月，0.5 = 满月）。 */
   public static double testPhase = -1.0;

   public static float[] moonPhase() {
      double days = (System.currentTimeMillis() - NEW_MOON_EPOCH) / 86400000.0;
      double f = testPhase >= 0.0 ? testPhase : ((days / SYNODIC_DAYS) % 1.0 + 1.0) % 1.0;
      float angle = (float)(f < 0.5 ? 180.0 - 360.0 * f : 360.0 * f - 180.0);
      float dir = f < 0.5 ? -15.0F : 195.0F;
      float lit = (float)((1.0 + Math.cos(Math.toRadians(angle))) / 2.0);
      return new float[]{dir, angle, lit};
   }

   private String edInfo() {
      java.util.List<String> parts = new java.util.ArrayList<>();
      if (this.edOptions.isEnabled("Server")) {
         if (mc.hasSingleplayerServer()) {
            parts.add("Singleplayer");
         } else if (mc.getCurrentServer() != null) {
            parts.add(mc.getCurrentServer().ip.toLowerCase());
         }
      }

      if (this.edOptions.isEnabled("Ping") && !mc.hasSingleplayerServer()) {
         PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
         parts.add((info == null ? 0 : info.getLatency()) + " ms");
      }

      if (this.edOptions.isEnabled("Time")) {
         parts.add(this.clockFormat.format(new Date()));
      }

      if (this.edOptions.isEnabled("Version")) {
         parts.add(ProtocolUtil.targetVersion().getName());
      }

      if (this.edOptions.isEnabled("User")) {
         parts.add(mc.player.getName().getString());
      }

      if (this.edOptions.isEnabled("FPS")) {
         parts.add(this.fpsFormat.format(mc.getFps()) + " fps");
      }

      return String.join("  ·  ", parts);
   }

  /** 着色的前缀长度：默认名字 EdMoonlight 只染 "Ed"，自定义名字染首字母。 */
   private static int edAccentLen(String clientName) {
      return clientName.startsWith("Ed") ? 2 : Math.min(1, clientName.length());
   }

  /** {总宽, 铭牌起点 x, 文字起点 x}。铭牌从月亮圆心开始（左半段压在月亮下面）。 */
   private float[] edLayout(String clientName) {
      float plateX = ED_X + ED_MOON_R;
      float textX = ED_X + ED_MOON_R * 2.0F + ED_TEXT_GAP;
      float textW = edTitle().getStringWidth(clientName);
      String info = this.edInfo();
      if (!info.isEmpty()) {
         textW = Math.max(textW, edText().getStringWidth(info));
      }

      return new float[]{textX + textW + ED_PAD - ED_X, plateX, textX};
   }

  /** mask = true 时只画形状（Shader2D 的 blur / shadow pass）：铭牌 + 月亮圆盘。 */
   private void drawEdMoonlight(String clientName, boolean mask) {
      float[] layout = this.edLayout(clientName);
      float right = ED_X + layout[0];
      float cx = ED_X + ED_MOON_R;
      float cy = ED_Y + ED_MOON_R;
      float plateY = cy - ED_PLATE_H / 2.0F;
      int bg = this.setting.bgColor();
      Color base = mask ? Color.BLACK : new Color(bg >>> 24 == 0 ? bg : bg | 0xFF000000, true);
      RoundedUtil.drawRound(layout[1], plateY, right - layout[1], ED_PLATE_H, ED_RADIUS, base);
      if (mask) {
         RoundedUtil.drawRound(cx - ED_MOON_R, cy - ED_MOON_R, ED_MOON_R * 2.0F, ED_MOON_R * 2.0F, ED_MOON_R, Color.BLACK);
         return;
      }

      float[] phase = moonPhase();
      float lit = phase[2];
  // 月晕：亮面越多越亮；最内一圈同时是新月时的轮廓光
      for (int i = 3; i >= 1; i--) {
         float r = ED_MOON_R + i * 1.4F;
         int a = (int)((i == 1 ? 46 : i == 2 ? 22 : 10) * (0.35F + 0.65F * lit));
         RoundedUtil.drawRound(cx - r, cy - r, r * 2.0F, r * 2.0F, r, new Color(MOON_TINT.getRed(), MOON_TINT.getGreen(), MOON_TINT.getBlue(), a));
      }

  // 暗面 = 主菜单夜空的颜色（不透明圆盘，挡住月晕和铭牌左端）；铭牌底色透明时也不会是一块纯黑
      float[] dark = wtf.moonlight.gui.main.MenuSky.skyAt(0.35F, lit);
      if (!drawMoonDisc(cx, cy, ED_MOON_R, wtf.moonlight.gui.main.MenuSky.lightVector(phase[0], phase[1]), dark)) {
  // 没有 GUI 上下文（理论上不会）：退回一个实心圆
         RoundedUtil.drawRound(cx - ED_MOON_R, cy - ED_MOON_R, ED_MOON_R * 2.0F, ED_MOON_R * 2.0F, ED_MOON_R, MOON_TINT);
      }

  // 标题：前缀逐字取主题色（不同 counter，Fade/Dynamic 下颜色沿字流动），其余白色
      String info = this.edInfo();
      wtf.moonlight.gui.font.FontRenderer title = edTitle();
      float x = layout[2];
      float titleMid = info.isEmpty() ? cy : cy - 4.5F;
      float ty = titleMid + edOffset(17.0F);
      int accentLen = edAccentLen(clientName);
      for (int i = 0; i < accentLen; i++) {
         String c = String.valueOf(clientName.charAt(i));
         title.drawString(c, x, ty, ColorUtil.swapAlpha(this.setting.color(i * 6), 255.0F));
         x += title.getStringWidth(c);
      }

      title.drawString(clientName.substring(accentLen), x, ty, -1);
      if (!info.isEmpty()) {
         edText().drawString(info, layout[2], cy + 5.5F + edOffset(12.0F), new Color(255, 255, 255, 140).getRGB());
      }
   }

  /**
  * 用主菜单的 menu_moon 着色器画一颗带月面的月亮。着色器按 gl_FragCoord 算，圆心 / 半径要换算成帧缓冲像素，
  * 所以先用当前 pose（HUD 实例的平移 + 缩放）把 GUI 坐标变换到屏幕上。
  */
   private static boolean drawMoonDisc(float cx, float cy, float r, float[] light, float[] dark) {
      net.minecraft.client.gui.GuiGraphicsExtractor g = wtf.moonlight.util.render.engine.RenderContext.graphics();
      if (g == null) {
         return false;
      }

      org.joml.Matrix3x2f pose = new org.joml.Matrix3x2f(g.pose());
      org.joml.Vector2f c = pose.transformPosition(cx, cy, new org.joml.Vector2f());
      float poseScale = (float)Math.sqrt(pose.m00 * pose.m00 + pose.m01 * pose.m01);
      float gs = (float)mc.getWindow().getGuiScale();
      float pad = 2.0F;
      wtf.moonlight.util.render.engine.Draw2D.customQuad(
         wtf.moonlight.util.render.engine.MoonPipelines.MENU_MOON,
         net.minecraft.client.gui.render.TextureSetup.noTexture(),
         cx - r - pad, cy - r - pad, (r + pad) * 2.0F, (r + pad) * 2.0F, 0.0F, 0.0F, 1.0F, 1.0F,
         MOON_TINT.getRGB() | 0xFF000000,
         new float[]{
            c.x * gs, mc.getWindow().getHeight() - c.y * gs, r * poseScale * gs, 0.07F,
            1.6F, 1.0F, 1.0F, wtf.moonlight.gui.main.MenuSky.time(),
            light[0], light[1], light[2], dark[0], dark[1], dark[2]
         }
      );
      return true;
   }

  /** WatermarkHud.drawMask 调用：EdMoonlight 底板的毛玻璃 / 阴影形状，坐标同 drawStyle。 */
   public void drawStyleMask(String style) {
      this.setting = INSTANCE.getModuleManager().getModule(Interface.class);
      if (mc.player != null && style.equals("EdMoonlight")) {
         this.drawEdMoonlight(this.setting.clientName.getValue(), true);
      }
   }

   private String oneTapInfo() {
      String serverip = mc.hasSingleplayerServer() || mc.getCurrentServer() == null
         ? "localhost:25565"
         : (!mc.getCurrentServer().ip.contains(":") ? mc.getCurrentServer().ip + ":25565" : mc.getCurrentServer().ip);
      PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
      String user;
      try {
         user = Client.INSTANCE.getDiscordRP().getName();
      } catch (Exception var5) {
         user = mc.player.getName().getString();
      }

      return "edmoonlight | " + user + " | " + serverip + " | delay: " + (info == null ? 0 : info.getLatency()) + "ms | " + this.dateFormat2.format(new Date());
   }

   private String getString(String dateString2) {
      String serverString;
      if (mc.hasSingleplayerServer()) {
         serverString = "singleplayer";
      } else {
         serverString = mc.getCurrentServer().ip.toLowerCase();
      }

      return this.setting.clientName.getValue()
         + ChatFormatting.WHITE
         + " | "
         + mc.player.getName().getString()
         + " | "
         + mc.getFps()
         + "fps | "
         + serverString
         + " | "
         + dateString2;
   }
}
