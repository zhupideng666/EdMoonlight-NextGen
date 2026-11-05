// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.HitParticles;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * HitParticles：每 1.4 秒“挨一下”，受击的 9 刻里每刻从胸口（脚上 0.5..1.5 格、水平 ±0.25）冒出 Amount − 1 个粒子，
 * 与模块相同：初速 (±0.05, −0.008..0.012, ±0.05) / 帧、阻力 0.998、重力 3.1e-5；Physics 开时碰到地面反弹（竖直 ×−0.5、水平 ×0.99）。
 * 游戏里粒子按“每渲染帧”推进，这里固定按 60 帧 / 秒折算，与帧率无关。
 * 样式照 renderParticles：正对镜头、×0.04 缩放的三角 / 圆（实心 + 4 格内 alpha 50 + 20 格内 alpha 30 两层光晕），
 * 颜色 Interface.color(count)，count 每个粒子 +15。距离按“攻击者站在镜头一侧 3 格外”算（4 格内才有内层光晕）。
 */
final class HitParticlesPreview extends PlayerPreview {
   private static final int HIT_TICKS = 28;
   private static final int HURT_TICKS = 9;
   private static final float FRAME = 1.0F / 60.0F;
   private static final float LIFE = 4.0F;
   private static final float FADE = 1.0F;
   private final HitParticles hit;
   private final SliderValue amount;
   private final BoolValue physics;
   private final FxTicker ticker = new FxTicker();
   private final Random random = new Random(7310L);
   private final List<Particle> particles = new ArrayList<>();
   private float lastSeconds = -1.0F;
   private float frameAcc;

   HitParticlesPreview(HitParticles hit) {
      super(hit, 16.0F);
      this.hit = hit;
      this.amount = FxTicker.setting(hit, "Amount");
      this.physics = FxTicker.setting(hit, "Physics");
   }

   @Override
   public String subtitle() {
      return this.hit.modeValue.getValue();
   }

   @Override
   public void reset() {
      super.reset();
      this.particles.clear();
   }

   /** 模块 onUpdate：for (i = 1; i < Amount; i++) 生成一个。 */
   private void spawn(float now) {
      float a = this.amount.getValue();
      for (int i = 1; i < a; i++) {
         this.particles.add(new Particle(this.random, now));
      }
   }

   @Override
   protected void fx3d(Stage s) {
      float now = this.scene.seconds();
      int n = this.ticker.advance(now);
      for (int i = 0; i < n; i++) {
         long t = this.ticker.ticks() - n + 1 + i;
         int phase = (int)(t % HIT_TICKS);
         if (phase >= 1 && phase <= HURT_TICKS) {
            this.spawn(now);
         }
      }

      // 粒子按固定 60 帧 / 秒推进（与游戏里“每帧一次”同样的步长），渲染时在两帧之间插值
      float dt = this.lastSeconds < 0.0F ? 0.0F : Math.min(0.25F, Math.max(0.0F, now - this.lastSeconds));
      this.lastSeconds = now;
      this.frameAcc += dt;
      boolean phys = this.physics.get();
      while (this.frameAcc >= FRAME) {
         this.frameAcc -= FRAME;
         for (Particle p : this.particles) {
            p.step(phys);
         }
      }

      float pt = this.frameAcc / FRAME;
      Iterator<Particle> it = this.particles.iterator();
      while (it.hasNext()) {
         Particle p = it.next();
         if (now - p.born > LIFE || p.x * p.x + p.y * p.y + p.z * p.z > 300.0) {
            it.remove();
         }
      }

      if (this.particles.isEmpty()) {
         return;
      }

      boolean triangle = this.hit.modeValue.getValue().equals("Triangle");
      Interface ui = PreviewUtil.module(Interface.class);
      int i = 0;
      int count = 0;
      for (Particle p : this.particles) {
         i++;
         float x = p.px + (p.x - p.px) * pt;
         float y = p.py + (p.y - p.py) * pt;
         float z = p.pz + (p.z - p.pz) * pt;
         // 攻击者脚底在 (0, 0, 3)：与模块 getDistance(x, y - 1, z) 相同
         float dist = (float)Math.sqrt(x * x + (y - 1.0F) * (y - 1.0F) + (z - 3.0F) * (z - 3.0F));
         if (i % 10 != 0 && dist > 25.0F || i % 3 == 0 && dist > 15.0F) {
            continue;
         }

         float fade = FxQuad.clamp01((LIFE - (now - p.born)) / FADE);
         int rgb = ui.color(count) & 0xFFFFFF;
         Fx3D.billboard(x, y, z);
         this.shape(triangle, FxTicker.argb(rgb, fade));
         if (dist < 4.0F) {
            this.shape(triangle, FxTicker.argb(rgb, 50.0F / 255.0F * fade));
         }

         if (dist < 20.0F) {
            this.shape(triangle, FxTicker.argb(rgb, 30.0F / 255.0F * fade));
         }

         Fx3D.endBillboard();
         count += 15;
      }
   }

   /**
    * 游戏里的局部坐标与名字牌相同（x 屏幕右、y 屏幕下，×0.04）：三角 (0,−1.5) (−1,0) (1,0) = 尖朝上；圆 = drawFilledCircleNoGL(0.7)。
    * 公告板 y 朝上，所以 y 取反。
    */
   private void shape(boolean triangle, int argb) {
      if (triangle) {
         Fx3D.color(argb);
         GL11.glBegin(GL11.GL_TRIANGLES);
         GL11.glVertex3f(0.0F, 0.06F, 0.0F);
         GL11.glVertex3f(-0.04F, 0.0F, 0.0F);
         GL11.glVertex3f(0.04F, 0.0F, 0.0F);
         GL11.glEnd();
      } else {
         FxQuad.dot(0.0F, 0.0F, 0.7F * 0.04F, argb);
      }
   }

   /** 模块 AttackParticle（模型空间；地面 = y 0 以下是方块，身边没有墙）。 */
   private static final class Particle {
      private final float born;
      private float x;
      private float y;
      private float z;
      private float px;
      private float py;
      private float pz;
      private float dx;
      private float dy;
      private float dz;

      private Particle(Random r, float born) {
         this.born = born;
         this.x = this.px = (r.nextFloat() - 0.5F) * 0.5F;
         this.y = this.py = r.nextFloat() + 0.5F;
         this.z = this.pz = (r.nextFloat() - 0.5F) * 0.5F;
         this.dx = (r.nextFloat() * 2.5F - 1.25F) * 0.04F;
         this.dy = (r.nextFloat() * 0.5F - 0.2F) * 0.04F;
         this.dz = (r.nextFloat() * 2.5F - 1.25F) * 0.04F;
      }

      void step(boolean physics) {
         this.px = this.x;
         this.py = this.y;
         this.pz = this.z;
         if (physics && this.y + this.dy < 0.0F) {
            this.dx *= 0.99F;
            this.dz *= 0.99F;
            this.dy *= -0.5F;
         }

         this.x += this.dx;
         this.y += this.dy;
         this.z += this.dz;
         this.dx *= 0.998F;
         this.dy -= 3.1E-5F;
         this.dz *= 0.998F;
      }
   }
}
