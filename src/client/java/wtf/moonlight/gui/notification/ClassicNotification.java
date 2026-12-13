// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.notification;



import java.awt.Color;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.render.ColorUtil;

/**
 * Classic的通知样式，按同样的绘制顺序实现绘制。
 * 字体 arial20 = Fonts.classic 20，icontestFont35 = Fonts.classicIcon 35（icont.ttf）。
 * 类型对应：OKAY→SUCCESS(A)，WARNING（模块关闭，红）→DISABLE(B)，INFO→INFO(C)，NOTIFY（黄）→WARNING(D)。
 */
final class ClassicNotification {
   static final String MODE = "Lettuce (Classic)";
   static final float HEIGHT = 23.0F;

   private ClassicNotification() {
   }

   private static FontRenderer arial20() {
      return Fonts.classic.get(20.0F);
   }

   private static FontRenderer icon35() {
      return Fonts.classicIcon.get(35.0F);
   }

  // HUD.drawNotifications：notificationWidth = arial20.getStringWidth(description) + 25
   static float width(Notification notification) {
      return arial20().getStringWidth(notification.getDescription()) + 25;
   }

   private static Color typeColor(NotificationType type) {
      return switch (type) {
         case OKAY -> new Color(20, 250, 90);
         case WARNING -> new Color(255, 30, 30);
         case INFO -> Color.WHITE;
         case NOTIFY -> Color.YELLOW;
      };
   }

   private static String typeIcon(NotificationType type) {
      return switch (type) {
         case OKAY -> "A";
         case WARNING -> "B";
         case INFO -> "C";
         case NOTIFY -> "D";
      };
   }

   private static float percentage(Notification notification) {
      return Math.min((float)notification.getTimerUtil().getTime() / notification.getTime(), 1.0F);
   }

   static void drawLettuce(Notification notification, float x, float y, float width, float height) {
      Color typeColor = typeColor(notification.getNotificationType());
  // Classic 的 applyOpacity 传 70/80 会被夹到 1，等于不透明
      Color color = ColorUtil.applyOpacity(ColorUtil.interpolateColorC(Color.BLACK, typeColor, 0.65F), 70.0F);
      float percentage = percentage(notification);
      Gui.drawRect(x, y, x + width, y + height, new Color(0, 0, 0, 70).getRGB());
      Gui.drawRect(x, y, x + width * percentage, y + height, color.getRGB());
      Color notificationColor = ColorUtil.applyOpacity(typeColor, 70.0F);
      Color textColor = ColorUtil.applyOpacity(Color.WHITE, 80.0F);
      String icon = typeIcon(notification.getNotificationType());
      icon35().drawString(icon, x + 3.0F, y + icon35().getMiddleOfBox(height), notificationColor.getRGB());
      arial20().drawString(notification.getDescription(), x + 2.8F + icon35().getStringWidth(icon) + 2.0F, y + 8.0F, textColor.getRGB());
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   static void blurLettuce(Notification notification, float x, float y, float width, float height, boolean glow) {
      Color color = ColorUtil.applyOpacity(
         ColorUtil.interpolateColorC(Color.BLACK, typeColor(notification.getNotificationType()), glow ? 0.65F : 0.0F), 70.0F
      );
      float percentage = percentage(notification);
      Gui.drawRect(x, y, x + width, y + height, Color.BLACK.getRGB());
      Gui.drawRect(x, y, x + width * percentage, y + height, color.getRGB());
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }
}
