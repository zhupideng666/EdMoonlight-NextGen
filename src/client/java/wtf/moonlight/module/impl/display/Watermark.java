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
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

@ModuleInfo(
   name = "Watermark",
   category = Categor.Display
)
public class Watermark extends Module {
   public static final String[] STYLES = new String[]{
      "EdMoonlight", "Text", "Styles 2", "Rect", "Nursultan", "Exhi", "Exhi 2", "Exhi 3", "Nursultan 2", "NeverLose", "Novo", "Novo 2", "Novo 3", "OneTap",
      // Xylitol 的 TitleBar 样式（XylitolWatermarks）
      "Neon (Xylitol)", "Shit (Xylitol)", "NeverLose (Xylitol)", "OneTap (Xylitol)"
   };
   // 样式改到每个 Watermark 实例里选；这里只用于读取旧配置做迁移，不在设置里显示
   public final ListValue watemarkMode = new ListValue("Watermark Mode", STYLES, "EdMoonlight", this, () -> false);
   // NeverLose 样式的显示项：所有 NeverLose 样式的实例共用，在实例设置里显示
   public final MultiBoolValue nlOptions = new MultiBoolValue(
      "NeverLose Options",
      Arrays.asList(new BoolValue("User", true), new BoolValue("FPS", true), new BoolValue("Time", false)),
      this,
      () -> wtf.moonlight.gui.hud.HudManager.get().anyWatermark("NeverLose")
   );
   // EdMoonlight 样式的显示项，同 nlOptions
   public final MultiBoolValue edOptions = new MultiBoolValue(
      "EdMoonlight Options",
      Arrays.asList(new BoolValue("User", true), new BoolValue("FPS", true), new BoolValue("Ping", false)),
      this,
      () -> wtf.moonlight.gui.hud.HudManager.get().anyWatermark("EdMoonlight")
   );
   private final DateFormat dateFormat = new SimpleDateFormat("hh:mm");
   private final DateFormat dateFormat2 = new SimpleDateFormat("hh:mm:ss");
   private final DecimalFormat bpsFormat = new DecimalFormat("0.00");
   private final DecimalFormat fpsFormat = new DecimalFormat("0");
   protected Interface setting;

   public Watermark() {
      this.setEnabled(true);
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

      if (wtf.moonlight.gui.widget.impl.XylitolWatermarks.is(style)) {
         wtf.moonlight.gui.widget.impl.XylitolWatermarks.draw(style);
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
                  Fonts.nursultan.get(16.0F).drawString("P", 13.0F, 14.0F, this.setting.color(0));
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
                  Fonts.nursultan
                     .get(16.0F)
                     .drawString(
                        "W", 27 + Fonts.interMedium.get(15.0F).getStringWidth(INSTANCE.getVersion()) + 2.5F + 11.0F + 5.0F, 14.0F, this.setting.color(0)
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
               case "Exhi": {
                  boolean shouldChange = RenderUtil.COLOR_PATTERN.matcher(clientName).find();
                  String text = shouldChange
                     ? "§r" + clientName
                     : clientName.charAt(0) + "§r§f" + clientName.substring(1) + " §7[§f" + mc.getFps() + " FPS§7]§r ";
                  RenderUtil.drawVanillaShadow(mc.font, text, 2.0F, 2.0F, this.setting.color());
                  break;
               }
               case "Exhi 2": {
                  boolean shouldChange = RenderUtil.COLOR_PATTERN.matcher(clientName).find();
                  String text = shouldChange
                     ? "§r" + clientName
                     : clientName.charAt(0) + "§r§f" + clientName.substring(1) + " §7[§f" + mc.getFps() + " FPS§7]§r ";
                  Fonts.Tahoma.get(15.0F).drawStringWithShadow(text, 1.0F, 2.0F, this.setting.color());
                  break;
               }
               case "Exhi 3": {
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
                  Fonts.nursultan.get(18.0F).drawString("S", posX + iconSize, posY + 2.0F + iconSize - 1.0F, this.setting.color());
                  Fonts.interMedium.get(fontSize).drawString(title, posX + rectWidth + iconSize * 1.5F, posY + rectWidth / 2.0F + 1.5F, this.setting.color());
                  String playerName = mc.player.getName().getString();
                  float playerNameWidth = Fonts.interMedium.get(fontSize).getStringWidth(playerName);
                  float playerNameX = posX + rectWidth + iconSize * 2.5F + titleWidth + iconSize;
                  RoundedUtil.drawRound(
                     playerNameX, posY, rectWidth + iconSize * 2.5F + playerNameWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  Fonts.nursultan.get(fontSize).drawString("W", playerNameX + iconSize, posY + 1.0F + iconSize, this.setting.color());
                  Fonts.interMedium.get(fontSize).drawString(playerName, playerNameX + iconSize * 1.5F + rectWidth, posY + rectWidth / 2.0F + 1.5F, -1);
                  int fps = mc.getFps();
                  String fpsText = fps + " Fps";
                  float fpsTextWidth = Fonts.interMedium.get(fontSize).getStringWidth(fpsText);
                  float fpsX = playerNameX + rectWidth + iconSize * 2.5F + playerNameWidth + iconSize;
                  RoundedUtil.drawRound(
                     fpsX, posY, rectWidth + iconSize * 2.5F + fpsTextWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  Fonts.nursultan.get(18.0F).drawString("X", fpsX + iconSize, posY + 1.0F + iconSize, this.setting.color());
                  Fonts.interMedium.get(fontSize).drawString(fpsText, fpsX + rectWidth + iconSize * 1.5F, posY + rectWidth / 2.0F + 1.5F, -1);
                  String playerPosition = (int)mc.player.getX() + " " + (int)mc.player.getY() + " " + (int)mc.player.getZ();
                  float positionTextWidth = Fonts.interMedium.get(fontSize).getStringWidth(playerPosition);
                  float positionY = posY + 15.0F + iconSize;
                  RoundedUtil.drawRound(
                     posX, positionY, rectWidth + iconSize * 2.5F + positionTextWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  Fonts.nursultan.get(18.0F).drawString("F", posX + iconSize, positionY + 1.5F + iconSize, this.setting.color());
                  Fonts.interMedium.get(fontSize).drawString(playerPosition, posX + iconSize * 1.5F + rectWidth, positionY + rectWidth / 2.0F + 1.5F, -1);
                  String pingText = mc.getConnection().getPlayerInfo(mc.player.getUUID()).getLatency() + " Ping";
                  float pingTextWidth = Fonts.interMedium.get(fontSize).getStringWidth(pingText);
                  float pingX = posX + rectWidth + iconSize * 2.5F + positionTextWidth + iconSize;
                  RoundedUtil.drawRound(
                     pingX, positionY, rectWidth + iconSize * 2.5F + pingTextWidth, 15.0F, 4.0F, new Color(this.getModule(Interface.class).bgColor(), true)
                  );
                  Fonts.nursultan.get(18.0F).drawString("Q", pingX + iconSize, positionY + 1.0F + iconSize, this.setting.color());
                  Fonts.interMedium.get(fontSize).drawString(pingText, pingX + iconSize * 1.5F + rectWidth, positionY + rectWidth / 2.0F + 1.5F, -1);
                  break;
               case "Novo": {
                  float x = 1.0F;
                  String name = clientName.charAt(0) + clientName.substring(1);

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
                  String name = clientName.charAt(0) + clientName.substring(1);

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
                  String name = clientName.charAt(0) + clientName.substring(1);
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
         if (wtf.moonlight.gui.widget.impl.XylitolWatermarks.is(style)) {
            return wtf.moonlight.gui.widget.impl.XylitolWatermarks.bounds(style);
         }

         switch (style) {
            case "EdMoonlight":
               return new float[]{ED_X, ED_Y, this.edLayout(clientName)[0], ED_H};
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
            case "Exhi":
            case "Exhi 3": {
               boolean shouldChange = RenderUtil.COLOR_PATTERN.matcher(clientName).find();
               String text = style.equals("Exhi")
                  ? (shouldChange ? "§r" + clientName : clientName + " [" + mc.getFps() + " FPS] ")
                  : clientName + " [" + ProtocolUtil.targetVersion().getName() + "] [" + mc.getFps() + " FPS] ";
               return vanillaBox(text, 2.0F, 2.0F);
            }
            case "Exhi 2": {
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
   // [主题色渐变方块 + 白色 logo] EdMoonlight  ·  玩家名  ·  414 fps
   // 深色实底胶囊（不透明度不跟 Background Alpha 走，亮背景上也看得清），blur pass 里画同形状做毛玻璃
   private static final float ED_X = 6.0F;
   private static final float ED_Y = 6.0F;
   private static final float ED_H = 20.0F;
   private static final float ED_RADIUS = 5.0F;
   private static final float ED_GAP = 7.0F;
   private static final Color ED_BG = new Color(14, 15, 22, 190);
   private static final net.minecraft.resources.Identifier ED_LOGO = Client.id("texture/logo/edmoonlightlogo_256.png");

   private static wtf.moonlight.gui.font.FontRenderer edName() {
      return Fonts.interBold.get(16.0F);
   }

   private static wtf.moonlight.gui.font.FontRenderer edInfo() {
      return Fonts.interMedium.get(14.0F);
   }

   /** 胶囊内文字按大写字母高度竖直居中时 drawString 的 y（字形顶端 y - 3.01 + 0.131s，基线 y - 3.01 + 0.507s）。 */
   private static float edTextY(wtf.moonlight.gui.font.FontRenderer font) {
      return ED_Y + ED_H / 2.0F + 3.01F - 0.319F * font.getSize();
   }

   private java.util.List<String> edSegments() {
      java.util.List<String> parts = new java.util.ArrayList<>();
      if (this.edOptions.isEnabled("User")) {
         parts.add(mc.player.getName().getString());
      }

      if (this.edOptions.isEnabled("FPS")) {
         parts.add(this.fpsFormat.format(mc.getFps()) + " fps");
      }

      if (this.edOptions.isEnabled("Ping")) {
         PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
         parts.add((info == null ? 0 : info.getLatency()) + " ms");
      }

      return parts;
   }

   /** {总宽, 名字起点 x}。 */
   private float[] edLayout(String clientName) {
      float nameX = ED_X + ED_H + ED_GAP;
      float w = nameX - ED_X + edName().getStringWidth(clientName);
      for (String part : this.edSegments()) {
         w += ED_GAP * 2.0F + 2.0F + edInfo().getStringWidth(part);
      }

      return new float[]{w + 9.0F, nameX};
   }

   /** mask = true 时只画底板形状（Shader2D 的 blur / shadow pass）。 */
   private void drawEdMoonlight(String clientName, boolean mask) {
      float[] layout = this.edLayout(clientName);
      float width = layout[0];
      if (mask) {
         RoundedUtil.drawRound(ED_X, ED_Y, width, ED_H, ED_RADIUS, new Color(0, 0, 0));
         return;
      }

      RoundedUtil.drawRound(ED_X, ED_Y, width, ED_H, ED_RADIUS, ED_BG);

      // 左侧方块：主题色斜向渐变，跟 Color Mode 流动
      Color c1 = new Color(this.setting.color(0));
      Color c2 = new Color(this.setting.color(8));
      RoundedUtil.drawGradientCornerLR(ED_X, ED_Y, ED_H, ED_H, ED_RADIUS, c1, c2);

      // 白色 logo；256px 缩到 12px，开线性过滤避免锯齿
      int logo = 12;
      drawLogo(ED_LOGO, ED_X + (ED_H - logo) / 2.0F, ED_Y + (ED_H - logo) / 2.0F, logo);

      float x = layout[1];
      edName().drawString(clientName, x, edTextY(edName()), -1);
      x += edName().getStringWidth(clientName);

      int dim = new Color(255, 255, 255, 140).getRGB();
      int dot = new Color(255, 255, 255, 70).getRGB();
      for (String part : this.edSegments()) {
         x += ED_GAP;
         RoundedUtil.drawRound(x, ED_Y + ED_H / 2.0F - 1.0F, 2.0F, 2.0F, 1.0F, new Color(dot, true));
         x += 2.0F + ED_GAP;
         edInfo().drawString(part, x, edTextY(edInfo()), dim);
         x += edInfo().getStringWidth(part);
      }
   }

   /** WatermarkHud.drawMask 调用：EdMoonlight 底板的毛玻璃 / 阴影形状，坐标同 drawStyle。 */
   public void drawStyleMask(String style) {
      this.setting = INSTANCE.getModuleManager().getModule(Interface.class);
      if (mc.player != null && style.equals("EdMoonlight")) {
         this.drawEdMoonlight(this.setting.clientName.getValue(), true);
      }
   }

   private static void drawLogo(net.minecraft.resources.Identifier tex, float x, float y, int size) {
      // EdMoonlight: 1.21 纹理采样器自带线性过滤设置，直接画
      wtf.moonlight.util.render.engine.Draw2D.texture(RenderUtil.texture(tex), x, y, size, size, -1);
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
