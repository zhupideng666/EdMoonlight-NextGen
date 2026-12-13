// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.awt.Color;
import java.text.SimpleDateFormat;
import java.util.Date;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * 信息胶囊：Text / Clock / FPS / Ping / Coordinates / Speed / Server。
 * 粗体数值 + 灰色单位，与灵动岛、Tab 列表同一写法；背景跟随 Interface 的底色与模糊。
 */
public final class InfoHud extends HudInstance {
   private static final float H = 16.0F;
   private static final float PAD = 6.0F;
   private static final Color UNIT = new Color(255, 255, 255, 150);
   private final BoolValue background = new BoolValue("Background", true);
   private final ListValue valueColor = new ListValue("Value Color", new String[]{"White", "Theme", "Custom"}, "White", null);
   private final ColorValue customColor = new ColorValue("Custom Color", new Color(255, 255, 255), null, () -> this.valueColor.is("Custom"));
   private final BoolValue label = new BoolValue("Label", true);
   private final StringValue text = new StringValue("Text", "Hello", null);
   private final BoolValue hours24 = new BoolValue("24 Hour", true);
   private final BoolValue seconds = new BoolValue("Seconds", false);
   private final BoolValue coordsLabel = new BoolValue("XYZ Labels", true);
  // Coordinates 的样式：Classic 的 Information（坐标 + FPS）/ Debug（血量、坐标、速度、受击、朝向）
   private final ListValue coordsStyle = new ListValue("Style", new String[]{"Capsule", "Information (Classic)", "Debug (Classic)", "Surge"}, "Capsule", null);

   public InfoHud(String uid, String type) {
      super(uid, type);
      this.title = type;
      if (type.equals("Text")) {
         this.values.add(this.text);
      } else {
         this.values.add(this.label);
      }

      if (type.equals("Clock")) {
         this.values.add(this.hours24);
         this.values.add(this.seconds);
      }

      if (type.equals("Coordinates")) {
         this.values.remove(this.label);
         this.values.add(this.coordsStyle);
         this.values.add(this.coordsLabel);
      }

      this.values.add(this.background);
      this.values.add(this.valueColor);
      this.values.add(this.customColor);
   }

   private static FontRenderer valueFont() {
      return Fonts.interSemiBold.get(15.0F);
   }

   private static FontRenderer unitFont() {
      return Fonts.interMedium.get(13.0F);
   }

   private static Interface ui() {
      return Client.INSTANCE.getModuleManager().getModule(Interface.class);
   }

  /** {数值, 单位}；单位可为空。 */
   private String[] parts() {
      switch (this.type) {
         case "Text":
            return new String[]{this.text.getValue().isEmpty() ? " " : this.text.getValue(), ""};
         case "Clock": {
            String pattern = (this.hours24.get() ? "HH:mm" : "h:mm") + (this.seconds.get() ? ":ss" : "") + (this.hours24.get() ? "" : " a");
            return new String[]{new SimpleDateFormat(pattern).format(new Date()), ""};
         }
         case "FPS":
            return new String[]{String.valueOf(mc.getFps()), this.label.get() ? "FPS" : ""};
         case "Ping": {
            int ping = 0;
            if (mc.getConnection() != null && mc.player != null) {
               PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
               ping = info == null ? 0 : info.getLatency();
            }

            return new String[]{String.valueOf(ping), this.label.get() ? "ms" : ""};
         }
         case "Coordinates": {
            if (mc.player == null) {
               return new String[]{"0 0 0", ""};
            }

            int x = (int)Math.floor(mc.player.getX());
            int y = (int)Math.floor(mc.player.getY());
            int z = (int)Math.floor(mc.player.getZ());
            return new String[]{this.coordsLabel.get() ? "X " + x + "  Y " + y + "  Z " + z : x + " " + y + " " + z, ""};
         }
         case "Speed":
            return new String[]{String.format("%.2f", mc.player == null ? 0.0 : MovementUtil.getBPS()), this.label.get() ? "BPS" : ""};
         case "Server": {
            String ip = mc.hasSingleplayerServer() || mc.getCurrentServer() == null ? "Singleplayer" : mc.getCurrentServer().ip;
            return new String[]{ip, ""};
         }
         default:
            return new String[]{this.type, ""};
      }
   }

  /** Coordinates 选了 Classic 样式时返回样式名，否则 null。 */
   private String classicStyle() {
      return this.type.equals("Coordinates") && !this.coordsStyle.is("Capsule") && !this.coordsStyle.is("Surge") ? this.coordsStyle.getValue() : null;
   }

   private boolean surge() {
      return this.type.equals("Coordinates") && this.coordsStyle.is("Surge");
   }

  /** Surge-NG HudRenderer.drawPosition：{"XYZ: ", 坐标, "bl/sec: ", 速度}。 */
   private static String[] surgeParts() {
      if (mc.player == null) {
         return new String[]{"XYZ: ", "0 0 0", "bl/sec: ", "0.0"};
      }

      double xDiff = (mc.player.getX() - mc.player.xo) * 2.0;
      double zDiff = (mc.player.getZ() - mc.player.zo) * 2.0;
      double bps = Math.sqrt(xDiff * xDiff + zDiff * zDiff) * 10.0;
      String speed = Double.toString(new java.math.BigDecimal(bps).setScale(2, java.math.RoundingMode.HALF_UP).doubleValue());
      String pos = Math.round(mc.player.getX()) + " " + Math.round(mc.player.getY()) + " " + Math.round(mc.player.getZ());
      return new String[]{"XYZ: ", pos, "bl/sec: ", speed};
   }

   @Override
   public float[] size() {
      if (this.surge()) {
         String[] p = surgeParts();
         wtf.moonlight.module.impl.display.SurgeHud.Font f = wtf.moonlight.module.impl.display.SurgeHud.font();
         return new float[]{f.width(p[0] + " " + p[1] + " ") + f.width(p[2] + p[3]) + 2.0F, f.height() + 1.0F};
      }

      String xy = this.classicStyle();
      if (xy != null) {
         return ClassicInfo.size(xy);
      }

      String[] p = this.parts();
  // digits are proportional in Inter: measure them as "0" so FPS / speed / coordinates do not change the width every update
      float w = PAD + valueFont().getStringWidth(p[0].replaceAll("[0-9]", "0")) + (p[1].isEmpty() ? 0.0F : 3.0F + unitFont().getStringWidth(p[1])) + PAD;
      return new float[]{w, H};
   }

   private int valueRGB() {
      if (this.valueColor.is("Theme")) {
         return ui().color(0);
      }

      return this.valueColor.is("Custom") ? this.customColor.getValue().getRGB() | 0xFF000000 : -1;
   }

   @Override
   public void draw() {
      if (this.surge()) {
         String[] p = surgeParts();
         wtf.moonlight.module.impl.display.SurgeHud.Font f = wtf.moonlight.module.impl.display.SurgeHud.font();
         int hudCol = wtf.moonlight.module.impl.display.SurgeHud.color(0);
         f.draw(p[0], 0.0F, 0.0F, 0xFFAAAAAA, true);
         f.draw(p[1], f.width(p[0]), 0.0F, hudCol, true);
         float bpsX = f.width(p[0] + " " + p[1] + " ");
         f.draw(p[2], bpsX, 0.0F, 0xFFAAAAAA, true);
         f.draw(p[3], bpsX + f.width(p[2]), 0.0F, hudCol, true);
         return;
      }

      String xy = this.classicStyle();
      if (xy != null) {
         ClassicInfo.draw(xy);
         return;
      }

      float[] s = this.size();
      if (this.background.get()) {
         RoundedUtil.drawRound(0.0F, 0.0F, s[0], s[1], 5.0F, new Color(ui().bgColor(), true));
      }

      String[] p = this.parts();
      FontRenderer vf = valueFont();
      vf.drawString(p[0], PAD, vf.getMiddleOfBox(H) + 2.0F, this.valueRGB());
      if (!p[1].isEmpty()) {
         FontRenderer uf = unitFont();
         uf.drawString(p[1], PAD + vf.getStringWidth(p[0]) + 3.0F, uf.getMiddleOfBox(H) + 2.0F, UNIT.getRGB());
      }
   }

   @Override
   public void drawMask(boolean blurPass) {
  // Classic 的 Information / Debug、Surge 都没有 onShader，不画遮罩
      if (this.classicStyle() != null || this.surge()) {
         return;
      }

      if (this.background.get()) {
         float[] s = this.size();
         RoundedUtil.drawRound(0.0F, 0.0F, s[0], s[1], 5.0F, blurPass ? Color.WHITE : new Color(ui().bgColor(), true));
      }
   }
}
