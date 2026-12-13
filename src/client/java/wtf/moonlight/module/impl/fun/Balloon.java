package wtf.moonlight.module.impl.fun;

import wtf.moonlight.util.render.ColorUtil;
import com.cubk.EventTarget;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * 气球人：掉的血越多身体越鼓、越飘，下面拴一根线；每挨一下"噗"地充一口气，死的时候砰一声炸成彩纸。
 * 只改本地画面和本地声音（FunPoseMixin 改模型），碰撞箱、名字和服务端都不变。
 */
@ModuleInfo(
   name = "Balloon",
   category = Categor.Fun
)
public class Balloon extends Module {
   private static final int[] CONFETTI_COLORS = {0xFFFF4D6D, 0xFFFFC93C, 0xFF3DDC97, 0xFF4CC9F0, 0xFFB388FF, 0xFFFF8FAB, 0xFFFFFFFF};
   private static final int RUBBER = 0xFFFF9DB8;
   private final MultiBoolValue targets = new MultiBoolValue("Targets",
      Arrays.asList(new BoolValue("Self", true), new BoolValue("Players", true), new BoolValue("Mobs", true)), this);
   private final SliderValue inflate = new SliderValue("Inflate", 1.0F, 0.2F, 2.5F, 0.05F, this);
   private final SliderValue floatHeight = new SliderValue("Float Height", 0.8F, 0.0F, 3.0F, 0.05F, this);
   private final BoolValue string = new BoolValue("String", true, this);
   private final BoolValue rubberTint = new BoolValue("Rubber Tint", true, this);
   private final BoolValue pop = new BoolValue("Pop On Death", true, this);
   private final BoolValue sounds = new BoolValue("Sounds", true, this);
   private final Int2ObjectOpenHashMap<State> states = new Int2ObjectOpenHashMap<>();
   private final List<Confetti> confetti = new ArrayList<>();
   private final FunDraw draw = new FunDraw();
   private int ticks;

  /** Model transform for one frame. */
   public record Shape(float lift, float scaleXZ, float scaleY, float roll, int tint, boolean hidden) {
   }

   private static final class State {
      float prev;
      float cur;
      float lastHealth = -1.0F;
      boolean popped;
      int seen;
   }

   private static final class Confetti {
      double x, y, z, px, py, pz, vx, vy, vz, ground;
      float spin, prevSpin, spinSpeed, flip, prevFlip, flipSpeed, size;
      int color, age, life;
   }

   @Override
   public void onDisable() {
      this.states.clear();
      this.confetti.clear();
   }

   public boolean applies(LivingEntity entity) {
      if (entity instanceof ArmorStand) {
         return false;
      }

      if (entity == mc.player) {
         return this.targets.isEnabled("Self");
      }

      return entity instanceof Player ? this.targets.isEnabled("Players") : this.targets.isEnabled("Mobs");
   }

  /** 0 = full health, 1 = (almost) dead. */
   private static float lost(LivingEntity e) {
      float max = e.getMaxHealth();
      if (max <= 0.0F) {
         return 0.0F;
      }

      return Mth.clamp(1.0F - e.getHealth() / max, 0.0F, 1.0F);
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.level == null || mc.player == null) {
         this.states.clear();
         this.confetti.clear();
         return;
      }

      this.ticks++;
      for (Entity entity : mc.level.entitiesForRendering()) {
         if (!(entity instanceof LivingEntity living) || !this.applies(living)) {
            continue;
         }

         State st = this.states.computeIfAbsent(living.getId(), id -> new State());
         float target = lost(living);
         if (st.seen == 0) {
            st.cur = target;
         }

         st.seen = this.ticks;
         st.prev = st.cur;
  // 充气要"噗"一下就鼓起来，放气慢慢瘪
         st.cur += (target - st.cur) * (target > st.cur ? 0.35F : 0.08F);
         float health = living.getHealth();
         boolean near = living.distanceToSqr(mc.player) < 24.0 * 24.0;
         if (st.lastHealth >= 0.0F && health < st.lastHealth - 0.01F && health > 0.0F && near && this.sounds.get()) {
            float pitch = 0.9F + target * 0.8F;
            mc.level.playLocalSound(living.getX(), living.getY() + living.getBbHeight() * 0.5, living.getZ(),
               SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 0.6F, pitch, false);
         }

         st.lastHealth = health;
         if (living.isDeadOrDying()) {
            if (!st.popped && this.pop.get()) {
               st.popped = true;
               if (near) {
                  this.pop(living);
               }
            }
         } else {
            st.popped = false;
         }
      }

      Int2ObjectMap.Entry<State> entry;
      for (Iterator<Int2ObjectMap.Entry<State>> it = this.states.int2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
         entry = it.next();
         if (this.ticks - entry.getValue().seen > 40) {
            it.remove();
         }
      }

      this.tickConfetti();
   }

   private void pop(LivingEntity e) {
      double cx = e.getX();
      double cy = e.getY() + e.getBbHeight() * 0.6 + this.floatHeight.getValue();
      double cz = e.getZ();
      if (this.sounds.get()) {
         mc.level.playLocalSound(cx, cy, cz, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 1.0F, 1.8F, false);
         mc.level.playLocalSound(cx, cy, cz, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 0.6F, 1.3F, false);
      }

      ThreadLocalRandom r = ThreadLocalRandom.current();
      int count = this.confetti.size() > 600 ? 20 : 70;
      for (int i = 0; i < count; i++) {
         Confetti c = new Confetti();
         double yaw = r.nextDouble() * Math.PI * 2.0;
         double pitch = r.nextDouble() * Math.PI - Math.PI * 0.35;
         double speed = 0.18 + r.nextDouble() * 0.32;
         c.x = c.px = cx + r.nextGaussian() * 0.2;
         c.y = c.py = cy + r.nextGaussian() * 0.2;
         c.z = c.pz = cz + r.nextGaussian() * 0.2;
         c.vx = Math.cos(yaw) * Math.cos(pitch) * speed;
         c.vy = Math.sin(pitch) * speed + 0.15;
         c.vz = Math.sin(yaw) * Math.cos(pitch) * speed;
         c.ground = e.getY() + 0.02;
         c.spin = c.prevSpin = r.nextFloat() * 6.28F;
         c.spinSpeed = (r.nextFloat() - 0.5F) * 0.8F;
         c.flip = c.prevFlip = r.nextFloat() * 6.28F;
         c.flipSpeed = 0.25F + r.nextFloat() * 0.5F;
         c.size = 0.05F + r.nextFloat() * 0.05F;
         c.color = CONFETTI_COLORS[r.nextInt(CONFETTI_COLORS.length)];
         c.life = 60 + r.nextInt(40);
         this.confetti.add(c);
      }
   }

   private void tickConfetti() {
      for (Iterator<Confetti> it = this.confetti.iterator(); it.hasNext(); ) {
         Confetti c = it.next();
         if (++c.age > c.life) {
            it.remove();
            continue;
         }

         c.px = c.x;
         c.py = c.y;
         c.pz = c.z;
         c.prevSpin = c.spin;
         c.prevFlip = c.flip;
         if (c.y > c.ground) {
            c.vy -= 0.025;
            c.vx *= 0.9;
            c.vy *= 0.9;
            c.vz *= 0.9;
  // 纸片飘落时左右荡
            c.vx += Math.sin(c.age * 0.4 + c.spin) * 0.006;
            c.vz += Math.cos(c.age * 0.35 + c.spin) * 0.006;
            c.x += c.vx;
            c.y += c.vy;
            c.z += c.vz;
            c.spin += c.spinSpeed;
            c.flip += c.flipSpeed;
            if (c.y <= c.ground) {
               c.y = c.ground;
            }
         }
      }
   }

  /** Called while the render state is extracted. */
   public @Nullable Shape shape(LivingEntity e, float pt) {
      State st = this.states.get(e.getId());
      if (st == null) {
         return null;
      }

      if (st.popped && e.isDeadOrDying()) {
         return new Shape(0.0F, 1.0F, 1.0F, 0.0F, -1, true);
      }

      float l = Mth.lerp(pt, st.prev, st.cur);
      if (l < 0.001F) {
         return null;
      }

      float inf = l * this.inflate.getValue();
      float sxz = 1.0F + inf;
      float sy = 1.0F + inf * 0.35F;
      if (e.hurtTime > 0) {
  // 挨打时像果冻一样抖
         float h = Math.max(0.0F, (e.hurtTime - pt) / 10.0F);
         float j = (float)Math.sin((1.0F - h) * 18.0F) * 0.14F * h;
         sxz *= 1.0F + j;
         sy *= 1.0F - j;
      }

      float age = e.tickCount + pt;
      float h = e.getBbHeight();
      float lift = l * l * this.floatHeight.getValue() + (float)Math.sin(age * 0.1F + e.getId()) * 0.06F * l + (sy - 1.0F) * h * 0.5F;
      float roll = (float)Math.sin(age * 0.07F + e.getId() * 1.7F) * 12.0F * l;
      int tint = -1;
      if (this.rubberTint.get()) {
         float t = l * 0.75F;
         int r = Math.round(Mth.lerp(t, 255.0F, (RUBBER >> 16) & 0xFF));
         int g = Math.round(Mth.lerp(t, 255.0F, (RUBBER >> 8) & 0xFF));
         int b = Math.round(Mth.lerp(t, 255.0F, RUBBER & 0xFF));
         tint = 0xFF000000 | r << 16 | g << 8 | b;
      }

      return new Shape(lift, sxz, sy, roll, tint, false);
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (event.graphics() == null || mc.level == null) {
         return;
      }

      float pt = event.partialTicks();
      if (this.string.get()) {
         this.drawStrings(pt);
      }

      for (Confetti c : this.confetti) {
         double x = Mth.lerp(pt, c.px, c.x);
         double y = Mth.lerp(pt, c.py, c.y);
         double z = Mth.lerp(pt, c.pz, c.z);
         float[] a = FunDraw.anchor(x, y, z);
         if (a == null) {
            continue;
         }

         float fade = c.life - c.age < 15 ? (c.life - c.age) / 15.0F : 1.0F;
         float half = Math.max(0.6F, c.size * a[2]);
         float flip = Math.abs((float)Math.cos(Mth.lerp(pt, c.prevFlip, c.flip)));
         int color = ColorUtil.scaleAlpha(c.color, fade);
         this.draw.rect(a[0], a[1], half, half * (0.25F + 0.75F * flip) * 0.6F, Mth.lerp(pt, c.prevSpin, c.spin), color);
      }

      this.draw.flush();
   }

  /** A wavy string from the floating feet down to where the entity really stands. */
   private void drawStrings(float pt) {
      for (Entity entity : mc.level.entitiesForRendering()) {
         if (!(entity instanceof LivingEntity e) || !this.applies(e) || e.isInvisible()) {
            continue;
         }

         if (e == mc.player && mc.options.getCameraType().isFirstPerson()) {
            continue;
         }

         Shape s = this.shape(e, pt);
         if (s == null || s.hidden()) {
            continue;
         }

         float hangLift = s.lift() - (s.scaleY() - 1.0F) * e.getBbHeight() * 0.5F;
         if (hangLift < 0.12F) {
            continue;
         }

         double x = Mth.lerp(pt, e.xOld, e.getX());
         double y = Mth.lerp(pt, e.yOld, e.getY());
         double z = Mth.lerp(pt, e.zOld, e.getZ());
         float age = e.tickCount + pt;
         float[] prev = null;
         int segments = 10;
         for (int i = 0; i <= segments; i++) {
            float t = i / (float)segments;
            double wave = Math.sin(age * 0.15 + t * 5.0) * 0.06 * t;
            float[] p = FunDraw.anchor(x + wave, y + hangLift * (1.0F - t), z + wave * 0.6);
            if (p != null && prev != null) {
               this.draw.line(prev[0], prev[1], p[0], p[1], Math.max(1.0F, p[2] * 0.035F), 0xEEF8F8F8);
            }

            prev = p;
         }
      }
   }
}
