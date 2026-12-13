// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.awt.Color;
import java.util.ArrayList;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;

/**
 * Classic按同样的绘制顺序实现，作为 Coordinates 实例的 Style。
 * 原版以 UiModule 的 posX/posY 为原点，这里换成实例本地坐标 (0, 0)；arial16/18 = Fonts.classic。
 */
final class ClassicInfo {
   private static final Minecraft mc = Minecraft.getInstance();

   private ClassicInfo() {
   }

   private static FontRenderer arial(float size) {
      return Fonts.classic.get(size);
   }

   static float[] size(String style) {
      if (style.equals("Debug (Classic)")) {
         return new float[]{120.0F, 200.0F};
      }

      FontRenderer f18 = arial(18.0F);
      if (mc.player == null) {
         return new float[]{100.0F, f18.getHeight() * 2 + 2};
      }

      float xyz = f18.getStringWidth("X: " + (int)mc.player.getX() + " ")
         + f18.getStringWidth("Y: " + (int)mc.player.getY() + " ")
         + f18.getStringWidth("Z: " + (int)mc.player.getZ());
      float fps = f18.getStringWidth("Fps: " + mc.getFps());
      return new float[]{Math.max(xyz, fps), f18.getHeight() * 2 + 2};
   }

   static void draw(String style) {
      if (mc.player == null) {
         return;
      }

      if (style.equals("Debug (Classic)")) {
         debug();
      } else {
         information();
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /** Information.onRender2D：上行 Fps，下行 XYZ（原版 XYZ 在 posY + 12，Fps 往上一行；这里让 Fps 行落在 y = 0）。 */
   private static void information() {
      FontRenderer f18 = arial(18.0F);
      double positionX = 0.0;
      double positionY = f18.getHeight() + 2.0;
      ArrayList<Integer> positionLongList = new ArrayList<>();
      positionLongList.add(f18.getStringWidth("X: " + (int)mc.player.getX() + " "));
      positionLongList.add(f18.getStringWidth("Y: " + (int)mc.player.getY() + " "));
      positionLongList.add(f18.getStringWidth("Z: " + (int)mc.player.getZ() + " "));
      int mainTextColor = new Color(160, 160, 160).getRGB();
      f18.drawStringWithShadow("X", positionX, positionY, mainTextColor);
      f18.drawStringWithShadow(": " + (int)mc.player.getX(), positionX + f18.getStringWidth("X"), positionY, Color.white.getRGB());
      f18.drawStringWithShadow("Y", positionX + positionLongList.get(0), positionY, mainTextColor);
      f18.drawStringWithShadow(": " + (int)mc.player.getY(), positionX + f18.getStringWidth("Y") + positionLongList.get(0), positionY, Color.white.getRGB());
      f18.drawStringWithShadow("Z", positionX + positionLongList.get(1) + positionLongList.get(0), positionY, mainTextColor);
      f18.drawStringWithShadow(
         ": " + (int)mc.player.getZ(), positionX + f18.getStringWidth("Z") + positionLongList.get(1) + positionLongList.get(0), positionY, Color.white.getRGB()
      );
      positionY -= f18.getHeight() + 2.0;
      f18.drawStringWithShadow("Fps", positionX, positionY, new Color(160, 160, 160).getRGB());
      f18.drawStringWithShadow(": " + mc.getFps(), positionX + f18.getStringWidth("Fps"), positionY, Color.white.getRGB());
   }

  /** Debug.onRender2D：120x200 半透明底板 + 7 行玩家状态。 */
   private static void debug() {
      LocalPlayer player = mc.player;
      double x = 0.0;
      double y = 0.0;
      FontRenderer a16 = arial(16.0F);
  // RenderUtil.drawRect(x, y, x + 120, y + 200)
      Gui.drawRect(x, y, x + 120.0, y + 200.0, new Color(20, 20, 20, 180).getRGB());
      x += 5.0;
      y -= 5.0;
      int white = new Color(255, 255, 255).getRGB();
      a16.drawStringWithShadow("Health: " + toFloat(player.getHealth()), x, y += 10.0, white);
      a16.drawStringWithShadow("X:" + toFloat(player.getX()) + " Y:" + toFloat(player.getY()) + " Z:" + toFloat(player.getZ()), x, y += 10.0, white);
      a16.drawStringWithShadow("Motion X:" + toDouble(player.getDeltaMovement().x) + " Y:" + toDouble(player.getDeltaMovement().y) + " Z:" + toDouble(player.getDeltaMovement().z), x, y += 10.0, white);
      a16.drawStringWithShadow("Hurt Time: " + player.hurtTime, x, y += 10.0, white);
      a16.drawStringWithShadow("Hurt ResistantTime Time: " + player.invulnerableTime, x, y += 10.0, white);
      a16.drawStringWithShadow("Yaw: " + toFloat(player.yRot) + " Pitch" + toFloat(player.xRot), x, y += 10.0, white);
      a16.drawStringWithShadow("Head: " + toFloat(player.yHeadRot) + " Body: " + toFloat(player.yBodyRot), x, y += 10.0, white);
   }

   private static float toFloat(double value) {
      return (int)value + (int)(value * 10.0) % 10 / 10.0F;
   }

   private static float toDouble(double value) {
      return (int)value + (int)(value * 100.0) % 100 / 100.0F;
   }
}
