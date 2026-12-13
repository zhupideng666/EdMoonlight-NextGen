package wtf.moonlight.gui.main;

import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.render.engine.Draw2D;
import static wtf.moonlight.util.render.ColorUtil.withAlpha;

/** Small, opt-in surprises confined to the title screen. Uses the shared GUI renderer on every backend. */
final class MenuEasterEggs {
   private static final String SIGNAL = "↑ ↑ ↓ ↓ ← → ← → B A";
   private static final String[] REPLIES = {
      "别戳啦，月球表面已经全是坑了。",
      "收到，地球玩家。这里的延迟是 1.3 秒。",
      "这里没有钻石，只有一点点月光。",
      "你发现了月亮，月亮也发现了你。",
      "月兔今天休假，我替它说声晚上好。",
      "偷偷告诉你：在聊天里输入 .moon 试试。"
   };
   private static final String[] CHRISTMAS_REPLIES = {
      "圣诞快乐！月亮今天也戴上了帽子。",
      "驯鹿刚从月球背面飞过，替你多要了一份礼物。",
      "今晚的雪是月亮撒的，接住一片就算许愿成功。",
      "圣诞老人说：背包满了的话礼物会掉在地上。",
      "月兔在烤姜饼，等会儿给你留一块。"
   };
   private final MenuSecrets secrets = new MenuSecrets();
   private boolean pulsing;
   private long pulseStart;
   private long captionStart;
   private float captionDuration;
   private String title;
   private String message;
   private int replyIndex;

   void reset() {
      this.secrets.reset();
      this.pulsing = false;
      this.message = null;
   }

   void resetInput() {
      this.secrets.reset();
   }

   void tapMoon(long now) {
      this.pulseStart = now;
      this.pulsing = true;
      if (this.secrets.tapMoon(now)) {
         String[] replies = MenuChristmas.active() ? CHRISTMAS_REPLIES : REPLIES;
         this.caption("来自月球的回复", replies[this.replyIndex++ % replies.length], now, 5.5F);
      }
   }

   void keyPressed(int keyCode, long now) {
  // LegacyScreen delivers printable keys twice: keyPressed and charTyped (keyCode == 0).
      if (keyCode == 0) {
         return;
      }
      if (this.secrets.press(key(keyCode), now)) {
         MenuSky.meteorShower();
         this.caption("隐藏成就：向宇宙借一场流星雨", "愿望不用发在公屏，月亮已经收到了。", now, 8.0F);
      }
   }

   void keyReleased(int keyCode) {
      this.secrets.release(key(keyCode));
   }

   private static MenuSecrets.Key key(int keyCode) {
      return switch (keyCode) {
         case Keyboard.KEY_UP -> MenuSecrets.Key.UP;
         case Keyboard.KEY_DOWN -> MenuSecrets.Key.DOWN;
         case Keyboard.KEY_LEFT -> MenuSecrets.Key.LEFT;
         case Keyboard.KEY_RIGHT -> MenuSecrets.Key.RIGHT;
         case Keyboard.KEY_B -> MenuSecrets.Key.B;
         case Keyboard.KEY_A -> MenuSecrets.Key.A;
         case Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT, Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL,
              Keyboard.KEY_LMENU, Keyboard.KEY_RMENU, Keyboard.KEY_LWIN, Keyboard.KEY_RWIN,
              Keyboard.KEY_CAPITAL, Keyboard.KEY_NUMLOCK, Keyboard.KEY_SCROLL -> MenuSecrets.Key.MODIFIER;
         default -> MenuSecrets.Key.OTHER;
      };
   }

   private void caption(String heading, String text, long now, float duration) {
      this.title = heading;
      this.message = text;
      this.captionStart = now;
      this.captionDuration = duration;
   }

   void draw(float cx, float cy, float radius, int width, int height, long now) {
      int progress = this.secrets.progress(now);
      boolean showSignal = progress >= 2;
      if (!this.pulsing && this.message == null && !showSignal) {
         return;
      }
      int accent = MenuStyle.accent().getRGB();
      if (this.pulsing) {
         float pulseProgress = (now - this.pulseStart) / 650_000_000.0F;
         if (pulseProgress >= 1.0F) {
            this.pulsing = false;
         } else {
            float r = radius * (1.02F + 0.32F * pulseProgress);
            Draw2D.circleOutline(cx, cy, r, 1.0F, withAlpha(accent, 0.65F * (1.0F - pulseProgress)));
         }
      }

      if (showSignal) {
         FontRenderer font = Fonts.Medium.get(13.0F);
         int maxWidth = Math.max(1, width - 32);
         String signal = font.trimStringToWidth(SIGNAL, maxWidth);
         float x = (width - font.getStringWidth(signal)) / 2.0F;
         font.drawCenteredString("神秘信号 " + progress + "/10", width / 2.0F, height - 57.0F, withAlpha(accent, 0.9F));
         font.drawString(signal, x, height - 39.0F, 0x668D96AB);
         String received = font.trimStringToWidth(SIGNAL.substring(0, progress * 2 - 1), maxWidth);
         font.drawString(received, x, height - 39.0F, withAlpha(accent, 1.0F));
         return;
      }
      if (this.message == null) {
         return;
      }
      float age = (now - this.captionStart) / 1.0E9F;
      if (age >= this.captionDuration) {
         this.message = null;
         return;
      }
      float opacity = Math.min(1.0F, Math.min(age / 0.25F, (this.captionDuration - age) / 0.7F));
  // FontRenderer treats alpha == 0 as opaque.
      if (opacity < 0.01F) {
         return;
      }
      FontRenderer heading = Fonts.Medium.get(14.0F);
      FontRenderer body = Fonts.Regular.get(13.0F);
      int maxWidth = Math.max(1, width - 32);
      float y = height - 57.0F + 4.0F * (1.0F - opacity);
      heading.drawCenteredString(heading.trimStringToWidth(this.title, maxWidth), width / 2.0F, y, withAlpha(accent, opacity));
      body.drawCenteredString(body.trimStringToWidth(this.message, maxWidth), width / 2.0F, y + 18.0F, withAlpha(0xFFE5E8F2, opacity * 0.85F));
   }

}
