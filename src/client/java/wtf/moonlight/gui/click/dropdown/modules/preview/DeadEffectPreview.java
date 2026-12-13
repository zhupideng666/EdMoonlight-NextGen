package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Framebuffer;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.module.impl.visual.DeadEffect;
import wtf.moonlight.util.render.RenderUtil;

/**
 * DeadEffect：循环重播“死亡”——玩家站 ~1 秒，然后原地留下一个 Color 着色的灵魂剪影，向上飘 Max Offset 并淡出，再重来。
 * 游戏里鬼影 alpha 从 180 开始、每帧减 180/Speed × (1/20)（≈ Speed/3 秒淡完，同时上升 Max Offset），平面着色、无光照；
 * 预览把时长压到 Speed × 0.04 秒（默认 0.8s→ 限 1.2..3.5s），上升高度超过 1 格后渐近封顶 2.4 格以免飞出舞台。
 * Live 模式下鬼影定格在死亡那一刻的姿势（复制当时的场景帧缓冲），Still 时直接用当前场景（可跟着拖动转视角）。
 */
final class DeadEffectPreview extends PlayerPreview {
   private static final float IDLE = 1.0F;
   private static Framebuffer ghost;
   private final DeadEffect effect;
   private float cycleStart = -1.0F;
   private boolean captured;

   DeadEffectPreview(DeadEffect m) {
      super(m, 6.0F);
      this.effect = m;
  // 鬼影要往上飘，人略缩小、给头顶留出空间
      this.blockSize = 42.0F;
      this.feetMargin = 18.0F;
  // 投影另外画：否则会被剪影一起着色、跟着飘上去
      this.scene.floor = false;
   }

   @Override
   public String[] chips() {
      return new String[]{super.chips()[0], "Replay"};
   }

   @Override
   public boolean chipActive(int i) {
      return i == 0 && super.chipActive(0);
   }

   @Override
   public void chipClicked(int i) {
      if (i == 0) {
         super.chipClicked(0);
      } else {
         this.replay();
      }
   }

   @Override
   public void reset() {
      super.reset();
      this.replay();
   }

   private void replay() {
      this.cycleStart = -1.0F;
   }

  /** 鬼影阶段时长（秒）。 */
   private float duration() {
      return Math.max(1.2F, Math.min(3.5F, this.effect.speed.getValue() * 0.04F));
   }

  /** 预览里的上升高度（格）：≤1 格照原值，之上渐近 2.4。 */
   private float rise() {
      float o = this.effect.maxOffset.getValue();
      return o <= 1.0F ? o : 1.0F + 1.4F * (1.0F - (float)Math.exp(-(o - 1.0F) / 1.4F));
   }

   @Override
   protected void composite(Stage s, Framebuffer fb) {
  // 脚下投影（不进帧缓冲，免得被鬼影着色）
      this.scene.overlay(s, () -> Fx3D.disc(0.0F, 0.002F, 0.0F, 0.62F, 0x70000000, 0x00000000));
      SceneComposite.draw(s, fb);
      float t = this.scene.seconds();
      if (this.cycleStart < 0.0F) {
         this.cycleStart = t;
      }

      float dur = this.duration();
      float local = t - this.cycleStart;
      if (local >= IDLE + dur + 0.25F) {
         this.cycleStart = t;
         local = 0.0F;
      }

      if (local < IDLE) {
         this.captured = false;
         return;
      }

      float k = Math.min(1.0F, (local - IDLE) / dur);
      if (k >= 1.0F) {
         return;
      }

      boolean live = this.scene.motion() > 0.0F;
      if (live && !this.captured) {
         this.copy(fb);
         this.captured = true;
      }

      Framebuffer src = live && ghost != null ? ghost : fb;
  // 与模块一致：alpha 180 → 0 线性、高度线性上升
      float alpha = 180.0F / 255.0F * (1.0F - k);
      float[] foot = this.scene.project(0.0F, 0.0F, 0.0F);
      float[] up = this.scene.project(0.0F, this.rise() * k, 0.0F);
      Color c = this.effect.color.getValue();
      Color tint = new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.round(c.getAlpha() * alpha));
      GlStateManager.pushMatrix();
      GlStateManager.translate(up[0] - foot[0], up[1] - foot[1], 0.0F);
      try {
         SceneComposite.draw(s, src, tint);
      } finally {
         GlStateManager.popMatrix();
      }
   }

  /** 把场景帧缓冲原样复制一份（鬼影定格用）。 */
   private void copy(Framebuffer src) {
      ghost = Framebuffer.ensure(ghost);
      ghost.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
      com.mojang.blaze3d.pipeline.RenderTarget from = src.target().renderTarget();
      com.mojang.blaze3d.pipeline.RenderTarget to = ghost.target().renderTarget();
      com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder()
         .copyTextureToTexture(from.getColorTexture(), to.getColorTexture(), 0, 0, 0, 0, 0, Math.min(from.width, to.width), Math.min(from.height, to.height));
   }
}
