package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Framebuffer;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.Chams;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Chams：玩家站在一堵齐腰的矮墙后面——墙后的部分以 Invisible 色透出来（透视），露在墙外的部分是 Visible 色，与游戏内
 * RendererLivingEntity 的两遍绘制同样的层次（先关深度画 Invisible，再开深度画 Visible）。
 * Mode = Color：纯色无光照；CSGO：保留光照明暗（纹理组合器让 RGB 只取光照后的顶点色，再乘上 Chams 颜色）。Rainbow 与游戏内同一公式。
 * 实现：场景渲染两次——一次完整的（Invisible 剪影），一次在玩家之后用深度测试把墙“擦”掉挡住的部分（Visible 剪影，边界与几何完全一致）。
 */
final class ChamsPreview extends PlayerPreview {
  /** 矮墙：玩家前方 0.55 格、宽 1.8、高 1.05、厚 0.16。 */
   private static final float WALL_Z0 = 0.47F;
   private static final float WALL_Z1 = 0.63F;
   private static final float WALL_HW = 0.9F;
   private static final float WALL_H = 1.05F;
   private final Chams chams;

   ChamsPreview(Chams m) {
      super(m, 14.0F);
      this.chams = m;
  // 投影单独画（剪影只取玩家的 alpha）
      this.scene.floor = false;
   }

   @Override
   public String subtitle() {
      return this.chams.getModeValue().getValue();
   }

   private int color(boolean visible) {
      if (this.chams.getRainbow().get()) {
         long ms = PreviewUtil.module(Interface.class).speedValue.getValue().longValue() * 15L;
         return ColorUtil.getRainbow(925, (int)(System.currentTimeMillis() / Math.max(1L, ms)));
      }

      return (visible ? this.chams.getVisibleColorValue() : this.chams.getInvisibleColorValue()).get().getRGB();
   }

   @Override
   public void draw(Stage s) {
      if (!Scene.available()) {
         super.draw(s);
         return;
      }

      this.scene.update(s, motionSetting().get(), this.blockSize, this.feetMargin);
      boolean shaded = this.chams.getModeValue().is("CSGO");
  // 1) 墙（世界里的方块先画）+ 脚下投影
      this.scene.overlay(s, () -> {
         Fx3D.depth(false);
         Fx3D.disc(0.0F, 0.002F, 0.0F, 0.62F, 0x70000000, 0x00000000);
         Fx3D.box(-WALL_HW, 0.0F, WALL_Z0, WALL_HW, WALL_H, WALL_Z1, 0x7A1A1E28, 0x00000000, 0.0F);
  // 墙顶一条柔和的高光，交代体积
         Fx3D.strip(new float[][]{{-WALL_HW, WALL_H, WALL_Z1}, {WALL_HW, WALL_H, WALL_Z1}}, new int[]{0x40FFFFFF}, 0.8F);
      });
  // 2) 完整剪影：Invisible 色（关深度那一遍，盖在墙上面透出来）
      Framebuffer full = this.render(shaded, false);
      this.paste(s, full, this.color(false), shaded);
  // 3) 墙外的部分：Visible 色（开深度那一遍）
      Framebuffer front = this.render(shaded, true);
      this.paste(s, front, this.color(true), shaded);
   }

  /**
  * 渲染场景；erase = 在玩家之后画墙（深度测试，混合 ZERO / 1−srcA）把被墙挡住的像素清掉。
  * shaded：1.8 用纹理组合器把 RGB 换成光照后的顶点色；1.21 换成 Chams 的带光照纯色渲染类型（白色，只剩明暗）。
  */
   private Framebuffer render(boolean shaded, boolean erase) {
      return this.scene.render(erase ? () -> {
         Fx3D.depth(true);
         GlStateManager.tryBlendFuncSeparate(0, 771, 0, 771);
         Fx3D.box(-WALL_HW, 0.0F, WALL_Z0, WALL_HW, WALL_H, WALL_Z1, 0xFF000000, 0x00000000, 0.0F);
         Fx3D.normalBlend();
      } : null, shaded ? t -> wtf.moonlight.util.render.entity.EntityFx.CHAMS_LIT : null);
   }

  /**
  * 贴回：Color 模式 = 单色剪影；CSGO 模式 = 帧缓冲（预乘的灰度明暗）× Chams 颜色。
  */
   private void paste(Stage s, Framebuffer fb, int argb, boolean shaded) {
      Color c = new Color(argb, true);
      if (!shaded) {
         SceneComposite.draw(s, fb, c);
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      float ps = s.gui.getPixelScale();
      float off = s.gui.getDrawOffsetY();
      float tw = fb.framebufferTextureWidth;
      float th = fb.framebufferTextureHeight;
      float u0 = s.x * ps / tw;
      float u1 = (s.x + s.w) * ps / tw;
      float v0 = (mc.getWindow().getHeight() - (s.y + off) * ps) / th;
      float v1 = (mc.getWindow().getHeight() - (s.y + s.h + off) * ps) / th;
      float a = c.getAlpha() / 255.0F * s.alpha;
      s.scissor(s.x, s.y, s.w, s.h);
      try {
  // 预乘：颜色和 alpha 都乘同一个透明度
         int color = new Color(c.getRed() / 255.0F * a, c.getGreen() / 255.0F * a, c.getBlue() / 255.0F * a, a).getRGB();
         wtf.moonlight.util.render.engine.Draw2D.texture(wtf.moonlight.util.render.engine.MoonPipelines.SHAPE_TEX_PREMUL, fb.target().texture(),
            s.x, s.y, s.w, s.h, u0, v0, u1, v1, color);
      } finally {
         RenderUtil.stopGlScissor();
      }
   }
}
