package wtf.moonlight.gui.notification;

import java.util.IdentityHashMap;
import java.util.Map;
import wtf.moonlight.module.impl.display.FluxHud;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Flux-NG（today.flux.ui.notification）的通知，逐行照搬。
 * 右下角往上堆（起点 = 屏幕底 - 10 - Flux 药水列表高度），30 高的圆角 3 黑底（0x88 + 0x44 描边、背后模糊），
 * verdanab 20 类型色标题 + 0.5px 分隔线 + opensans 18 白字，右上角 icon.ttf 图标（i / h / g）。
 * 横向 smoothAnimation(50, 0.3) 滑入滑出，纵向 400/s 跟随；到期后等纵向停稳才滑出，滑出完才移除。
 * 类型对应：OKAY / INFO → INFO（蓝），NOTIFY → WARNING（黄），WARNING（模块关闭）→ ERROR（红）。
 * 显示时长用 Notification 自己的时长（Flux 固定 2.2s）。
 */
final class FluxNotification {
   static final String MODE = "Flux";
   static final float HEIGHT = 30.0F;
   // {animationX, animationY, lastY}
   private static final Map<Notification, float[]> STATES = new IdentityHashMap<>();

   private FluxNotification() {
   }

   private static String title(Notification n) {
      return n.isToggle() ? "Module" : n.getTitle();
   }

   private static String text(Notification n) {
      if (n.isToggle()) {
         return n.getToggleModule() + (n.getToggleState() ? " Enabled" : " Disabled");
      }

      return n.getDescription();
   }

   static float width(Notification n) {
      return 25.0F + Math.max(FluxHud.opensans(18).getStringWidth(text(n)), FluxHud.verdanab20().getStringWidth(title(n)) + 10);
   }

   private static int color(NotificationType type) {
      return switch (type) {
         case OKAY, INFO -> 0xFF0087D7;
         case NOTIFY -> 0xFFFFBC00;
         case WARNING -> 0xFFF94416;
      };
   }

   private static String icon(NotificationType type) {
      return switch (type) {
         case OKAY, INFO -> "i";
         case NOTIFY -> "h";
         case WARNING -> "g";
      };
   }

   private static boolean finished(Notification n, float[] s) {
      return n.isExpired() && s[1] == s[2];
   }

   /** 只在正常阶段画；模糊在这里直接做（BlurBuffer.blurRoundArea），不走遮罩阶段。 */
   static void publish(ScaledResolution sr, boolean shader) {
      if (shader) {
         return;
      }

      STATES.keySet().removeIf(n -> !NotificationManager.notifications.contains(n));
      wtf.moonlight.module.impl.display.PotionHud potion = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.PotionHud.class);
      float startY = sr.getScaledHeight() - 10.0F - (potion.isEnabled() && potion.mode.is("Flux") ? FluxHud.potionHeight : 0.0F);
      float lastY = startY;
      for (Notification n : NotificationManager.notifications) {
         float[] s = STATES.computeIfAbsent(n, k -> new float[]{0.0F, -1.0F, 0.0F});
         float width = width(n);
         s[2] = lastY;
         s[0] = FluxHud.smooth(s[0], !finished(n, s) ? width + 8.0F : 0.0F, 50.0F, 0.3F);
         s[1] = s[1] == -1.0F ? startY : FluxHud.approach(s[1], startY, 400.0F);
         float left = sr.getScaledWidth() - s[0];
         float top = s[1] - HEIGHT;
         Draw2D.blur(left, top, width, HEIGHT, 3.0F, 1.0F);
         RenderUtil.drawRoundedRect(left, top, width, HEIGHT, 3.0F, 0x88000000, 1.0F, 0x44000000);
         int color = color(n.getNotificationType());
         FluxHud.icon(20).drawString(icon(n.getNotificationType()), left + width - 15.0F, top + 4.0F, color);
         RenderUtil.drawRect(left + 5.0F, top + 15.0F, width - 10.0F, 0.5F, 0xBBFFFFFF);
         FluxHud.verdanab20().drawString(title(n), left + 5.0F, top + 2.0F, color);
         FluxHud.opensans(18).drawString(text(n), left + 5.0F, top + 15.0F, 0xFFFFFFFF);
         startY -= HEIGHT + 3.0F;
      }

      NotificationManager.notifications.removeIf(n -> {
         float[] s = STATES.get(n);
         return s != null && finished(n, s) && s[0] <= 0.0F;
      });
   }
}
