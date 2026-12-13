package wtf.moonlight.gui.widget.impl;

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
import wtf.moonlight.gui.jello.JelloDraw;
import wtf.moonlight.gui.jello.JelloTheme;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Sigma 5 Jello 的 Normal TargetHUD（Sigma-CN module/impl/gui/jello/TargetHUD + targethud/NormalJelloRenderer）。
 *
 * <p>几何按 Sigma 像素 × 0.5：210×62 直角卡片，40px 头像（只画脸层）在 (8, 11)，文字从 x = 56 起；
 * 名字 Light 20 白色 (56, 9)，"h / max HP" Light 12 白色 60% (56, 33)，血条 (56, 50) 146×5，
 * 底 #292933，绿 #57D98B / 黄 #F2C14E / 红 #E05A5A（> 50% / > 25%）。
 * 背景：Jello 模糊 + #14161F（alpha 0xF2 × 模糊 0.52 / 不模糊 0.93），上下各 1px 0x13FFFFFF 细线。
 *
 * <p>动画照 TargetHudModel：血量比例按 1 - e^(-14·dt) 逼近；掉血时卡片横向抖动（幅度 5px，按 1 - 6·dt 衰减，
 * sin(ns / 4e6)）并从卡片中心喷 18 个 particle.png 光点（54~198 px/s、重力 100 px/s²、寿命 1 / 1.7 s，
 * 红 / 黄 / 白）；单目标时新目标从上方滑入（switchIntro 速率 2.8/s）。跟随目标时不抖动、不滑入（同 Sigma）。
 */
final class JelloTargets implements InstanceAccess {
   static final String MODE = "Jello";
   static final float WIDTH = 105.0F;
   static final float HEIGHT = 31.0F;
   private static final float AVATAR_X = 4.0F;
   private static final float AVATAR_Y = 5.5F;
   private static final float AVATAR_SIZE = 20.0F;
   private static final float TEXT_X = 28.0F;
   private static final float TEXT_WIDTH = 73.0F;
   private static final float HEALTH_RATE = 14.0F;
   private static final float SWITCH_INTRO_RATE = 2.8F;
   private static final float SHAKE_AMOUNT = 2.5F;
   private static final float SHAKE_DECAY_RATE = 6.0F;
   private static final int[] PARTICLE_COLORS = {0xFFFF6B6B, 0xFFFFD166, 0xFFFFFFFF};
   private static final Map<Player, State> STATES = new HashMap<>();
   private static final Random RANDOM = new Random();

   private JelloTargets() {
   }

   static boolean is(String mode) {
      return MODE.equals(mode);
   }

   static void cleanup(Set<Player> active) {
      STATES.keySet().removeIf(p -> !active.contains(p));
   }

   static void clear() {
      STATES.clear();
   }

   private static TargetHUD module() {
      return INSTANCE.getModuleManager().getModule(TargetHUD.class);
   }

   static void render(float x, float y, Player target, float presence, boolean shader) {
      if (shader || presence <= 0.02F) {
         return;
      }

      TargetHUD hud = module();
      float health = Math.min(TargetHealth.health(target), TargetHealth.max(target));
      float maxHealth = TargetHealth.max(target);
      float ratio = TargetHealth.ratio(health, maxHealth);
      State s = STATES.computeIfAbsent(target, k -> new State(health, ratio));
      float delta = s.tick();
      boolean preview = target == mc.player;
      if (!preview && health < s.health - 0.1F) {
         s.shake = SHAKE_AMOUNT;
         spawnBurst(s);
      }

      s.health = health;
      s.smoothRatio = approach(s.smoothRatio, ratio, delta * HEALTH_RATE);
      s.switchIntro = Math.min(1.0F, s.switchIntro + delta * SWITCH_INTRO_RATE);
      s.shake *= Math.max(0.0F, 1.0F - delta * SHAKE_DECAY_RATE);
      updateParticles(s, delta);
      boolean following = hud.followTarget.get() && !preview && !wtf.moonlight.gui.click.dropdown.HudEditor.isEditing();
      float cx = x;
      float cy = y;
      if (!following) {
         cx += (float)Math.sin(System.nanoTime() / 4_000_000.0D) * s.shake;
         if (TargetHUD.animationEntityPlayerMap.size() <= 1) {
            cy -= (1.0F - s.switchIntro) * (HEIGHT + 4.0F);
         }
      }

      drawPanel(cx, cy, hud.jelloBlur.get(), presence);
      drawAvatar(target, cx, cy, presence);
      FontRenderer nameFont = JelloTheme.light(20.0F);
      FontRenderer infoFont = JelloTheme.light(12.0F);
      JelloDraw.text(nameFont, fit(nameFont, target.getName().getString().replaceAll("(?i)§[0-9a-fk-or]", ""), TEXT_WIDTH),
         cx + TEXT_X, cy + 4.5F, JelloTheme.alpha(0xFFFFFFFF, presence));
      String info = String.format(Locale.ROOT, "%.1f / %.1f HP", health, maxHealth);
      JelloDraw.text(infoFont, fit(infoFont, info, TEXT_WIDTH), cx + TEXT_X, cy + 16.5F, JelloTheme.alpha(0x99FFFFFF, presence));
      drawHealth(cx, cy, s.smoothRatio, presence);
      drawParticles(s, cx, cy, presence);
   }

   private static void drawPanel(float x, float y, boolean blur, float presence) {
      if (blur) {
         Draw2D.blur(x, y, WIDTH, HEIGHT, 0.0F, presence);
      }

      Draw2D.rect(x, y, WIDTH, HEIGHT, JelloTheme.alpha(0xF214141F, (blur ? 0.52F : 0.93F) * presence));
      Draw2D.rect(x, y, WIDTH, 0.5F, JelloTheme.alpha(0x13FFFFFF, presence));
      Draw2D.rect(x, y + HEIGHT - 0.5F, WIDTH, 0.5F, JelloTheme.alpha(0x13FFFFFF, presence));
   }

   private static void drawHealth(float x, float y, float ratio, float presence) {
      ratio = Float.isFinite(ratio) ? Math.max(0.0F, Math.min(1.0F, ratio)) : 0.0F;
      int color = ratio > 0.5F ? 0xFF57D98B : ratio > 0.25F ? 0xFFF2C14E : 0xFFE05A5A;
      Draw2D.rect(x + TEXT_X, y + 25.0F, TEXT_WIDTH, 2.5F, JelloTheme.alpha(0xFF292933, presence));
      if (ratio > 0.0F) {
         Draw2D.rect(x + TEXT_X, y + 25.0F, TEXT_WIDTH * ratio, 2.5F, JelloTheme.alpha(color, presence));
      }
   }

   private static void drawAvatar(Player target, float x, float y, float presence) {
      float ax = x + AVATAR_X;
      float ay = y + AVATAR_Y;
      if (target instanceof AbstractClientPlayer acp) {
  // Sigma Normal 只 blit 脸层（8, 8），不画帽子层
         RenderUtil.drawHead(acp.getSkin().body().texturePath(), ax, ay, AVATAR_SIZE, AVATAR_SIZE, 0.0F,
            JelloTheme.withAlpha(0xFFFFFF, presence), false);
         return;
      }

      Draw2D.rect(ax, ay, AVATAR_SIZE, AVATAR_SIZE, JelloTheme.alpha(0xFF2B4BFF, presence));
      String name = target.getName().getString();
      String initial = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
      FontRenderer font = JelloTheme.medium(20.0F);
      JelloDraw.text(font, initial, ax + (AVATAR_SIZE - font.getStringWidth(initial)) / 2.0F,
         ay + (AVATAR_SIZE - font.getHeight()) / 2.0F, JelloTheme.alpha(0xFFFFFFFF, presence));
   }

   private static String fit(FontRenderer font, String text, float width) {
      if (font.getStringWidth(text) <= width) {
         return text;
      }

      String ellipsis = "…";
      while (!text.isEmpty() && font.getStringWidth(text + ellipsis) > width) {
         text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
      }

      return font.getStringWidth(ellipsis) <= width ? text + ellipsis : "";
   }

   private static void spawnBurst(State s) {
      for (int i = 0; i < 18; i++) {
         double angle = RANDOM.nextDouble() * Math.PI * 2.0D;
         double speed = 27.0D + RANDOM.nextDouble() * 72.0D;
         Particle p = new Particle();
         p.x = WIDTH / 2.0D;
         p.y = HEIGHT / 2.0D;
         p.vx = Math.cos(angle) * speed;
         p.vy = Math.sin(angle) * speed;
         p.life = 1.0F;
         p.size = 4.0F + RANDOM.nextFloat() * 4.0F;
         p.color = PARTICLE_COLORS[RANDOM.nextInt(PARTICLE_COLORS.length)];
         s.particles.add(p);
      }
   }

   private static void updateParticles(State s, float delta) {
      Iterator<Particle> iterator = s.particles.iterator();
      while (iterator.hasNext()) {
         Particle p = iterator.next();
         p.x += p.vx * delta;
         p.y += p.vy * delta;
         p.vy += 50.0D * delta;
         p.vx *= Math.max(0.0F, 1.0F - delta * 3.0F);
         p.life -= delta * 1.7F;
         if (p.life <= 0.0F) {
            iterator.remove();
         }
      }
   }

   private static void drawParticles(State s, float x, float y, float presence) {
      for (Particle p : s.particles) {
         float alpha = Math.max(0.0F, Math.min(1.0F, p.life)) * presence;
         float size = p.size * (0.5F + alpha * 0.5F);
         float px = x + (float)p.x;
         float py = y + (float)p.y;
         int color = JelloTheme.alpha(p.color, alpha * 0.9F);
  // particle.png 是一团中心实、边缘渐隐的白色光点：小实心核 + 柔边
         float core = size * 0.2F;
         Draw2D.shadow(px - core, py - core, core * 2.0F, core * 2.0F, core, size * 0.3F, color);
      }
   }

   private static float approach(float current, float target, float amount) {
      if (!Float.isFinite(current)) {
         current = target;
      }

      if (!Float.isFinite(amount) || amount <= 0.0F) {
         return Math.max(0.0F, Math.min(1.0F, current));
      }

      float factor = 1.0F - (float)Math.exp(-amount);
      return current + (target - current) * Math.min(1.0F, factor);
   }

   private static final class State {
      float health;
      float smoothRatio;
      float switchIntro;
      float shake;
      long lastNanos = -1L;
      final List<Particle> particles = new ArrayList<>();

      State(float health, float ratio) {
         this.health = health;
         this.smoothRatio = ratio;
      }

  /** TargetHudModel.advanceClock：首帧 16ms，单帧最多 100ms。 */
      float tick() {
         long now = System.nanoTime();
         if (this.lastNanos < 0L) {
            this.lastNanos = now;
            return 0.016F;
         }

         long diff = now - this.lastNanos;
         this.lastNanos = now;
         if (diff <= 0L) {
            return 0.0F;
         }

         return diff >= 100_000_000L ? 0.1F : (float)(diff / 1_000_000_000.0D);
      }
   }

   private static final class Particle {
      double x;
      double y;
      double vx;
      double vy;
      float life;
      float size;
      int color;
   }
}
