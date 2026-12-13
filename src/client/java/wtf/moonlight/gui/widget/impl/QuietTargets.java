package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * OpenQuiet RoundTargetStyle (hud/target/RoundTargetStyle.java), 1:1.
 *
 * Quiet's text helper (GlHelper.drawTextShadowLegacy) puts the baseline at y + ceil(S/2) - S - 1 + ascent, where S is the
 * GUI font size: its FontMetrics subclass reports ascent = S, descent = 0. NextGen's drawString puts it at
 * y + ascent - 3, so a Quiet y maps to y + ceil(S/2) - S + 2 here. With pingfang 14 (S = 7) that is y - 1.
 * belowNameY = nameY + ceil(S/2) + 4 = y + 13; the armor row sits there and the health bar 16 below it.
 */
final class QuietTargets {
   static final String MODE = "Quiet";
   static final float WIDTH = 120.0F;
   static final float HEIGHT = 38.0F;
   private static final float CONTENT_X = 38.0F;
   private static final float BELOW_NAME_Y = 13.0F;
   private static final Map<Player, State> STATES = new HashMap<>();
   private static final EquipmentSlot[] ARMOR = {
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
   };

   private QuietTargets() {
   }

   private static FontRenderer nameFont() {
      return Fonts.quietName.get(14.0F);
   }

   static float width(Player player) {
  // Quiet is fixed at 120 (79 px for the name); only a name that would spill out of the card widens it.
      return Math.max(WIDTH, CONTENT_X + 3.0F + nameFont().getStringWidth(player.getName().getString()));
   }

  /** Drops cards that left the target list; one drawn in the last half second (the ClickGUI preview) keeps its timeline. */
   static void cleanup(Set<Player> active) {
      long now = System.currentTimeMillis();
      STATES.entrySet().removeIf(e -> !active.contains(e.getKey()) && now - e.getValue().seen > 500L);
   }

   static void clear() {
      STATES.clear();
   }

   static void render(float x, float y, Player target, float open, boolean shader) {
      long now = System.currentTimeMillis();
      State state = STATES.computeIfAbsent(target, p -> new State(now));
      state.seen = now;
      state.follow(open, now);
      float fade = state.fade.value(now);
      if (fade <= 0.01F) {
         return;
      }

      float width = width(target);
      if (shader) {
  // Quiet: RenderUtil.drawBlurredRect(x, y, 120, 38, 5, 15, 0.95 * fade) under the panel
         if (fade > 0.3F) {
            RoundedUtil.drawRound(x, y, width, HEIGHT, 5.0F, Color.BLACK);
         }
         return;
      }

      RoundedUtil.drawRound(x, y, width, HEIGHT, 5.0F, new Color(0, 0, 0, alpha(80, fade)));

  // Quiet: scaleAnim.setCurrentValue(0.7); scaleAnim.animate(1.0, 1.5, EASE_OUT_ELASTIC). While a bounce toward 1.0 is
  // still running, SmoothAnimationTimer ignores that animate() and the next tick() overwrites the 0.7, so hits inside
  // the 1.5 s window do not restart it: the head bounces at most once per 1.5 s.
      if (target.hurtTime > state.hurtTime && !state.headScale.running(now)) {
         state.headScale = new Anim(0.7F, 1.0F, now, 1500L, Ease.OUT_ELASTIC);
      }
      state.hurtTime = target.hurtTime;
      float combined = state.headScale.value(now) * Math.max(0.7F, fade);
      float head = 30.0F * combined;
      float headX = x + 4.0F + (30.0F - head) / 2.0F;
      float headY = y + (HEIGHT - head) / 2.0F;
      int headColor = alpha(255, fade) << 24 | 0xFFFFFF;
  // GlHelper.drawPlayerHeadRounded: face + hat layer, then a red wash while hurt
      if (target instanceof net.minecraft.client.player.AbstractClientPlayer player) {
         RenderUtil.drawHead(player.getSkin().body().texturePath(), headX, headY, head, 5.0F * combined, headColor);
      }
      if (target.hurtTime > 0) {
         RoundedUtil.drawRound(headX, headY, head, head, 5.0F * combined, new Color(255, 0, 0, alpha(Math.min(255, target.hurtTime * 18), fade)));
      }

      float contentX = x + CONTENT_X;
      float nameY = y + 5.0F + state.slide.value(now);
      FontRenderer font = nameFont();
      String name = target.getName().getString();
      int shadowAlpha = (int)(fade * 0.65F * 255.0F);
      if (shadowAlpha > 0) {
         font.drawString(name, contentX + 0.5F, nameY + 0.5F, shadowAlpha << 24);
      }
      font.drawString(name, contentX, nameY, alpha(255, fade) << 24 | 0xFFFFFF);

      float healthY = y + BELOW_NAME_Y + 16.0F;
      float healthW = width - CONTENT_X - 5.0F;
      RoundedUtil.drawRound(contentX, healthY, healthW, 4.0F, 2.0F, new Color(0, 0, 0, alpha(100, fade)));
      float ratio = TargetHealth.ratio(Math.min(20.0F, TargetHealth.health(target)), Math.min(20.0F, TargetHealth.max(target)));
      float lag = state.lag.update(ratio, now) * healthW;
      if (lag > 0.0F) {
         RoundedUtil.drawRound(contentX, healthY, lag, 4.0F, Math.min(2.0F, lag / 2.0F), new Color(99, 99, 99, alpha(120, fade)));
      }
      float bar = state.health.update(ratio, now) * healthW * state.content.value(now);
      if (bar > 0.0F) {
         RoundedUtil.drawGradientVertical(contentX, healthY, bar, 4.0F, Math.min(2.0F, bar / 2.0F),
            new Color(0, 150, 255, alpha(255, fade)), new Color(0, 100, 255, alpha(255, fade)));
      }

  // Items cannot be faded here; Quiet tints them with the fade, so they appear once the card is mostly in.
      if (fade >= 0.5F) {
         float itemX = contentX;
         for (EquipmentSlot slot : ARMOR) {
            ItemStack item = target.getItemBySlot(slot);
            if (!item.isEmpty()) {
               RenderUtil.renderItemStack(item, itemX, y + BELOW_NAME_Y, 0.8F);
            }
            itemX += 16.0F * 0.8F + 2.0F;
         }
      }
   }

   private static int alpha(int base, float fade) {
      return Math.max(0, Math.min(255, (int)(base * fade)));
   }

   private interface Ease {
      Ease OUT_POW3 = t -> 1.0F - (float)Math.pow(1.0F - t, 3.0);
      Ease IN_POW3 = t -> t * t * t;
      Ease OUT_ELASTIC = t -> t <= 0.0F || t >= 1.0F ? t
         : (float)(Math.pow(2.0, -10.0 * t) * Math.sin((t * 10.0 - 0.75) * 2.0943951023931953) + 1.0);

      float apply(float t);
   }

  /** SmoothAnimationTimer: eased from -> to over a fixed duration; holds `to` afterwards. */
   private record Anim(float from, float to, long start, long duration, Ease ease) {
      static Anim hold(float value) {
         return new Anim(value, value, 0L, 1L, Ease.OUT_POW3);
      }

      boolean running(long now) {
         return now >= this.start && now - this.start < this.duration;
      }

      float value(long now) {
         if (now < this.start) {
            return this.from;
         }
         float t = Math.min(1.0F, (now - this.start) / (float)this.duration);
         return this.from + (this.to - this.from) * this.ease.apply(t);
      }
   }

   private static final class State {
  // TargetHud: healthAnim 0.5 s EASE_OUT_POW4, healthLagAnim 1.5 s EASE_OUT_POW5
      final HealthAnimation health = new HealthAnimation(500.0F, 4);
      final HealthAnimation lag = new HealthAnimation(1500.0F, 5);
      Anim fade = Anim.hold(0.0F);
      Anim slide = Anim.hold(5.0F);
      Anim content = Anim.hold(0.0F);
      Anim headScale = Anim.hold(1.0F);
      boolean visible;
      float lastOpen = -1.0F;
      int hurtTime;
      long seen;

      State(long now) {
      }

  /** The HUD's open animation only says whether the card is coming or going; Quiet's own timeline does the motion. */
      void follow(float open, long now) {
         boolean show = this.lastOpen < 0.0F || open >= 0.999F || open > this.lastOpen + 1.0E-4F || this.visible && open >= this.lastOpen - 1.0E-4F;
         this.lastOpen = open;
         if (show == this.visible) {
            return;
         }
         this.visible = show;
         if (show) {
  // fade 0.35 s; the name slides up from +5 once the fade is 8 % in, the health bar grows from 15 %
            this.fade = new Anim(this.fade.value(now), 1.0F, now, 350L, Ease.OUT_POW3);
            this.slide = new Anim(5.0F, 0.0F, now + 28L, 300L, Ease.OUT_POW3);
            this.content = new Anim(0.0F, 1.0F, now + 53L, 400L, Ease.OUT_POW3);
            this.headScale = Anim.hold(1.0F);
         } else {
            this.fade = new Anim(this.fade.value(now), 0.0F, now, 150L, Ease.IN_POW3);
            this.slide = new Anim(this.slide.value(now), 5.0F, now, 150L, Ease.IN_POW3);
            this.content = new Anim(this.content.value(now), 0.0F, now, 150L, Ease.IN_POW3);
         }
      }
   }

   private static final class HealthAnimation {
      final float duration;
      final int power;
      float from;
      float target;
      long start;

      HealthAnimation(float duration, int power) {
         this.duration = duration;
         this.power = power;
      }

      float update(float value, long now) {
         float progress = Math.max(0.0F, Math.min(1.0F, (now - this.start) / this.duration));
         float current = this.from + (this.target - this.from) * (1.0F - (float)Math.pow(1.0F - progress, this.power));
         if (value != this.target) {
            this.from = current;
            this.target = value;
            this.start = now;
         }
         return current;
      }
   }
}
