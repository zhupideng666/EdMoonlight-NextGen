package wtf.moonlight.gui.notification;

import java.awt.Color;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.legacy.GlStateManager;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.StencilUtil;

/**
 * Edge 的通知 = OneConfig 的 Notifications / internal.utils.Notification（Edge 的 Notification 模块只是转调它）。
 * 卡片 314 宽、圆角 8、底色 Gray 800，标题 Inter SemiBold 16 / 正文 Inter Regular 12（换行宽 220），底部 5px 进度条 Blue 800 / Blue 500；
 * 滑入 250ms（EaseInOutQuad）→ 停留 → 滑出 250ms，位置变化 250ms。坐标是 OneConfig 的窗口像素 / getNotificationScaleFactor，这里换算到 GUI 单位。
 * 图标为 OneConfig SVG（NotificationEnabled/Disabled、InfoArrow、Warning、Error）栅格化成的 PNG。
 * 文字：模块开关为 Edge Module 里的 "Module" / "Toggled X on." / "Toggled X off."。没有阴影/模糊阶段。
 */
final class EdgeNotification implements InstanceAccess {
   static final String MODE = "Edge";
   private static final float CARD_W = 314.0F;
   private static final float TEXT_W = 220.0F;
   private static final Color GRAY_800 = new Color(21, 22, 23);
   private static final Color PRIMARY_800 = new Color(13, 51, 128);
   private static final Color PRIMARY_500 = new Color(25, 103, 255);
   private static final Map<Notification, State> STATES = new IdentityHashMap<>();

   private EdgeNotification() {
   }

   private static final class State {
      final long created = System.currentTimeMillis();
      long expiredAt = -1L;
      float y = Float.NaN;
      float fromY;
      float toY;
      long moveStart;
   }

  /** 1 个 OneConfig 单位 = 多少 GUI 单位：getNotificationScaleFactor / MC 的 GUI 缩放。 */
   private static float unit(ScaledResolution sr) {
      float w = mc.getWindow().getWidth();
      float h = mc.getWindow().getHeight();
      float scale = Math.min(w / 1920.0F, h / 1080.0F);
      if (scale < 1.0F) {
         scale = Math.min(Math.min(1.0F, w / 1280.0F), Math.min(1.0F, h / 800.0F));
      }

      scale = (float)(Math.floor(scale / 0.05F) * 0.05F);
      return Math.max(0.05F, scale) / sr.getScaleFactor();
   }

   private static ScaledResolution sr() {
      return new ScaledResolution(mc);
   }

  /** OneConfig 字号（像素）→ Moonlight 字号（AWT 字号 = 2 × GUI 像素）；取 0.5 档避免缓存太多字号。 */
   private static FontRenderer font(Fonts family, float ocSize, float unit) {
      return family.get(Math.max(4.0F, Math.round(ocSize * unit * 4.0F) / 2.0F));
   }

   private static String title(Notification n) {
      return n.isToggle() ? "Module" : ChatFormatting.stripFormatting(n.getTitle());
   }

   private static String message(Notification n) {
      if (n.isToggle()) {
         return "Toggled " + n.getToggleModule() + (n.getToggleState() ? " on." : " off.");
      }

      return ChatFormatting.stripFormatting(n.getDescription());
   }

   private static Identifier icon(Notification n) {
      String name;
      if (n.isToggle()) {
         name = n.getToggleState() ? "enabled" : "disabled";
      } else {
         name = switch (n.getNotificationType()) {
            case OKAY -> "enabled";
            case INFO -> "info";
            case NOTIFY -> "warning";
            case WARNING -> "error";
         };
      }

      return Client.id("texture/edge/" + name + ".png");
   }

  /** nvgTextBox 按单词换行。 */
   private static List<String> wrap(FontRenderer f, String text, float max) {
      List<String> lines = new ArrayList<>();
      StringBuilder line = new StringBuilder();
      for (String word : text.split(" ")) {
         String next = line.length() == 0 ? word : line + " " + word;
         if (line.length() > 0 && f.getStringWidth(next) > max) {
            lines.add(line.toString());
            line = new StringBuilder(word);
         } else {
            line = new StringBuilder(next);
         }
      }

      if (line.length() > 0 || lines.isEmpty()) {
         lines.add(line.toString());
      }

      return lines;
   }

  /**
  * NanoVG NVG_ALIGN_MIDDLE: the line's middle (half way between ascender and descender) at {@code y}. For Inter that is
  * 0.3635 em above the baseline (ascender 0.969, descender 0.242). Returns the y to pass to drawString.
  */
   private static float middleY(FontRenderer f, float y) {
      float em = f.getSize() / 2.0F;
      return y + 0.3635F * em - f.baselineDrop();
   }

  /** 正文一行的高度（OneConfig 单位）：Inter 12px 的行高约 14.5。 */
   private static final float LINE = 14.5F;

   private static float cardHeight(Notification n, float unit) {
      FontRenderer body = font(Fonts.interRegular, 12.0F, unit);
      int lines = wrap(body, message(n), TEXT_W * unit).size();
      return 68.0F + LINE * lines + 5.0F;
   }

   static float width(Notification n) {
      return CARD_W * unit(sr());
   }

   static float height(Notification n) {
      float u = unit(sr());
      return cardHeight(n, u) * u;
   }

   private static float easeInOutQuad(float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      return t < 0.5F ? 2.0F * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 2.0) / 2.0F;
   }

   static void publish(ScaledResolution sr, boolean shader) {
      if (shader) {
         return;
      }

      STATES.keySet().removeIf(n -> !NotificationManager.notifications.contains(n));
      float unit = unit(sr);
      long now = System.currentTimeMillis();
      float screenW = sr.getScaledWidth() / unit;
      float screenH = sr.getScaledHeight() / unit;
      float desired = -16.0F;
      GlStateManager.pushMatrix();
      GlStateManager.scale(unit, unit, 1.0F);
      for (Notification n : NotificationManager.notifications) {
         State s = STATES.computeIfAbsent(n, k -> new State());
         if (n.isExpired() && s.expiredAt < 0L) {
            s.expiredAt = now;
         }

  // 进 250ms → 停留 → 出 250ms
         float slide;
         if (s.expiredAt >= 0L) {
            float t = (now - s.expiredAt) / 250.0F;
            if (t >= 1.0F) {
               NotificationManager.notifications.remove(n);
               STATES.remove(n);
               continue;
            }

            slide = 330.0F * (1.0F - easeInOutQuad(t));
         } else {
            slide = 330.0F * easeInOutQuad((now - s.created) / 250.0F);
         }

         if (Float.isNaN(s.y)) {
            s.y = s.fromY = s.toY = desired;
         } else if (s.toY != desired) {
            s.fromY = s.y;
            s.toY = desired;
            s.moveStart = now;
         }

         s.y = s.fromY + (s.toY - s.fromY) * easeInOutQuad((now - s.moveStart) / 250.0F);
         float h = cardHeight(n, unit);
         float x = screenW - slide;
         float y = screenH + s.y - h;
         draw(n, x, y, h, unit, Math.min(1.0F, (float)(now - s.created) / n.getTime()));
         desired -= h + 16.0F;
      }

      GlStateManager.popMatrix();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static void draw(Notification n, float x, float y, float h, float unit, float progress) {
      RoundedUtil.drawRound(x, y, CARD_W, h, 8.0F, GRAY_800);
  // 进度条：卡片底部 5px，裁进圆角里
      StencilUtil.initStencilToWrite();
      RenderUtil.drawRoundedRect(x, y, CARD_W, h, 16.0F, -1);
      StencilUtil.readStencilBuffer(1);
      RenderUtil.drawRect(x, y + h - 5.0F, CARD_W, 5.0F, PRIMARY_800.getRGB());
      if (progress > 0.0F) {
         RenderUtil.drawRect(x, y + h - 5.0F, CARD_W * progress, 5.0F, PRIMARY_500.getRGB());
      }

      StencilUtil.uninitStencilBuffer();
      int titleColor = new Color(255, 255, 255, 204).getRGB();
      int messageColor = new Color(255, 255, 255, 153).getRGB();
      float iconY = y + (h - 5.0F) / 2.0F - 16.0F;
      GlStateManager.enableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 0.8F);
      RenderUtil.drawImage(icon(n), x + 16.0F, iconY, x + 48.0F, iconY + 32.0F, titleColor);
      GlStateManager.resetColor();
  // 字体在 GUI 单位里取字号，画的时候先把 OneConfig 缩放撤掉，免得糊
      float textX = x + 64.0F;
      FontRenderer titleFont = font(Fonts.interSemiBold, 16.0F, unit);
      FontRenderer body = font(Fonts.interRegular, 12.0F, unit);
      GlStateManager.pushMatrix();
      GlStateManager.scale(1.0F / unit, 1.0F / unit, 1.0F);
  // drawText 是 ALIGN_MIDDLE：y 为字形中线
      titleFont.drawString(title(n), textX * unit, middleY(titleFont, (y + 30.0F) * unit), titleColor);
      float lineY = y + 46.0F;
      for (String line : wrap(body, message(n), TEXT_W * unit)) {
         body.drawString(line, textX * unit, middleY(body, lineY * unit), messageColor);
         lineY += LINE;
      }

      GlStateManager.popMatrix();
   }
}
