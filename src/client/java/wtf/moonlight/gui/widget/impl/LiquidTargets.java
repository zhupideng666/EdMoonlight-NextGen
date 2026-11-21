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

final class LiquidTargets implements wtf.moonlight.util.misc.InstanceAccess {
   static final String MODE = "Liquid";
   static final float HEIGHT = 42.0F;
   private static final float MIN_WIDTH = 142.0F;
   private static final float AVATAR_X = 7.0F;
   private static final float AVATAR_SIZE = 30.0F;
   private static final float TEXT_X = 45.0F;
   private static final float RIGHT_PAD = 9.0F;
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
      return Fonts.interBold.get(22.0F);
   }

   private static String health(Player target) {
      float value = TargetHealth.health(target) + TargetHealth.absorption(target);
      return Math.abs(value - Math.round(value)) < 0.05F
         ? Integer.toString(Math.round(value))
         : String.format(Locale.ROOT, "%.1f", value);
   }

   private static String distance(Player target) {
      return String.format(Locale.ROOT, "%.1f m", target.distanceTo(mc.player));
   }

   private static float healthGroupWidth(Player target) {
      return healthFont().getStringWidth(health(target)) + 3.0F + smallFont().getStringWidth("HP");
   }

   static float width(Player target) {
      float text = Math.max(nameFont().getStringWidth(target.getName().getString()), smallFont().getStringWidth(distance(target)));
      return Math.max(MIN_WIDTH, TEXT_X + text + 8.0F + healthGroupWidth(target) + RIGHT_PAD);
   }

   static void cleanup(Set<Player> active) {
      STATES.keySet().removeIf(target -> !active.contains(target));
   }

   static void clear() {
      STATES.clear();
   }

   private static int alpha(int color, float alpha) {
      int a = Math.max(0, Math.min(255, Math.round((color >>> 24) * alpha)));
      return a << 24 | color & 0xFFFFFF;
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
         Draw2D.round(x, y, w, HEIGHT, 8.0F, 0xFF000000);
         return;
      }

      long now = System.currentTimeMillis();
      State state = STATES.computeIfAbsent(target, ignored -> new State(target, now));
      float dt = Math.min(0.05F, Math.max(0.0F, (now - state.lastFrame) / 1000.0F));
      state.lastFrame = now;
      float currentHealth = TargetHealth.health(target) + TargetHealth.absorption(target);
      boolean hit = target.hurtTime > state.lastHurt || currentHealth < state.lastHealth - 0.01F;
      if (hit) {
         burst(state, now, target.getUUID().hashCode());
         state.hitAt = now;
      }
      state.lastHurt = target.hurtTime;
      state.lastHealth = currentHealth;

      float flash = Math.max(0.0F, 1.0F - (now - state.hitAt) / 420.0F);
      float hurt = target.hurtTime == 0 ? flash : Math.max(flash, target.hurtTime / 10.0F);
      float avatarScale = 1.0F + 0.09F * flash;
      Draw2D.shadow(x, y, w, HEIGHT, 8.0F, 8.0F, argb(0, 0, 0, Math.round(65.0F * a)));
      Draw2D.round(x, y, w, HEIGHT, 8.0F, argb(24, 25, 29, Math.round(224.0F * a)));
      if (hurt > 0.0F) {
         Draw2D.roundGradient(x, y, w, HEIGHT, 8.0F,
            argb(151, 31, 38, Math.round(175.0F * hurt * a)),
            argb(80, 24, 31, Math.round(50.0F * hurt * a)),
            argb(107, 24, 31, Math.round(140.0F * hurt * a)),
            argb(44, 21, 28, Math.round(30.0F * hurt * a)));
      }
      drawWaterBackground(x, y, w, now / 1000.0F, a);
      Draw2D.roundOutline(x, y, w, HEIGHT, 8.0F, 0.5F, argb(255, 255, 255, Math.round((10.0F + 18.0F * hurt) * a)));

      updateAndDrawParticles(state, x, y, dt, a);
      if (target instanceof AbstractClientPlayer) {
         float size = AVATAR_SIZE * avatarScale;
         float avatarX = x + AVATAR_X - (size - AVATAR_SIZE) / 2.0F;
         float avatarY = y + (HEIGHT - AVATAR_SIZE) / 2.0F - (size - AVATAR_SIZE) / 2.0F;
         int tint = argb(255, Math.round(255.0F - 62.0F * hurt), Math.round(255.0F - 70.0F * hurt), Math.round(255.0F * a));
         RenderUtil.renderPlayer2D(target, avatarX, avatarY, size, 6.0F, tint);
      } else {
         Draw2D.round(x + AVATAR_X, y + 6.0F, AVATAR_SIZE, AVATAR_SIZE, 7.0F, argb(45, 47, 53, Math.round(255.0F * a)));
      }

      String hp = health(target);
      FontRenderer health = healthFont();
      FontRenderer small = smallFont();
      float hpWidth = health.getStringWidth(hp);
      float unitWidth = small.getStringWidth("HP");
      float hpX = x + w - RIGHT_PAD - unitWidth - 3.0F - hpWidth;
      float hpY = y + 7.0F - 1.2F * flash;
      int hpColor = TargetHealth.ratio(target) <= 0.3F ? 0xFFFF7777 : 0xFFFFFFFF;
      health.drawString(hp, hpX, hpY, alpha(hpColor, a));
      small.drawString("HP", hpX + hpWidth + 3.0F, hpY + health.baselineDrop() - small.baselineDrop(), argb(183, 185, 191, Math.round(230.0F * a)));

      FontRenderer name = nameFont();
      float maxName = hpX - (x + TEXT_X) - 7.0F;
      name.drawString(fit(name, target.getName().getString(), maxName), x + TEXT_X, y + 7.0F, argb(244, 244, 246, Math.round(255.0F * a)));
      small.drawString(distance(target), x + TEXT_X, y + 23.0F, argb(174, 176, 183, Math.round(220.0F * a)));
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

   private static void drawWaterBackground(float x, float y, float width, float time, float alpha) {
      int waves = 4;
      int segments = (int)Math.ceil((width + 8.0F) / 2.0F);
      int quads = waves * segments;
      float[] xy = new float[quads * 8];
      int[] colors = new int[quads * 4];
      int quad = 0;
      for (int wave = 0; wave < waves; wave++) {
         float thickness = 0.75F + (wave % 2) * 0.2F;
         int color = argb(145, 155, 163, Math.round((72.0F + wave * 7.0F) * alpha));
         for (int segment = 0; segment < segments; segment++) {
            float x0 = x - 4.0F + segment * 2.0F;
            float x1 = x0 + 2.0F;
            float y0 = waterY(x0 - x, y, wave, time);
            float y1 = waterY(x1 - x, y, wave, time);
            int offset = quad * 8;
            xy[offset] = x0;
            xy[offset + 1] = y0 - thickness;
            xy[offset + 2] = x0;
            xy[offset + 3] = y0 + thickness;
            xy[offset + 4] = x1;
            xy[offset + 5] = y1 + thickness;
            xy[offset + 6] = x1;
            xy[offset + 7] = y1 - thickness;
            int colorOffset = quad * 4;
            colors[colorOffset] = color;
            colors[colorOffset + 1] = color;
            colors[colorOffset + 2] = color;
            colors[colorOffset + 3] = color;
            quad++;
         }
      }
      Draw2D.pushClip(x, y, width, HEIGHT, 8.0F);
      try {
         Draw2D.quads(null, xy, new float[quads * 8], colors, quads);
      } finally {
         Draw2D.popClip();
      }
   }

   private static float waterY(float localX, float y, int wave, float time) {
      float travel = time * (2.1F + wave * 0.13F);
      float primary = (float)Math.sin(localX * 0.105F + travel + wave * 1.65F) * 1.65F;
      float detail = (float)Math.sin(localX * 0.23F + time * 2.9F + wave * 0.8F) * 0.55F;
      return y + 7.0F + wave * 9.4F + primary + detail;
   }

   private static void burst(State state, long now, int seed) {
      Random random = new Random(now ^ seed);
      int count = 15 + random.nextInt(6);
      for (int i = 0; i < count; i++) {
         double angle = random.nextDouble() * Math.PI * 2.0;
         float speed = 42.0F + random.nextFloat() * 82.0F;
         Color[] palette = {new Color(255, 77, 75), new Color(255, 126, 73), new Color(255, 190, 117), new Color(235, 235, 239)};
         Color color = palette[random.nextInt(palette.length)];
         state.particles.add(new Particle(
            AVATAR_X + AVATAR_SIZE / 2.0F + (random.nextFloat() - 0.5F) * 12.0F,
            HEIGHT / 2.0F + (random.nextFloat() - 0.5F) * 12.0F,
            (float)Math.cos(angle) * speed,
            (float)Math.sin(angle) * speed - 12.0F,
            0.8F + random.nextFloat() * 1.25F,
            0.48F + random.nextFloat() * 0.42F,
            random.nextBoolean(),
            color
         ));
      }
      if (state.particles.size() > 80) {
         state.particles.subList(0, state.particles.size() - 80).clear();
      }
   }

   private static void updateAndDrawParticles(State state, float x, float y, float dt, float open) {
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
         float drag = (float)Math.exp(-3.2F * dt);
         particle.vx *= drag;
         particle.vy = particle.vy * drag + 72.0F * dt;
         float fade = (float)Math.pow(1.0F - particle.age / particle.life, 1.35F) * open;
         Color color = particle.color;
         int tint = argb(color.getRed(), color.getGreen(), color.getBlue(), Math.round(color.getAlpha() * fade));
         float px = x + particle.x;
         float py = y + particle.y;
         if (particle.streak) {
            Draw2D.line(px - particle.vx * 0.018F, py - particle.vy * 0.018F, px, py, particle.radius * 0.8F, tint);
         }
         Draw2D.circle(px, py, particle.radius * (0.65F + 0.35F * fade), tint);
      }
   }

   private static final class State {
      final List<Particle> particles = new ArrayList<>();
      int lastHurt;
      float lastHealth;
      long lastFrame;
      long hitAt = -10000L;

      State(Player target, long now) {
         this.lastHurt = target.hurtTime;
         this.lastHealth = TargetHealth.health(target) + TargetHealth.absorption(target);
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
      final boolean streak;
      final Color color;
      float age;

      Particle(float x, float y, float vx, float vy, float radius, float life, boolean streak, Color color) {
         this.x = x;
         this.y = y;
         this.vx = vx;
         this.vy = vy;
         this.radius = radius;
         this.life = life;
         this.streak = streak;
         this.color = color;
      }
   }
}
