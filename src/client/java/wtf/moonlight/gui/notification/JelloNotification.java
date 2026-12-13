package wtf.moonlight.gui.notification;

import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.jello.JelloDraw;
import wtf.moonlight.gui.jello.JelloTheme;
import wtf.moonlight.module.impl.display.NotificationHud;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Sigma 5 Jello 的通知（Sigma-CN managers/NotificationManager），几何按 Sigma 像素 × 0.5：
 * 340×64 卡片，右下角，距右 10px / 距底 10px，从下往上堆，间距 10px（堆叠高度乘以前面各条的平均进度）。
 * 进出：前 280ms easeOutQuad 进入，最后 200ms easeInQuad 退出；横向位置 = 右边 - 340 × p²。
 * 卡片 rgb(0.14) × (模糊 0.52 / 不模糊 0.93)，四边 1px 黑色 7.5% 细边，可选 10px 圆角与背景模糊。
 * 左侧 54px 图标（类型色圆 + 字母），标题 Light 20、正文 Light 14 白色，从 x = 64 + 10 - 2 起。
 */
final class JelloNotification implements InstanceAccess {
   static final String MODE = "Jello";
   private static final float ANIM = 100.0F;
   private static final float WIDTH = 170.0F;
   private static final float HEIGHT = 32.0F;
   private static final float MARGIN = 5.0F;
   private static final float PAD = 5.0F;

   private JelloNotification() {
   }

   private static NotificationHud hud() {
      return INSTANCE.getModuleManager().getModule(NotificationHud.class);
   }

   private static String title(Notification n) {
      return n.isToggle() ? n.getToggleModule() : n.getTitle();
   }

   private static String text(Notification n) {
      if (n.isToggle()) {
         return n.getToggleState() ? "Enabled" : "Disabled";
      }

      return n.getDescription();
   }

   /** Sigma getAnimation：时间钳在显示时长内；进入 280ms easeOutQuad，最后 200ms easeInQuad。 */
   private static float progress(Notification n) {
      float shown = n.getTime();
      float t = Math.min((float)(System.currentTimeMillis() - n.getTimerUtil().lastMS), shown);
      if (n.isExpired()) {
         t = shown;
      }

      if (t < ANIM * 2.0F * 1.4F) {
         return JelloDraw.easeOutQuad(t / (ANIM * 2.0F * 1.4F));
      }

      return t > shown - ANIM * 2.0F ? JelloDraw.easeInQuad((shown - t) / (ANIM * 2.0F)) : 1.0F;
   }

   private static float average(List<Notification> list, int count) {
      if (count <= 0) {
         return 0.0F;
      }

      float sum = 0.0F;
      for (int i = 0; i < count; i++) {
         sum += progress(list.get(i));
      }

      return sum / count;
   }

   private static int color(NotificationType type) {
      return switch (type) {
         case OKAY -> 0xFF6DCE27;
         case INFO -> 0xFF3FA9F5;
         case NOTIFY -> 0xFFF2C14E;
         case WARNING -> 0xFFE05A5A;
      };
   }

   private static String glyph(NotificationType type) {
      return switch (type) {
         case OKAY -> "✓";
         case INFO -> "i";
         case NOTIFY -> "!";
         case WARNING -> "×";
      };
   }

   static void publish(ScaledResolution sr, boolean shader) {
      if (shader) {
         return;
      }

      NotificationHud hud = hud();
      boolean blur = hud.jelloBlur.get();
      float radius = hud.jelloRounded.get() ? 5.0F : 0.0F;
      FontRenderer titleFont = JelloTheme.light(20.0F);
      FontRenderer textFont = JelloTheme.light(14.0F);
      List<Notification> list = new ArrayList<>(NotificationManager.notifications);
      for (int i = 0; i < list.size(); i++) {
         Notification n = list.get(i);
         float p = progress(n);
         if (p <= 0.0F) {
            continue;
         }

         float avg = average(list, i);
         float x = sr.getScaledWidth() - MARGIN - WIDTH * p * p;
         float y = sr.getScaledHeight() - HEIGHT - MARGIN - i * (HEIGHT * avg + PAD * avg);
         float a = Math.min(1.0F, p);
         if (blur) {
            Draw2D.blur(x, y, WIDTH, HEIGHT, radius, a);
         }

         Draw2D.round(x, y, WIDTH, HEIGHT, radius, JelloTheme.withAlpha(0x242424, a * (blur ? 0.52F : 0.93F)));
         Draw2D.roundOutline(x, y, WIDTH, HEIGHT, radius, 0.5F, JelloTheme.withAlpha(0x000000, Math.min(p * 0.075F, 1.0F)));
  // 图标：54px 方块位置（x + 5, y + 5），类型色圆 + 白色字母
         float icon = HEIGHT - PAD;
         float cx = x + PAD / 2.0F + icon / 2.0F;
         float cy = y + PAD / 2.0F + icon / 2.0F;
         int c = color(n.getNotificationType());
         Draw2D.circle(cx, cy, icon * 0.36F, JelloTheme.alpha(c, a));
         FontRenderer glyphFont = JelloTheme.medium(22.0F);
         String g = glyph(n.getNotificationType());
         JelloDraw.text(glyphFont, g, cx - glyphFont.getStringWidth(g) / 2.0F, cy - glyphFont.getHeight() / 2.0F, JelloTheme.alpha(0xFFFFFFFF, a));
         float tx = x + HEIGHT + PAD - 1.0F;
         Draw2D.pushClip(x, y, WIDTH - PAD / 2.0F, HEIGHT, radius);
         try {
            JelloDraw.text(titleFont, title(n), tx, y + PAD, JelloTheme.alpha(0xFFFFFFFF, a));
            JelloDraw.text(textFont, text(n), tx, y + PAD + titleFont.getHeight(), JelloTheme.alpha(0xFFFFFFFF, a));
         } finally {
            Draw2D.popClip();
         }
      }

      NotificationManager.notifications.removeIf(n -> n.isExpired() && progress(n) <= 0.0F);
   }
}
