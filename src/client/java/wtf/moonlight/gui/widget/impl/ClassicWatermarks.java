// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.awt.Color;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.GradientUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * Classic的 TitleBar 水印，按同样的绘制顺序实现 onRender / onShader。
 * Simple 模式按 HUDmode 拆成 Neon / Shit 两个样式；Client.NAME → Interface 客户端名，USER → Discord 名（取不到用玩家名）。
 * 字体：arial16/18 = Fonts.classic，Tahoma14/16/18 在 Classic 里也是 font.ttf，bold22 = bold.ttf 18 号（Fonts.classicBold）。
 * 都在原版固定坐标里画，WatermarkHud 按 bounds 平移到实例位置。
 */
public final class ClassicWatermarks implements InstanceAccess {
   public static final String[] STYLES = {"Neon (Classic)", "Shit (Classic)", "NeverLose (Classic)", "OneTap (Classic)"};
   private static final String[] SHADOW = {
      "paneltopleft", "panelbottomleft", "panelbottomright", "paneltopright", "panelleft", "panelright", "paneltop", "panelbottom"
   };
   private static final Identifier[] SHADOW_TEX = new Identifier[SHADOW.length];

   static {
      for (int i = 0; i < SHADOW.length; i++) {
         SHADOW_TEX[i] = wtf.moonlight.Client.id("texture/classic/shadow/" + SHADOW[i] + ".png");
      }
   }

   private ClassicWatermarks() {
   }

   public static boolean is(String style) {
      return ModeNames.hasTag(style, ModeNames.TAG_CLASSIC);
   }

   private static Interface ui() {
      return Client.INSTANCE.getModuleManager().getModule(Interface.class);
   }

   private static FontRenderer arial(float size) {
      return Fonts.classic.get(size);
   }

   private static FontRenderer bold22() {
      return Fonts.classicBold.get(18.0F);
   }

   private static String name() {
      return ui().clientName.getValue();
   }

   private static String user() {
      try {
         return Client.INSTANCE.getDiscordRP().getName();
      } catch (Exception var1) {
         return mc.player.getName().getString();
      }
   }

  /** HUD.color(8) / HUD.mainColor → Interface color(0)；drawStringDynamic(1, 6) → color(0) → color(90)（同 ClassicTargets）。 */
   private static Color mainColor() {
      return new Color(ui().color(0));
   }

   private static String server() {
      return mc.hasSingleplayerServer() || mc.getCurrentServer() == null ? "SinglePlayer" : mc.getCurrentServer().ip;
   }

   private static String shitInfo() {
      return ChatFormatting.DARK_GRAY + " | " + ChatFormatting.WHITE + user()
         + ChatFormatting.DARK_GRAY + " | " + ChatFormatting.WHITE + mc.getFps() + "fps"
         + ChatFormatting.DARK_GRAY + " | " + ChatFormatting.WHITE + server();
   }

   private static String neonTitle() {
      return String.format("| v%s | %s | %sfps", Client.INSTANCE.getVersion(), user(), mc.getFps());
   }

   private static String oneTapText() {
      return name() + " | " + mc.getFps() + " | " + user() + " | Yaw: " + (int)mc.player.yRot % 360 + " | Pitch: " + (int)mc.player.xRot;
   }

  /** NeverLose 原版按 "Classic Beta" 写死了竖线 x=43/64；名字宽度不同时整体右移，避免重叠。 */
   private static float nlNameShift() {
      return Math.max(0.0F, 10.0F + arial(18.0F).getStringWidth(name()) + 3.0F - 43.0F);
   }

   private static float nlFpsShift() {
      return Math.max(0.0F, 48.5F + arial(16.0F).getStringWidth(String.valueOf(mc.getFps())) + 3.0F - 64.0F);
   }

   private static int nlRectX() {
      return (int)(arial(16.0F).getStringWidth(user()) + 74 + nlNameShift() + nlFpsShift());
   }

  /** 原固定坐标里的包围盒 {x, y, w, h}。 */
   public static float[] bounds(String style) {
      switch (style) {
         case "Neon (Classic)": {
            float width = arial(18.0F).getStringWidth(neonTitle()) + bold22().getStringWidth(name()) + 6;
  // drawRect(4, 4, width + 10, height + 8) 是右下角坐标
            return new float[]{4.0F, 4.0F, width + 6.0F, bold22().getHeight() + 4};
         }
         case "Shit (Classic)": {
            float w = arial(16.0F).getStringWidth(shitInfo()) + 8 + bold22().getStringWidth(name().toUpperCase());
            return new float[]{6.0F, 6.0F, w, 15.0F};
         }
         case "NeverLose (Classic)":
            return new float[]{5.0F, 5.0F, nlRectX() - 5.0F, 15.0F};
         case "OneTap (Classic)": {
            int otRectX = arial(14.0F).getStringWidth(oneTapText()) + 11;
            return new float[]{4.5F, 4.5F, otRectX - 4.5F, 15.0F};
         }
         default:
            return new float[]{0.0F, 0.0F, 60.0F, 14.0F};
      }
   }

  /** HUD.onRender 的 TitleBar 部分。 */
   public static void draw(String style) {
      if (mc.player == null) {
         return;
      }

      switch (style) {
         case "Shit (Classic)": {
            String str = shitInfo();
            String upper = name().toUpperCase();
            float w = arial(16.0F).getStringWidth(str) + 8 + bold22().getStringWidth(upper);
            RoundedUtil.drawRound(6.0F, 6.0F, w, 15.0F, 0.0F, new Color(19, 19, 19, 230));
            RoundedUtil.drawRound(6.0F, 6.0F, w, 1.0F, 1.0F, mainColor());
            arial(16.0F).drawString(str, (float)(11 + bold22().getStringWidth(upper)), 11.5F, Color.WHITE.getRGB());
            bold22().drawString(upper, 9.5F, 12.0F, mainColor().getRGB());
            bold22().drawString(upper, 10.0F, 12.5F, Color.WHITE.getRGB());
            break;
         }
         case "Neon (Classic)": {
            String title = neonTitle();
            String mark = name();
            float width = arial(18.0F).getStringWidth(title) + bold22().getStringWidth(mark) + 6;
  // RenderUtil.drawRect(left, top, right, bottom)
            Gui.drawRect(4.0, 4.0, width + 10.0F, bold22().getHeight() + 8, new Color(0, 0, 0, 100).getRGB());
            drawStringDynamic(bold22(), mark, 8.0F, 10.5F);
            arial(18.0F).drawString(title, (float)(12 + bold22().getStringWidth(mark)), 9.0F, -1);
            break;
         }
         case "NeverLose (Classic)": {
            String fps = String.valueOf(mc.getFps());
            float s1 = nlNameShift();
            float s2 = s1 + nlFpsShift();
            int nlRectX = nlRectX();
            Gui.drawRect(5.0, 5.0, nlRectX, 20.0, new Color(0, 0, 0, 190).getRGB());
            arial(18.0F).drawString(name(), 11.2F, 10.2F, new Color(71, 166, 253).getRGB());
            arial(18.0F).drawString(name(), 10.0F, 9.5F, new Color(255, 255, 255).getRGB());
            arial(18.0F).drawString("|", 43.0F + s1, 9.5F, new Color(255, 255, 255).getRGB());
            arial(16.0F).drawString(fps, 48.5F + s1, 10.3F, new Color(255, 255, 255).getRGB());
            arial(18.0F).drawString("|", 64.0F + s2, 9.5F, new Color(255, 255, 255).getRGB());
            arial(16.0F).drawString(user(), 70.0F + s2, 10.3F, new Color(255, 255, 255).getRGB());
            drawShadow(5.0F, 5.0F, nlRectX, 20.0F);
            break;
         }
         case "OneTap (Classic)": {
            String text = oneTapText();
            int otRectX = arial(14.0F).getStringWidth(text) + 11;
            drawRoundedRect(5.0F, 6.0F, otRectX, 19.0F, 4, new Color(0, 0, 0, 200).getRGB());
            drawRoundedRect(5.0F, 5.0F, otRectX, 7.0F, 4, mainColor().getRGB());
            arial(14.0F).drawStringWithShadow(text, 8.0F, 11.0F, new Color(255, 255, 255).getRGB());
            break;
         }
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /** HUD.onShader 的 TitleBar 部分：只有 Simple（Neon / Shit）画模糊遮罩，NeverLose / OneTap 原版没有。 */
   public static void drawMask(String style) {
      if (mc.player == null) {
         return;
      }

      switch (style) {
         case "Shit (Classic)": {
            float w = arial(16.0F).getStringWidth(shitInfo()) + 8 + bold22().getStringWidth(name().toUpperCase());
            RoundedUtil.drawRound(6.0F, 6.0F, w, 15.0F, 0.0F, new Color(0, 0, 0));
            RoundedUtil.drawRound(6.0F, 6.0F, w, 1.0F, 1.0F, new Color(0, 0, 0));
            break;
         }
         case "Neon (Classic)": {
            float width = arial(18.0F).getStringWidth(neonTitle()) + bold22().getStringWidth(name()) + 6;
  // Gui.drawRect3(x, y, width, height)
            Gui.drawRect2(4.0, 4.0, width + 6.0F, bold22().getHeight() + 4, new Color(0, 0, 0, 255).getRGB());
            break;
         }
      }
   }

  // ---------------- Classic 工具方法 ----------------

  /** RapeMasterFontManager.drawStringDynamic：文字套 HUD.color(1) → HUD.color(6) 横向渐变。 */
   private static void drawStringDynamic(FontRenderer font, String text, float x, float y) {
      GradientUtil.applyGradientHorizontal(
         x, y, font.getStringWidth(text), font.getHeight(), 1.0F, new Color(ui().color(0)), new Color(ui().color(90)), () -> {
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(516, 0.0F);
            font.drawString(text, x, y, -1);
         }
      );
      GlStateManager.alphaFunc(516, 0.1F);
   }

  /** RenderUtil.drawRoundedRect(x, y, x1, y1, borderC, insideC)：半尺寸坐标里画 1px 边 + 内部填充（OneTap 传的边框色 4 透明度为 0）。 */
   private static void drawRoundedRect(float x, float y, float x1, float y1, int borderC, int insideC) {
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.blendFunc(770, 771);
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GlStateManager.pushMatrix();
      GlStateManager.scale(0.5F, 0.5F, 0.5F);
      x *= 2.0F;
      y *= 2.0F;
      x1 *= 2.0F;
      y1 *= 2.0F;
      drawVLine(x, y + 1.0F, y1 - 2.0F, borderC);
      drawVLine(x1 - 1.0F, y + 1.0F, y1 - 2.0F, borderC);
      drawHLine(x + 2.0F, x1 - 3.0F, y, borderC);
      drawHLine(x + 2.0F, x1 - 3.0F, y1 - 1.0F, borderC);
      drawHLine(x + 1.0F, x + 1.0F, y + 1.0F, borderC);
      drawHLine(x1 - 2.0F, x1 - 2.0F, y + 1.0F, borderC);
      drawHLine(x1 - 2.0F, x1 - 2.0F, y1 - 2.0F, borderC);
      drawHLine(x + 1.0F, x + 1.0F, y1 - 2.0F, borderC);
      Gui.drawRect(x + 1.0F, y + 1.0F, x1 - 1.0F, y1 - 1.0F, insideC);
      GlStateManager.popMatrix();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
      GlStateManager.enableTexture2D();
      GlStateManager.disableBlend();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static void drawHLine(float x, float y, float y1, int color) {
      if (y < x) {
         float t = x;
         x = y;
         y = t;
      }

      Gui.drawRect(x, y1, y + 1.0F, y1 + 1.0F, color);
   }

   private static void drawVLine(float x, float y, float y1, int color) {
      if (y1 < y) {
         float t = y;
         y = y1;
         y1 = t;
      }

      Gui.drawRect(x, y + 1.0F, x + 1.0F, y1, color);
   }

  /** RenderUtil.drawShadow：四边 + 四角 9px 阴影贴图（shaders/panel*.png → texture/classic/shadow）。 */
   private static void drawShadow(float x, float y, float x2, float y2) {
      drawTexturedRect(x - 9.0F, y - 9.0F, 9.0F, 9.0F, SHADOW_TEX[0]);
      drawTexturedRect(x - 9.0F, y2, 9.0F, 9.0F, SHADOW_TEX[1]);
      drawTexturedRect(x2, y2, 9.0F, 9.0F, SHADOW_TEX[2]);
      drawTexturedRect(x2, y - 9.0F, 9.0F, 9.0F, SHADOW_TEX[3]);
      drawTexturedRect(x - 9.0F, y, 9.0F, y2 - y, SHADOW_TEX[4]);
      drawTexturedRect(x2, y, 9.0F, y2 - y, SHADOW_TEX[5]);
      drawTexturedRect(x, y - 9.0F, x2 - x, 9.0F, SHADOW_TEX[6]);
      drawTexturedRect(x, y2, x2 - x, 9.0F, SHADOW_TEX[7]);
   }

  /** RenderUtil.drawTexturedRect（白色、开混合、关 alpha 测试）。 */
   private static void drawTexturedRect(float x, float y, float width, float height, Identifier image) {
      GlStateManager.pushMatrix();
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.disableAlpha();
      RenderUtil.bindTexture(image);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      Gui.drawModalRectWithCustomSizedTexture(x, y, 0.0F, 0.0F, width, height, width, height);
      GlStateManager.enableAlpha();
      GlStateManager.disableBlend();
      GlStateManager.popMatrix();
   }
}
