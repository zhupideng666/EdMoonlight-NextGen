package wtf.moonlight.gui.notification;

import java.awt.Color;
import java.util.IdentityHashMap;
import java.util.Map;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.font.NavenFont;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Naven（moe.ichinomiya.naven.ui.notification）的通知，逐行照搬绘制。
 * 每条通知一对 SmoothAnimationTimer(0)：宽度从右侧滑入，高度为从屏幕底往上的累计高度；到期后两者归零，宽度回到 0 才移除。
 * 字体 siyuan18 = Naven 预渲染的思源黑体字形（NavenFont），文字位置照搬 (6, 7)。
 * 类型对应：OKAY→SUCCESS，INFO→INFO，NOTIFY→WARNING，WARNING（模块关闭）→ERROR。
 * 模块开关的文字用 Naven 的 "X Enabled!" / "X Disabled!"。
 */
final class NavenNotification {
   static final String MODE = "Naven";
   static final float HEIGHT = 24.0F;
   // {width, height}
   private static final Map<Notification, float[]> TIMERS = new IdentityHashMap<>();
   private static long last;

   private NavenNotification() {
   }

   private static NavenFont siyuan18() {
      return NavenFont.cached("siyuan", 18);
   }

   private static String message(Notification notification) {
      if (notification.isToggle()) {
         return notification.getToggleModule() + (notification.getToggleState() ? " Enabled!" : " Disabled!");
      }

      return notification.getDescription();
   }

   static float width(Notification notification) {
      return siyuan18().getStringWidth(message(notification)) + 12;
   }

   private static int levelColor(NotificationType type) {
      return switch (type) {
         case OKAY -> new Color(23, 150, 38, 255).getRGB();
         case INFO -> new Color(23, 22, 38, 255).getRGB();
         case NOTIFY -> new Color(138, 90, 92, 255).getRGB();
         case WARNING -> new Color(148, 42, 43, 255).getRGB();
      };
   }

   /** SmoothAnimationTimer.update（speed 0.4）：每秒走 max(10, |差| * 40) * 0.4。 */
   private static float step(float value, float target, float dt) {
      float add = Math.max(10.0F, Math.abs(value - target) * 40.0F) * 0.4F * dt / 1000.0F;
      return value < target ? Math.min(target, value + add) : Math.max(target, value - add);
   }

   /** shader=true 时只画 Naven 的 EventShader SHADOW 剪影（blur 阶段 Naven 不画）。 */
   static void publish(ScaledResolution sr, boolean shader, boolean blurPass) {
      if (shader && blurPass) {
         return;
      }

      float dt = 0.0F;
      if (!shader) {
         long now = System.currentTimeMillis();
         dt = last == 0L ? 16.0F : Math.min(now - last, 100L);
         last = now;
         TIMERS.keySet().removeIf(n -> !NotificationManager.notifications.contains(n));
      }

      NavenFont font = siyuan18();
      float height = 5.0F;
      for (Notification notification : NotificationManager.notifications) {
         float[] timer = TIMERS.computeIfAbsent(notification, k -> new float[2]);
         float width = width(notification);
         height += HEIGHT;
         if (!shader) {
            boolean expired = notification.isExpired();
            if (expired && timer[0] <= 0.0F) {
               NotificationManager.notifications.remove(notification);
               TIMERS.remove(notification);
               continue;
            }

            timer[0] = step(timer[0], expired ? 0.0F : width, dt);
            timer[1] = step(timer[1], expired ? 0.0F : height, dt);
         }

         GlStateManager.pushMatrix();
         GlStateManager.translate(sr.getScaledWidth() - timer[0] + 2.0F, sr.getScaledHeight() - timer[1], 0.0F);
         RenderUtil.drawRoundedRect(2.0F, 4.0F, width, 20.0F, 10.0F, levelColor(notification.getNotificationType()));
         if (!shader) {
            font.drawStringWithShadow(message(notification), 6.0F, 7.0F, 0xFFFFFFFF);
         }

         GlStateManager.popMatrix();
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }
}
