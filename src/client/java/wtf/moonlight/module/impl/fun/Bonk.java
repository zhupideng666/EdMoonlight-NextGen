package wtf.moonlight.module.impl.fun;

import com.cubk.EventTarget;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 卡通打击：打中的人被一锤压扁再弹回来，头顶绕一圈小星星，冒出漫画拟声字（啪！咚！BONK!），连击越多字越大、音越高。
 * 只改本地画面和本地声音，不发包。
 */
@ModuleInfo(
   name = "Bonk",
   category = Categor.Fun
)
public class Bonk extends Module {
   private static final String[] WORDS_CN = {"啪!", "咚!", "嘭!", "咣!", "砰!", "哐!", "梆!", "嗷!"};
   private static final String[] WORDS_EN = {"BONK!", "POW!", "BAM!", "WHAM!", "BOINK!", "THWACK!", "KAPOW!", "SMACK!"};
   private static final long SQUASH_MS = 700L;
   private static final long POP_MS = 950L;
   private final ListValue language = new ListValue("Words", new String[]{"中文", "English", "Mixed"}, "Mixed", this);
   private final ListValue sound = new ListValue("Sound", new String[]{"Bonk", "Squeak", "Off"}, "Bonk", this);
   private final BoolValue squashBody = new BoolValue("Squash", true, this);
   private final BoolValue stars = new BoolValue("Dizzy Stars", true, this);
   private final SliderValue starTime = new SliderValue("Star Time", 2.5F, 0.5F, 6.0F, 0.1F, this, this.stars::get);
   private final SliderValue textSize = new SliderValue("Text Size", 1.0F, 0.4F, 2.5F, 0.05F, this);
   private final BoolValue onlyMine = new BoolValue("Only My Hits", true, this);
   private final Int2LongOpenHashMap swings = new Int2LongOpenHashMap();
   private final Int2ObjectOpenHashMap<Target> targets = new Int2ObjectOpenHashMap<>();
   private final List<Pop> pops = new ArrayList<>();
   private final FunDraw draw = new FunDraw();

   private static final class Target {
      int prevHurt;
      long bonkAt;
      long lastHit;
      long starsUntil;
      int combo;
   }

   private record Pop(double x, double y, double z, String text, float angle, boolean crit, int combo, long born, float[] spikes) {
   }

   @Override
   public void onDisable() {
      this.swings.clear();
      this.targets.clear();
      this.pops.clear();
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (event.getTargetEntity() != null) {
         this.swings.put(event.getTargetEntity().getId(), System.currentTimeMillis());
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.level == null || mc.player == null) {
         this.onDisable();
         return;
      }

      long now = System.currentTimeMillis();
      for (Entity entity : mc.level.entitiesForRendering()) {
         if (!(entity instanceof LivingEntity e) || e instanceof ArmorStand) {
            continue;
         }

         Target t = this.targets.get(e.getId());
         int hurt = e.hurtTime;
         int prev = t == null ? 0 : t.prevHurt;
         if (hurt > prev && e != mc.player) {
            long swing = this.swings.getOrDefault(e.getId(), 0L);
            if (!this.onlyMine.get() || now - swing < 700L) {
               if (t == null) {
                  t = new Target();
                  this.targets.put(e.getId(), t);
               }

               this.bonk(e, t, now);
            }
         }

         if (t != null) {
            t.prevHurt = hurt;
         }
      }

      this.targets.int2ObjectEntrySet().removeIf(en -> now - en.getValue().lastHit > 8000L);
      this.swings.int2LongEntrySet().removeIf(en -> now - en.getLongValue() > 2000L);
      this.pops.removeIf(p -> now - p.born() > POP_MS);
   }

   private void bonk(LivingEntity e, Target t, long now) {
      t.combo = now - t.lastHit < 1600L ? t.combo + 1 : 1;
      t.lastHit = now;
      t.bonkAt = now;
      t.starsUntil = now + (long)(this.starTime.getValue() * 1000.0F);
      boolean crit = mc.player.fallDistance > 0.0 && !mc.player.onGround() && !mc.player.isInWater() && !mc.player.onClimbable();
      ThreadLocalRandom r = ThreadLocalRandom.current();
      String text;
      if (crit) {
         text = this.language.is("English") || (this.language.is("Mixed") && r.nextBoolean()) ? "CRIT!!" : "暴击!!";
      } else {
         boolean english = this.language.is("English") || (this.language.is("Mixed") && r.nextBoolean());
         String[] words = english ? WORDS_EN : WORDS_CN;
         text = words[r.nextInt(words.length)];
      }

      // 字冒在对方身上朝向自己那一侧
      Vec3 eye = mc.player.getEyePosition();
      double cx = e.getX();
      double cy = e.getY() + e.getBbHeight() * 0.75;
      double cz = e.getZ();
      Vec3 toMe = new Vec3(eye.x - cx, 0.0, eye.z - cz);
      if (toMe.lengthSqr() > 1.0E-4) {
         toMe = toMe.normalize().scale(e.getBbWidth() * 0.6);
      }

      Vec3 side = new Vec3(-toMe.z, 0.0, toMe.x).scale(r.nextDouble() * 1.6 - 0.8);
      float[] spikes = new float[14];
      for (int i = 0; i < spikes.length; i++) {
         spikes[i] = 0.82F + r.nextFloat() * 0.36F;
      }

      this.pops.add(new Pop(cx + toMe.x + side.x, cy + r.nextDouble() * 0.4 - 0.1, cz + toMe.z + side.z, text,
         (float)Math.toRadians(r.nextDouble() * 36.0 - 18.0), crit, t.combo, now, spikes));
      if (this.pops.size() > 24) {
         this.pops.removeFirst();
      }

      this.playSound(e, t.combo, crit);
   }

   private void playSound(LivingEntity e, int combo, boolean crit) {
      double x = e.getX();
      double y = e.getY() + e.getBbHeight() * 0.8;
      double z = e.getZ();
      float up = Math.min(combo - 1, 8) * 0.06F;
      switch (this.sound.getValue()) {
         case "Bonk" -> {
            mc.level.playLocalSound(x, y, z, SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.PLAYERS, 0.9F, 1.1F + up, false);
            mc.level.playLocalSound(x, y, z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, crit ? 0.35F : 0.18F, 1.7F + up, false);
         }
         case "Squeak" -> {
            mc.level.playLocalSound(x, y, z, SoundEvents.CHICKEN_EGG, SoundSource.PLAYERS, 0.9F, 1.6F + up, false);
            mc.level.playLocalSound(x, y, z, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.5F, 1.4F + up, false);
         }
         default -> {
         }
      }
   }

   public boolean isSquashing(LivingEntity e) {
      if (!this.squashBody.get()) {
         return false;
      }

      Target t = this.targets.get(e.getId());
      return t != null && System.currentTimeMillis() - t.bonkAt < SQUASH_MS;
   }

   /** Vertical scale of the bonked body: flattened at the hit, then a damped bounce back. */
   public float squash(LivingEntity e) {
      Target t = this.targets.get(e.getId());
      if (t == null) {
         return 1.0F;
      }

      float s = (System.currentTimeMillis() - t.bonkAt) / 1000.0F;
      float amount = Math.min(0.62F, 0.5F + t.combo * 0.03F);
      float y = 1.0F - amount * (float)(Math.exp(-s * 6.5) * Math.cos(s * 22.0));
      return Mth.clamp(y, 0.3F, 1.6F);
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (event.graphics() == null || mc.level == null) {
         return;
      }

      long now = System.currentTimeMillis();
      float pt = event.partialTicks();
      if (this.stars.get()) {
         this.drawStars(now, pt);
      }

      for (Pop p : this.pops) {
         this.drawPop(event, p, now);
      }
   }

   private void drawStars(long now, float pt) {
      List<float[]> pieces = new ArrayList<>();
      for (Iterator<Int2ObjectOpenHashMap.Entry<Target>> it = this.targets.int2ObjectEntrySet().iterator(); it.hasNext(); ) {
         Int2ObjectOpenHashMap.Entry<Target> en = it.next();
         Target t = en.getValue();
         if (now >= t.starsUntil) {
            continue;
         }

         Entity entity = mc.level.getEntity(en.getIntKey());
         if (!(entity instanceof LivingEntity e) || !e.isAlive() || e.isInvisible()) {
            continue;
         }

         float fade = Math.min(1.0F, (t.starsUntil - now) / 400.0F) * Math.min(1.0F, (now - t.bonkAt) / 120.0F);
         int n = Math.min(3 + t.combo - 1, 7);
         double x = Mth.lerp(pt, e.xOld, e.getX());
         double y = Mth.lerp(pt, e.yOld, e.getY()) + e.getBbHeight() + 0.28;
         double z = Mth.lerp(pt, e.zOld, e.getZ());
         double radius = Math.max(0.35, e.getBbWidth() * 0.75);
         double spin = now / 1000.0 * 4.0 + en.getIntKey();
         for (int i = 0; i < n; i++) {
            double a = spin + i * Math.PI * 2.0 / n;
            double bob = Math.sin(now / 1000.0 * 6.0 + i * 1.3) * 0.05;
            float[] s = FunDraw.anchor(x + Math.cos(a) * radius, y + bob, z + Math.sin(a) * radius);
            if (s != null) {
               pieces.add(new float[]{s[0], s[1], s[2], s[3], fade, (float)(a * 0.7)});
            }
         }
      }

      // 远的先画，近的盖在上面；后面那半圈暗一点
      pieces.sort((p, q) -> Float.compare(q[3], p[3]));
      float nearest = Float.MAX_VALUE;
      float farthest = -Float.MAX_VALUE;
      for (float[] p : pieces) {
         nearest = Math.min(nearest, p[3]);
         farthest = Math.max(farthest, p[3]);
      }

      float[] five = {1.0F, 1.0F, 1.0F, 1.0F, 1.0F};
      float[] outline = new float[5];
      float[] fill = new float[5];
      for (float[] p : pieces) {
         float depth = farthest > nearest ? (p[3] - nearest) / (farthest - nearest) : 0.0F;
         float shade = 1.0F - depth * 0.35F;
         float r = Math.max(3.0F, p[2] * 0.16F);
         for (int i = 0; i < 5; i++) {
            outline[i] = five[i] * (r + 1.0F);
            fill[i] = five[i] * r;
         }

         int yellow = 0xFF000000 | Math.round(255 * shade) << 16 | Math.round(222 * shade) << 8 | Math.round(60 * shade);
         this.draw.star(p[0], p[1], outline, 0.48F, p[5] - (float)Math.PI / 2.0F, FunDraw.alpha(0xFF3A2A00, p[4]));
         this.draw.star(p[0], p[1], fill, 0.45F, p[5] - (float)Math.PI / 2.0F, FunDraw.alpha(yellow, p[4]));
      }

      this.draw.flush();
   }

   private void drawPop(Render2DEvent event, Pop p, long now) {
      float t = (now - p.born()) / (float)POP_MS;
      double rise = t * 0.35;
      float[] a = FunDraw.anchor(p.x(), p.y() + rise, p.z());
      if (a == null) {
         return;
      }

      float in = Math.min(1.0F, (now - p.born()) / 130.0F);
      float scaleIn = easeOutBack(in);
      float alpha = t > 0.7F ? 1.0F - (t - 0.7F) / 0.3F : 1.0F;
      if (alpha <= 0.02F) {
         return;
      }

      String text = p.combo() > 1 ? p.text() + " x" + p.combo() : p.text();
      float comboBoost = 1.0F + Math.min(p.combo() - 1, 6) * 0.12F + (p.crit() ? 0.25F : 0.0F);
      // 字高约 0.4 格，远了也保持能看清
      float fontScale = Mth.clamp(a[2] * 0.4F / 9.0F, 0.9F, 4.0F) * this.textSize.getValue() * comboBoost;
      float sc = fontScale * scaleIn * (1.0F + (1.0F - alpha) * 0.25F);
      int w = mc.font.width("§l" + text);
      float rx = w * 0.5F + 7.0F;
      float ry = 4.5F + 7.0F;
      float[] outer = new float[p.spikes().length];
      float[] inner = new float[p.spikes().length];
      // 爆炸框按字的宽高拉成椭圆
      for (int i = 0; i < outer.length; i++) {
         double ang = i * Math.PI * 2.0 / outer.length;
         float ell = (float)(rx * ry / Math.sqrt(Math.pow(ry * Math.cos(ang), 2) + Math.pow(rx * Math.sin(ang), 2)));
         inner[i] = ell * p.spikes()[i];
         outer[i] = inner[i] + 2.2F;
      }

      int burst = p.crit() ? 0xFFFF4B2B : 0xFFFFE04A;
      int ink = p.crit() ? 0xFFFFF27A : 0xFFE8262B;
      var pose = event.graphics().pose();
      pose.pushMatrix();
      pose.translate(a[0], a[1]);
      pose.rotate(p.angle());
      pose.scale(sc, sc);
      this.draw.star(0.0F, 0.0F, outer, 0.78F, 0.0F, FunDraw.alpha(0xFF151515, alpha));
      this.draw.star(0.0F, 0.0F, inner, 0.78F, 0.0F, FunDraw.alpha(burst, alpha));
      this.draw.flush();
      String bold = "§l" + text;
      float tx = -w * 0.5F;
      float ty = -4.0F;
      int outline = FunDraw.alpha(0xFF151515, alpha);
      if ((outline >>> 24) >= 4) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
               if (dx != 0 || dy != 0) {
                  RenderUtil.drawVanillaString(mc.font, bold, tx + dx, ty + dy, outline);
               }
            }
         }

         RenderUtil.drawVanillaString(mc.font, bold, tx, ty, FunDraw.alpha(ink, alpha));
      }

      pose.popMatrix();
   }

   private static float easeOutBack(float x) {
      float c1 = 2.2F;
      float c3 = c1 + 1.0F;
      return 1.0F + c3 * (float)Math.pow(x - 1.0F, 3) + c1 * (float)Math.pow(x - 1.0F, 2);
   }
}
