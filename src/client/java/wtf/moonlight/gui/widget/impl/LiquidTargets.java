package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import static wtf.moonlight.util.render.animations.Ease.easeOutCubic;

/**
 * Liquid TargetHUD（按用户参考图）：深色卡片，受击整卡泛暗红；圆形头像，受击时粒子从头像四周炸开；
 * 名字 + 距离；右侧大号血量整数 + 小号 ".x" 和 "HP"，血量变化时数字像滚轮一样旧值上滑、新值从下方滚入。
 * 血量 = 卡片背景的暗红液体，从左往右灌，右侧液面波动、受击晃荡。
 */
final class LiquidTargets implements wtf.moonlight.util.misc.InstanceAccess {
   static final String MODE = "Liquid";
   static final float HEIGHT = 42.0F;
   private static final float RADIUS = 8.0F;
   private static final float MIN_WIDTH = 150.0F;
   private static final float AVATAR_X = 7.0F;
   private static final float AVATAR_SIZE = 28.0F;
   private static final float TEXT_X = 43.0F;
   private static final float RIGHT_PAD = 9.0F;
   private static final long ROLL_MS = 420L;
   private static final Map<Player, State> STATES = new HashMap<>();

   private LiquidTargets() {
   }

   private static FontRenderer nameFont() {
      return Fonts.interSemiBold.get(16.0F);
   }

   private static FontRenderer smallFont() {
      return Fonts.interRegular.get(11.0F);
   }

   private static FontRenderer healthFont() {
      return Fonts.interRegular.get(24.0F);
   }

   private static FontRenderer unitFont() {
      return Fonts.interRegular.get(9.0F);
   }

   private static float healthValue(Player target) {
      return Math.max(0.0F, TargetHealth.health(target) + TargetHealth.absorption(target));
   }

  /** 整数部分 / 小数部分（".0"）。 */
   private static String[] split(float value) {
      String text = String.format(Locale.ROOT, "%.1f", value);
      int dot = text.indexOf('.');
      return new String[]{text.substring(0, dot), text.substring(dot)};
   }

   private static String distance(Player target) {
      return String.format(Locale.ROOT, "%.0f m", target.distanceTo(mc.player));
   }

   private static float healthGroupWidth(float value) {
      String[] parts = split(value);
  // 整数按 "00" 预留宽度，滚动时卡片不抖
      float digits = Math.max(healthFont().getStringWidth(parts[0]), healthFont().getStringWidth("00"));
      float unit = Math.max(unitFont().getStringWidth(parts[1]), unitFont().getStringWidth("HP"));
      return digits + 1.5F + unit;
   }

   static float width(Player target) {
      float text = Math.max(nameFont().getStringWidth(target.getName().getString()), smallFont().getStringWidth(distance(target)));
      return Math.max(MIN_WIDTH, TEXT_X + text + 10.0F + healthGroupWidth(healthValue(target)) + RIGHT_PAD);
   }

   static void cleanup(Set<Player> active) {
      STATES.keySet().removeIf(target -> !active.contains(target));
   }

   static void clear() {
      STATES.clear();
   }

   private static int argb(int red, int green, int blue, int alpha) {
      return Math.max(0, Math.min(255, alpha)) << 24
         | Math.max(0, Math.min(255, red)) << 16
         | Math.max(0, Math.min(255, green)) << 8
         | Math.max(0, Math.min(255, blue));
   }

   static void render(float x, float y, Player target, float open, boolean shader) {
      float w = width(target);
      float a = Math.max(0.0F, Math.min(1.0F, open));
      if (shader) {
         Draw2D.round(x, y, w, HEIGHT, RADIUS, 0xFF000000);
         return;
      }

      long now = System.currentTimeMillis();
      State state = STATES.computeIfAbsent(target, ignored -> new State(target, now));
      float dt = Math.min(0.05F, Math.max(0.0F, (now - state.lastFrame) / 1000.0F));
      state.lastFrame = now;

      float health = healthValue(target);
      boolean hit = target.hurtTime > state.lastHurt || health < state.lastHealth - 0.01F;
      if (hit) {
         burst(state, now, target.getUUID().hashCode());
         state.hitAt = now;
      }
      state.lastHurt = target.hurtTime;
  // 显示值变了就开一次滚动：旧值上滑、新值从下方滚入
      String shown = String.format(Locale.ROOT, "%.1f", health);
      if (!shown.equals(state.shown)) {
         state.previous = state.shown;
         state.shown = shown;
         state.previousValue = state.lastHealth;
         state.rollDown = health < state.lastHealth;
         state.rollAt = now;
      }
      state.lastHealth = health;

      float flash = Math.max(0.0F, 1.0F - (now - state.hitAt) / 600.0F);
      float hurt = Math.max(flash, target.hurtTime / 10.0F);

  // 液面位置：平滑跟随血量；受击时液面晃动（slosh）
      float ratio = Math.max(0.0F, Math.min(1.0F, TargetHealth.ratio(target)));
      state.fill += (ratio - state.fill) * (1.0F - (float)Math.exp(-6.0F * dt));
      if (hit) {
         state.slosh = 1.0F;
      }
      state.slosh *= (float)Math.exp(-2.2F * dt);

  // 卡片：深灰底 + 背景液体（从左往右按血量填充，右边是波动的液面）
      Draw2D.shadow(x, y, w, HEIGHT, RADIUS, 8.0F, argb(0, 0, 0, Math.round(70.0F * a)));
      Draw2D.round(x, y, w, HEIGHT, RADIUS, argb(22, 22, 25, Math.round(228.0F * a)));
      drawLiquid(state, x, y, w, (now % 600000L) / 1000.0F, hurt, a); // 取模：float 装不下毫秒时间戳，否则每行相位相同、液面变直线
      Draw2D.roundOutline(x, y, w, HEIGHT, RADIUS, 0.5F, argb(255, 255, 255, Math.round((12.0F + 14.0F * hurt) * a)));

  // 圆形头像，受击轻微放大
      float pop = 1.0F + 0.08F * flash;
      float size = AVATAR_SIZE * pop;
      float cx = x + AVATAR_X + AVATAR_SIZE / 2.0F;
      float cy = y + HEIGHT / 2.0F;
      Draw2D.circle(cx, cy, size / 2.0F + 1.2F, argb(255, 255, 255, Math.round((18.0F + 30.0F * hurt) * a)));
      if (target instanceof AbstractClientPlayer) {
         int tint = argb(255, Math.round(255.0F - 60.0F * hurt), Math.round(255.0F - 66.0F * hurt), Math.round(255.0F * a));
         RenderUtil.renderPlayer2D(target, cx - size / 2.0F, cy - size / 2.0F, size, size / 2.0F, tint);
      } else {
         Draw2D.circle(cx, cy, size / 2.0F, argb(45, 47, 53, Math.round(255.0F * a)));
      }
      updateAndDrawParticles(state, x, y, dt, a);

  // 名字 + 距离
      FontRenderer name = nameFont();
      FontRenderer small = smallFont();
      float hpLeft = x + w - RIGHT_PAD - healthGroupWidth(health);
      name.drawString(fit(name, target.getName().getString(), hpLeft - (x + TEXT_X) - 6.0F), x + TEXT_X, y + 9.0F,
         argb(244, 244, 246, Math.round(255.0F * a)));
      small.drawString(distance(target), x + TEXT_X, y + 24.0F, argb(165, 167, 174, Math.round(220.0F * a)));

      drawRollingHealth(state, x, y, w, now, a);
   }

  /**
  * 背景液体：从卡片左边灌到 w*fill，右侧液面是竖向的波浪边。
  * 两层波：后层浅色、相位错开、略慢，露在前层外侧；前层带亮边。
  * 波沿液面从下往上流动，整体再轻微前后涌动；受击时振幅变大再衰减（slosh）。
  */
   private static void drawLiquid(State state, float x, float y, float w, float time, float hurt, float a) {
      if (state.fill <= 0.002F) {
         return;
      }
      float edge = x + w * state.fill;
      float amp = 2.0F + 2.0F * state.slosh;
      int bodyAlpha = Math.round((205.0F + 30.0F * hurt) * a);
      int back = argb(Math.round(150.0F + 40.0F * hurt), 46, 50, Math.round((90.0F + 40.0F * hurt) * a));
      int body = argb(Math.round(92.0F + 40.0F * hurt), 27, 30, bodyAlpha);
      int bodyLow = argb(Math.round(70.0F + 30.0F * hurt), 20, 23, bodyAlpha);
      int rim = argb(228, 98, 98, Math.round((150.0F + 80.0F * hurt) * a));
      Draw2D.pushClip(x, y, w, HEIGHT, RADIUS);
      try {
         liquidLayer(x, y, w, edge + 2.5F, time * 0.8F + 2.3F, amp, back, back, 0, false);
         liquidLayer(x, y, w, edge, time, amp, body, bodyLow, rim, true);
      } finally {
         Draw2D.popClip();
      }
   }

   private static void liquidLayer(float x, float y, float w, float edge, float time, float amp, int top, int bottom, int rim, boolean withRim) {
      int rows = (int)Math.ceil(HEIGHT);
      float step = HEIGHT / rows;
      int per = withRim ? 2 : 1;
      float[] xy = new float[rows * per * 8];
      int[] colors = new int[rows * per * 4];
      int q = 0;
      float maxX = x + w + 10.0F;
      for (int i = 0; i < rows; i++) {
         float y0 = y + i * step;
         float y1 = y0 + step;
         float e0 = Math.min(maxX, edge + surface(y0 - y, time, amp));
         float e1 = Math.min(maxX, edge + surface(y1 - y, time, amp));
         int c0 = lerpColor(top, bottom, (float)i / rows);
         int c1 = lerpColor(top, bottom, (float)(i + 1) / rows);
         int o = q * 8;
         xy[o] = x - 1.0F; xy[o + 1] = y0;
         xy[o + 2] = x - 1.0F; xy[o + 3] = y1;
         xy[o + 4] = e1; xy[o + 5] = y1;
         xy[o + 6] = e0; xy[o + 7] = y0;
         int c = q * 4;
         colors[c] = c0; colors[c + 1] = c1; colors[c + 2] = c1; colors[c + 3] = c0;
         q++;
         if (withRim) {
            o = q * 8;
            xy[o] = e0 - 1.8F; xy[o + 1] = y0;
            xy[o + 2] = e1 - 1.8F; xy[o + 3] = y1;
            xy[o + 4] = e1; xy[o + 5] = y1;
            xy[o + 6] = e0; xy[o + 7] = y0;
            c = q * 4;
            colors[c] = rim & 0x00FFFFFF; colors[c + 1] = rim & 0x00FFFFFF; colors[c + 2] = rim; colors[c + 3] = rim;
            q++;
         }
      }
      Draw2D.quads(null, xy, new float[q * 8], colors, q);
   }

   private static float surface(float localY, float time, float amp) {
  // 单一低频正弦波：约 1.5 个波峰覆盖卡片高度，平滑流动，不粗糙
      return (float)Math.sin(localY * 0.14F - time * 2.2F) * amp
         + (float)Math.sin(localY * 0.09F + time * 1.1F + 0.8F) * amp * 0.18F;
   }

   private static int lerpColor(int from, int to, float t) {
      int a = Math.round((from >>> 24) + ((to >>> 24) - (from >>> 24)) * t);
      int r = Math.round((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * t);
      int g = Math.round((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * t);
      int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
      return argb(r, g, b, a);
   }

   private static void drawRollingHealth(State state, float x, float y, float w, long now, float a) {
      FontRenderer big = healthFont();
      FontRenderer unit = unitFont();
      float right = x + w - RIGHT_PAD;
      float baseY = y + (HEIGHT - big.getHeight()) / 2.0F;
      float t = state.previous == null ? 1.0F : easeOutCubic((now - state.rollAt) / (float)ROLL_MS);
      if (t >= 1.0F) {
         state.previous = null;
      }
  // 掉血：数字往上滚走、新值从下方进来；回血反过来
      float travel = big.getHeight() * 0.95F;
      float dir = state.rollDown ? -1.0F : 1.0F;

      Draw2D.pushClip(x + w * 0.45F, y + 3.0F, w * 0.55F - 3.0F, HEIGHT - 6.0F, 0.0F);
      try {
         if (state.previous != null) {
            drawHealthText(big, unit, state.previous, right, baseY + dir * travel * t, a * (1.0F - t));
         }
         drawHealthText(big, unit, state.shown, right, baseY - dir * travel * (1.0F - t), a * (state.previous == null ? 1.0F : t));
      } finally {
         Draw2D.popClip();
      }
   }

  /** 右对齐：大号整数 + 小号 ".x"（上标）+ 小号 "HP"（下标）。 */
   private static void drawHealthText(FontRenderer big, FontRenderer unit, String value, float right, float y, float alpha) {
      if (alpha <= 0.01F) {
         return;
      }
      int dot = value.indexOf('.');
      String whole = value.substring(0, dot);
      String fraction = value.substring(dot);
      float unitW = Math.max(unit.getStringWidth(fraction), unit.getStringWidth("HP"));
      float unitX = right - unitW;
      float wholeX = unitX - 1.5F - big.getStringWidth(whole);
      int color = argb(222, 222, 226, Math.round(255.0F * alpha));
      int dim = argb(170, 172, 178, Math.round(235.0F * alpha));
      big.drawString(whole, wholeX, y, color);
      float bottom = y + big.baselineDrop();
      unit.drawString(fraction, unitX, bottom - unit.baselineDrop() - unit.getHeight() * 0.95F, dim);
      unit.drawString("HP", unitX, bottom - unit.baselineDrop(), dim);
   }

   private static String fit(FontRenderer font, String text, float width) {
      if (font.getStringWidth(text) <= width) {
         return text;
      }
      int end = text.length();
      while (end > 0 && font.getStringWidth(text.substring(0, end) + "…") > width) {
         end = text.offsetByCodePoints(end, -1);
      }
      return text.substring(0, end) + "…";
   }

  /** 受击：粒子从头像边缘向四周炸开（参考图头像外圈的光点）。 */
   private static void burst(State state, long now, int seed) {
      Random random = new Random(now ^ seed);
      Color[] palette = {new Color(255, 92, 88), new Color(255, 140, 110), new Color(255, 210, 200), new Color(240, 240, 244)};
      int count = 16 + random.nextInt(6);
      for (int i = 0; i < count; i++) {
         double angle = random.nextDouble() * Math.PI * 2.0;
         float start = AVATAR_SIZE / 2.0F + random.nextFloat() * 2.0F;
         float speed = 18.0F + random.nextFloat() * 34.0F;
         state.particles.add(new Particle(
            AVATAR_X + AVATAR_SIZE / 2.0F + (float)Math.cos(angle) * start,
            HEIGHT / 2.0F + (float)Math.sin(angle) * start,
            (float)Math.cos(angle) * speed,
            (float)Math.sin(angle) * speed,
            0.55F + random.nextFloat() * 0.75F,
            0.5F + random.nextFloat() * 0.45F,
            palette[random.nextInt(palette.length)]
         ));
      }
      if (state.particles.size() > 80) {
         state.particles.subList(0, state.particles.size() - 80).clear();
      }
   }

   private static void updateAndDrawParticles(State state, float x, float y, float dt, float open) {
      if (state.particles.isEmpty()) {
         return;
      }
      Draw2D.pushClip(x, y, TEXT_X - 2.0F, HEIGHT, RADIUS);
      try {
         Iterator<Particle> iterator = state.particles.iterator();
         while (iterator.hasNext()) {
            Particle particle = iterator.next();
            particle.age += dt;
            if (particle.age >= particle.life) {
               iterator.remove();
               continue;
            }
            particle.x += particle.vx * dt;
            particle.y += particle.vy * dt;
            float drag = (float)Math.exp(-4.0F * dt);
            particle.vx *= drag;
            particle.vy *= drag;
            float fade = (float)Math.pow(1.0F - particle.age / particle.life, 1.3F) * open;
            Color color = particle.color;
            Draw2D.circle(x + particle.x, y + particle.y, particle.radius,
               argb(color.getRed(), color.getGreen(), color.getBlue(), Math.round(255.0F * fade)));
         }
      } finally {
         Draw2D.popClip();
      }
   }

   private static final class State {
      final List<Particle> particles = new ArrayList<>();
      int lastHurt;
      float lastHealth;
      float previousValue;
      float fill;
      float slosh;
      String shown;
      String previous;
      boolean rollDown = true;
      long rollAt;
      long lastFrame;
      long hitAt = -10000L;

      State(Player target, long now) {
         this.lastHurt = target.hurtTime;
         this.lastHealth = healthValue(target);
         this.shown = String.format(Locale.ROOT, "%.1f", this.lastHealth);
         this.fill = Math.max(0.0F, Math.min(1.0F, TargetHealth.ratio(target)));
         this.lastFrame = now;
      }
   }

   private static final class Particle {
      float x;
      float y;
      float vx;
      float vy;
      final float radius;
      final float life;
      final Color color;
      float age;

      Particle(float x, float y, float vx, float vy, float radius, float life, Color color) {
         this.x = x;
         this.y = y;
         this.vx = vx;
         this.vy = vy;
         this.radius = radius;
         this.life = life;
         this.color = color;
      }
   }
}
