package wtf.moonlight.gui.notification;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.remix.RemixHud;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Remix (NTE 1.0-SNAPSHOT) 的两种通知，照搬 cn.remix.module.impl.render.Notification：
 * - "Fuliki"：15 高圆角 5 的 30% 黑底胶囊、右端 15×15 类型色方块里放图标（✓ i ! ×），旧的在上，从右侧滑入；
 *   时长 220ms 进 + 2s + 220ms 出，堆叠步长 20。
 * - "Xylitol (Remix)"：23 高半透明黑底、类型色（黑色混 65%）进度条 2 秒走满、左侧图标 + 文字，新的在上；
 *   200ms 滑入、2 秒后滑出，堆叠步长 26。
 * 都从右上角（屏幕高 2% 处）往下排，按 Remix 的寿命自己移除。
 */
final class RemixNotification {
   static final String FULIKI = "Fuliki";
   static final String XYLITOL = "Xylitol (Remix)";
   private static final Map<Notification, Long> CREATED = new IdentityHashMap<>();
   private static final String[] ICON = {"✓", "i", "!", "×"};
   private static final int[] TYPE_COLOR = {0xC841FC41, 0xC87FAED2, 0xC8FFFF5E, 0xC8E2574C};

   private RemixNotification() {
   }

   static boolean is(String mode) {
      return FULIKI.equals(mode) || XYLITOL.equals(mode);
   }

   private static String text(Notification n) {
      if (n.isToggle()) {
         return n.getToggleModule() + (n.getToggleState() ? " Enabled" : " Disabled");
      }

      String d = n.getDescription();
      String t = n.getTitle();
      return t == null || t.isBlank() || t.equals(d) ? d : t + ": " + d;
   }

   /** Remix NotificationType：SUCCESS ✓ / NOTIFY i / WARRING ! / FAILED ×。 */
   private static int kind(Notification n) {
      if (n.isToggle()) {
         return n.getToggleState() ? 0 : 3;
      }

      return switch (n.getNotificationType()) {
         case OKAY -> 0;
         case INFO -> 1;
         case NOTIFY -> 2;
         case WARNING -> 3;
      };
   }

   private static long animTime(boolean xylitol) {
      return xylitol ? 200L : 220L;
   }

   private static long lifetime(boolean xylitol) {
      return xylitol ? 2000L + animTime(true) : animTime(false) + 2000L + animTime(false);
   }

   private static float alphaAt(long age, boolean xylitol) {
      long anim = animTime(xylitol);
      if (age < anim) {
         return Math.clamp((float)age / anim, 0.0F, 1.0F);
      }

      long exitStart = xylitol ? 2000L : anim + 2000L;
      return age > exitStart ? Math.clamp((float)(lifetime(xylitol) - age) / anim, 0.0F, 1.0F) : 1.0F;
   }

   private static float output(long age, boolean xylitol) {
      float inv = 1.0F - alphaAt(age, xylitol);
      return 1.0F - inv * inv * inv;
   }

   static void publish(ScaledResolution sr, boolean shader, String mode) {
      if (shader) {
         return;
      }

      boolean xylitol = XYLITOL.equals(mode);
      long now = System.currentTimeMillis();
      CREATED.keySet().removeIf(n -> !NotificationManager.notifications.contains(n));
      List<Notification> live = new ArrayList<>();
      for (Notification n : NotificationManager.notifications) {
         long created = CREATED.computeIfAbsent(n, k -> now);
         if (now - created >= lifetime(xylitol)) {
            NotificationManager.notifications.remove(n);
            CREATED.remove(n);
         } else {
            live.add(n);
         }
      }

      float right = sr.getScaledWidth();
      float y = sr.getScaledHeight() * 0.02F;
      // 右上角已有 ArrayList 时排到它下面，不叠在一起
      wtf.moonlight.module.impl.display.ArrayListMod list = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.ArrayListMod.class);
      if (list != null && list.isEnabled() && list.lastListHeight > 0.0F && list.lastListHeight < sr.getScaledHeight() * 0.6F) {
         y = Math.max(y, list.lastListTop + list.lastListHeight + 4.0F);
      }
      if (xylitol) {
         FontRenderer textFont = RemixHud.font(18.0F);
         FontRenderer iconFont = RemixHud.bold(20.0F);
         for (int i = live.size() - 1; i >= 0; i--) {
            Notification n = live.get(i);
            long age = now - CREATED.get(n);
            float out = output(age, true);
            String text = text(n);
            float w = textFont.getStringWidth(text) + 25.0F;
            float push = Math.clamp((float)age / 2000.0F, 0.0F, 1.0F);
            drawXylitol(textFont, iconFont, right - w * out, y, w, text, kind(n), push);
            y += 26.0F * out;
         }
      } else {
         FontRenderer textFont = RemixHud.bold(16.0F);
         FontRenderer iconFont = RemixHud.bold(18.0F);
         for (Notification n : live) {
            long age = now - CREATED.get(n);
            float out = output(age, false);
            String text = text(n);
            float w = Math.max(80.0F, textFont.getStringWidth(text) + 15.0F + 9.0F);
            float x = right - w + (w + 5.0F) * (1.0F - out);
            drawFuliki(textFont, iconFont, x, y, w, text, kind(n), out);
            y += 20.0F * out;
         }
      }
   }

   private static void drawFuliki(FontRenderer textFont, FontRenderer iconFont, float x, float y, float w, String text, int kind, float alpha) {
      int background = RemixHud.alpha(0xFF000000, 0.3F * alpha);
      int typeColor = RemixHud.alpha(TYPE_COLOR[kind], alpha);
      int foreground = RemixHud.alpha(0xFFFFFFFF, 0.9F * alpha);
      Draw2D.round(x, y, w, 15.0F, 5.0F, background);
      Draw2D.round(x + w - 15.0F, y, 15.0F, 15.0F, 5.0F, typeColor);
      RemixHud.text(textFont, text, x + 4.0F, y + (15.0F - textFont.getHeight()) * 0.5F, foreground);
      String icon = ICON[kind];
      float iconW = iconFont.getStringWidth(icon);
      RemixHud.text(iconFont, icon, x + w - (15.0F + iconW) * 0.5F, y + (15.0F - iconFont.getHeight()) * 0.5F, foreground);
   }

   private static void drawXylitol(FontRenderer textFont, FontRenderer iconFont, float x, float y, float w, String text, int kind, float push) {
      int state = kind == 0 ? 0xFF14FA5A : kind == 3 ? 0xFFFF1E1E : TYPE_COLOR[kind] | 0xFF000000;
      int mixed = mix(0xFF000000, state, 0.65F);
      RenderUtil.drawRect(x, y, w, 23.0F, 0x46000000);
      RenderUtil.drawRect(x, y, w * push, 23.0F, RemixHud.alpha(mixed, 0.7F));
      String icon = ICON[kind];
      float iconW = iconFont.getStringWidth(icon);
      RemixHud.text(iconFont, icon, x + 3.0F, y + (23.0F - iconFont.getHeight()) * 0.5F, RemixHud.alpha(state, 0.7F));
      RemixHud.text(textFont, text, x + 5.0F + iconW, y + (23.0F - textFont.getHeight()) * 0.5F, 0xCCFFFFFF);
   }

   private static int mix(int a, int b, float t) {
      int ar = a >> 16 & 255;
      int ag = a >> 8 & 255;
      int ab = a & 255;
      int br = b >> 16 & 255;
      int bg = b >> 8 & 255;
      int bb = b & 255;
      return 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
   }
}
