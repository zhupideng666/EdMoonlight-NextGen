package wtf.moonlight.gui.notification;

import java.awt.Color;
import java.util.Iterator;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.ChatFormatting;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.HudIcon;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.ScaledResolution;
import static wtf.moonlight.util.render.animations.Ease.easeOutCubic;
import static wtf.moonlight.util.render.ColorUtil.interpolateColorC;
import static wtf.moonlight.util.render.ColorUtil.applyOpacity;
import static wtf.moonlight.util.render.MoonDraw.textOffset;

/**
 * "Moonlight" 通知：与 Inventory HUD / Keybinds 卡片同一套视觉。
 *
 * <pre>
 *  ┌────────────────────────────────────┐
 *  │ [◉]  Title  ( ●)  │  ← 模块开关通知右侧是滑动开关
 *  │  Description  │
 *  │  ▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬░░░░░░  │  ← 剩余时间
 *  └────────────────────────────────────┘
 * </pre>
 *
 * 右下角往上堆，最新的在最下面。进场：从右侧滑入 + 淡入（easeOutQuint）；离场：滑出 + 淡出，
 * 占位高度同时收起，上面的卡片平滑落下。开关通知的旋钮从旧状态滑到新状态，轨道颜色同时过渡。
 * 背景色跟随 Interface，类型色用 NotificationManager.typeTint；模糊/阴影遮罩用上一帧算好的位置。
 */
final class MoonlightNotification implements InstanceAccess {
   static final String MODE = "Moonlight";

   static final float HEIGHT = 32.0F;
   private static final float MIN_WIDTH = 140.0F;
   private static final float RADIUS = 6.0F;
   private static final float PAD = 6.0F;
   private static final float BADGE = 20.0F;
   private static final float TEXT_X = PAD + BADGE + 7.0F;
   private static final float SPACING = 4.0F;
   private static final float MARGIN_X = 6.0F;
   private static final float MARGIN_Y = 18.0F;
   private static final float SWITCH_W = 17.0F;
   private static final float SWITCH_H = 9.0F;

   private static final float ENTER_MS = 320.0F;
   private static final float EXIT_MS = 240.0F;
  /** 纵向跟随的时间常数（毫秒）。 */
   private static final float FOLLOW_TAU = 70.0F;
  /** 开关旋钮在进场后多久开始滑、滑多久。 */
   private static final float SWITCH_DELAY = 120.0F;
   private static final float SWITCH_MS = 280.0F;

   private static final float TITLE_SIZE = 15.0F;
   private static final float DESC_SIZE = 13.0F;

   private static final Map<Notification, State> STATES = new IdentityHashMap<>();
   private static long lastFrame;

   private static final class State {
  /** 0..1 线性进度；进场时增加，离场时减少。 */
      float appear;
  /** 当前绘制的底边 y（相对屏幕底）；NaN = 还没定位。 */
      float bottom = Float.NaN;
  // 上一帧的绘制结果，给遮罩阶段用
      float x;
      float y;
      float w;
      float alpha;
   }

   private MoonlightNotification() {
   }

  // ---------------------------------------------------------------- 文案

   private static String title(Notification n) {
      return n.isToggle() ? n.getToggleModule() : ChatFormatting.stripFormatting(n.getTitle());
   }

   private static String description(Notification n) {
      if (n.isToggle()) {
         return n.getToggleState() ? "Enabled" : "Disabled";
      }

      return ChatFormatting.stripFormatting(n.getDescription());
   }

   static float width(Notification n) {
      float text = Math.max(
         Fonts.interSemiBold.get(TITLE_SIZE).getStringWidth(title(n)), Fonts.interRegular.get(DESC_SIZE).getStringWidth(description(n))
      );
      float extra = n.isToggle() ? SWITCH_W + 10.0F : 0.0F;
      return Math.max(MIN_WIDTH, TEXT_X + text + extra + PAD + 4.0F);
   }

  // ---------------------------------------------------------------- 绘制

   static void publish(ScaledResolution sr, boolean shader, boolean blurPass) {
      Interface setting = INSTANCE.getModuleManager().getModule(Interface.class);
      if (shader) {
         drawMasks(setting, blurPass);
         return;
      }

      long now = System.currentTimeMillis();
      float dt = lastFrame == 0L ? 0.0F : Math.min(100.0F, now - lastFrame);
      lastFrame = now;
      STATES.keySet().removeIf(n -> !NotificationManager.notifications.contains(n));

      float sw = sr.getScaledWidth();
      float sh = sr.getScaledHeight();
      float stack = 0.0F;
      Iterator<Notification> it = NotificationManager.notifications.descendingIterator();
      while (it.hasNext()) {
         Notification n = it.next();
         State s = STATES.computeIfAbsent(n, k -> new State());
         boolean leaving = n.isExpired();
         s.appear = leaving ? Math.max(0.0F, s.appear - dt / EXIT_MS) : Math.min(1.0F, s.appear + dt / ENTER_MS);

         float target = stack;
         s.bottom = Float.isNaN(s.bottom) ? target : s.bottom + (target - s.bottom) * (1.0F - (float)Math.exp(-dt / FOLLOW_TAU));
         float slide = leaving ? easeInCubic(s.appear) : easeOutQuint(s.appear);
         stack += (HEIGHT + SPACING) * (leaving ? easeOutCubic(s.appear) : easeOutQuint(s.appear));

         float w = width(n);
         s.w = w;
         s.x = sw - MARGIN_X - w + (1.0F - slide) * (w + MARGIN_X + 4.0F);
         s.y = sh - MARGIN_Y - HEIGHT - s.bottom;
         s.alpha = leaving ? s.appear : Math.min(1.0F, s.appear * 1.6F);
         if (s.alpha > 0.01F) {
            drawCard(n, s, setting);
         }
      }

      NotificationManager.notifications.removeIf(n -> {
         State s = STATES.get(n);
         return s != null && n.isExpired() && s.appear <= 0.0F;
      });
      if (NotificationManager.notifications.isEmpty()) {
         lastFrame = 0L;
      }
   }

   private static void drawCard(Notification n, State s, Interface setting) {
      float a = s.alpha;
      float x = s.x;
      float y = s.y;
      float w = s.w;
      int tint = NotificationManager.typeTint(n.getNotificationType());
      long age = n.getTimerUtil().getTime();

      RoundedUtil.drawRound(x, y, w, HEIGHT, RADIUS, applyOpacity(new Color(setting.bgColor(), true), a));

  // 图标徽章：类型色低透明底 + 图标（不画顶边高光：0.6px 细线在半透明底上会断续发虚）
      float bx = x + PAD;
      float by = y + (HEIGHT - BADGE) / 2.0F;
      RoundedUtil.drawRound(bx, by, BADGE, BADGE, 5.0F, applyOpacity(new Color(tint), a * 0.16F));

  // 剩余时间条（标题列下方，左对齐收缩）
      float barX = x + TEXT_X;
      float barW = w - TEXT_X - PAD - 4.0F;
      float barY = y + HEIGHT - 5.0F;
      float remain = n.getTime() <= 0.0F ? 0.0F : Math.max(0.0F, 1.0F - age / n.getTime());
      RoundedUtil.drawRound(barX, barY, barW, 1.0F, 0.5F, applyOpacity(Color.WHITE, a * 0.07F));
      if (barW * remain > 1.0F) {
         RoundedUtil.drawRound(barX, barY, barW * remain, 1.0F, 0.5F, applyOpacity(new Color(tint), a * 0.75F));
      }

      if (n.isToggle()) {
         drawSwitch(x + w - PAD - 4.0F - SWITCH_W, y + HEIGHT / 2.0F - SWITCH_H / 2.0F - 1.0F, n.getToggleState(), age, tint, a);
      }

  // 字体渲染器把接近 0 的 alpha 当作不透明，低透明度时不画文字和图标
      if (a < 0.15F) {
         return;
      }

      HudIcon.draw(HudIcon.of(n.getNotificationType()), bx + BADGE / 2.0F, by + BADGE / 2.0F, 10.0F, applyOpacity(new Color(tint), a).getRGB());
      FontRenderer titleFont = Fonts.interSemiBold.get(TITLE_SIZE);
      FontRenderer descFont = Fonts.interRegular.get(DESC_SIZE);
      titleFont.drawStringNoFormat(title(n), x + TEXT_X, y + 9.5F + textOffset(TITLE_SIZE), applyOpacity(Color.WHITE, a).getRGB());
      Color descColor = n.isToggle() ? new Color(tint) : Color.WHITE;
      descFont.drawStringNoFormat(description(n), x + TEXT_X, y + 19.0F + textOffset(DESC_SIZE), applyOpacity(descColor, a * (n.isToggle() ? 0.95F : 0.6F)).getRGB());
   }

  /** 滑动开关：旋钮从旧状态滑到新状态，轨道从灰过渡到类型色（关闭时反向）。 */
   private static void drawSwitch(float sx, float sy, boolean on, long age, int tint, float a) {
      float t = Math.max(0.0F, Math.min(1.0F, (age - SWITCH_DELAY) / SWITCH_MS));
      float e = easeOutBackSoft(t);
      float lit = on ? Math.min(1.0F, e) : 1.0F - Math.min(1.0F, e);

      Color off = new Color(255, 255, 255, 34);
  // 轨道“开”色固定用 OKAY 绿：关闭通知从绿褪成灰，开启通知从灰亮成绿
      Color onColor = new Color(NotificationManager.typeTint(NotificationType.OKAY) & 0xFFFFFF | 0xB0000000, true);
      RoundedUtil.drawRound(sx, sy, SWITCH_W, SWITCH_H, SWITCH_H / 2.0F, applyOpacity(interpolateColorC(off, onColor, lit), a));

      float knob = SWITCH_H - 3.0F;
      float travel = SWITCH_W - knob - 3.0F;
      float pos = on ? e : 1.0F - e;
      float kx = sx + 1.5F + travel * pos;
      RoundedUtil.drawRound(kx, sy + 1.5F, knob, knob, knob / 2.0F, applyOpacity(Color.WHITE, a * (0.75F + 0.25F * lit)));
   }

   private static void drawMasks(Interface setting, boolean blurPass) {
      for (Notification n : NotificationManager.notifications) {
         State s = STATES.get(n);
         if (s == null || s.alpha <= 0.02F) {
            continue;
         }

         if (blurPass) {
            if (s.alpha > 0.5F) {
               RoundedUtil.drawRound(s.x, s.y, s.w, HEIGHT, RADIUS, Color.WHITE);
            }
         } else {
            RoundedUtil.drawRound(s.x, s.y, s.w, HEIGHT, RADIUS, applyOpacity(new Color(setting.bgColor(), true), s.alpha));
         }
      }
   }

  // ---------------------------------------------------------------- 工具

   private static float easeOutQuint(float t) {
      float u = 1.0F - t;
      return 1.0F - u * u * u * u * u;
   }

   private static float easeInCubic(float t) {
      return t * t * t;
   }

  /** 轻微回弹（超出约 6%）。 */
   private static float easeOutBackSoft(float t) {
      float c1 = 0.9F;
      float c3 = c1 + 1.0F;
      float u = t - 1.0F;
      return 1.0F + c3 * u * u * u + c1 * u * u;
   }

}
