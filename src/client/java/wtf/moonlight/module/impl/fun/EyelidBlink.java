package wtf.moonlight.module.impl.fun;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 眨眼：每隔几秒眼皮从上下合一下，短暂地"眯眼"。
 * 半透明眼皮只是暗一下，不会全黑；合眼期间 {@link Myopia} 的离焦会临时减轻
 * （{@link #myopiaRelief()} 给近视模块读），所以能瞥见一瞬更清楚的画面。
 * 但 {@link Floaters} 完全不读这里的值——眨眼清不掉飞蚊症。
 *
 * 类名叫 EyelidBlink 而不是 Blink：movement 分类下已有一个 {@code Blink}（卡瞬移/回弹），
 * 两者显示名不同（"Eyelid Blink" vs "Blink"），类名分开只为避免源码里重名混淆。
 */
@ModuleInfo(name = "Eyelid Blink", category = Categor.Fun)
public final class EyelidBlink extends Module {
   private static final RenderPipeline FILTER = PostFx.pipeline("blink", "InSampler");

   private final SliderValue interval = new SliderValue("Interval", 4.5F, 1.5F, 12.0F, 0.5F, this);
   private final SliderValue duration = new SliderValue("Duration", 0.34F, 0.15F, 0.8F, 0.01F, this);
   private final SliderValue relief = new SliderValue("Clear Vision", 0.55F, 0.0F, 1.0F, 0.05F, this);

   private RenderTarget scene;
   private long startMs;

   @Override
   public void onEnable() {
      this.startMs = System.currentTimeMillis();
   }

   @Override
   public void onDisable() {
      this.startMs = 0L;
   }

   /** 0 = 睁眼，1 = 完全合眼。开启期间只是墙钟时间的纯函数。 */
   public float amount() {
      if (!this.isEnabled()) {
         return 0.0F;
      }
      if (this.startMs == 0L) {
         this.startMs = System.currentTimeMillis();
      }
      long now = System.currentTimeMillis();
      float durMs = Math.max(60.0F, this.duration.getValue() * 1000.0F);
      float periodMs = Math.max(durMs + 250.0F, this.interval.getValue() * 1000.0F);
      float t = (float) ((now - this.startMs) % (long) periodMs);
      if (t >= durMs) {
         return 0.0F;
      }
      float u = t / durMs;
      // 合眼快（前 40%），睁开慢（后 60%）
      if (u < 0.4F) {
         return smooth(u / 0.4F);
      }
      return 1.0F - smooth((u - 0.4F) / 0.6F);
   }

   /** 1 = 完整离焦，眨眼时 < 1（给近视模块乘到强度上）。 */
   public float myopiaRelief() {
      return 1.0F - this.relief.getValue() * this.amount();
   }

   /** Hook: world (and hand) finished, before the GUI. */
   public void apply() {
      if (!this.isEnabled() || mc.level == null) {
         return;
      }
      float a = this.amount();
      if (a <= 0.001F) {
         return;
      }
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      int width = main.width, height = main.height;
      if (width <= 2 || height <= 2) {
         return;
      }

      this.scene = PostFx.ensure(this.scene, "blink scene", width, height);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
         main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, width, height);

      float[] p = new float[64];
      p[0] = a;
      PostFx.run(FILTER, main.getColorTextureView(), p, false, "InSampler", this.scene.getColorTextureView());
   }

   private static float smooth(float x) {
      x = Math.max(0.0F, Math.min(1.0F, x));
      return x * x * (3.0F - 2.0F * x);
   }
}
