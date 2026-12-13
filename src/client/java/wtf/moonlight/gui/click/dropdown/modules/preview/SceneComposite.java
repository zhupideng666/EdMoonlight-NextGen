package wtf.moonlight.gui.click.dropdown.modules.preview;

import java.awt.Color;
import net.minecraft.client.Minecraft;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.impl.visual.GlowESP;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.MoonPipelines;
import wtf.moonlight.util.render.legacy.Framebuffer;

/** 把场景帧缓冲贴回舞台：原样 / 单色剪影（Chams、DeadEffect）/ GlowESP 光晕。 */
public final class SceneComposite {
   private static Framebuffer glowA;
   private static Framebuffer glowB;
  /** GameTest: last glow result. */
   public static com.mojang.blaze3d.pipeline.RenderTarget lastGlow;

   private SceneComposite() {
   }

  /** 原样贴回（预乘混合，乘卡片透明度，裁剪到舞台）。 */
   public static void draw(Preview.Stage s, Framebuffer fb) {
      draw(s, fb, null);
   }

  /**
  * tint != null 时只取帧缓冲的 alpha，颜色换成 tint（剪影）：RGB = 常量色、A = 纹理 alpha × 常量 alpha。
  * EdMoonlight 1.21：1.8 的纹理组合器换成两个着色器管线（预乘 / 剪影）。
  */
   public static void draw(Preview.Stage s, Framebuffer fb, Color tint) {
      if (fb == null) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      float ps = s.gui.getPixelScale();
      float off = s.gui.getDrawOffsetY();
      float tw = fb.framebufferTextureWidth;
      float th = fb.framebufferTextureHeight;
      float u0 = s.x * ps / tw;
      float u1 = (s.x + s.w) * ps / tw;
  // 帧缓冲纹理原点在左下
      float v0 = (mc.getWindow().getHeight() - (s.y + off) * ps) / th;
      float v1 = (mc.getWindow().getHeight() - (s.y + s.h + off) * ps) / th;
      s.scissor(s.x, s.y, s.w, s.h);
      try {
         if (tint == null) {
            int a = Math.round(255.0F * s.alpha);
            Draw2D.texture(MoonPipelines.SHAPE_TEX_PREMUL, fb.target().texture(), s.x, s.y, s.w, s.h, u0, v0, u1, v1, a << 24 | a << 16 | a << 8 | a);
         } else {
            int a = Math.round(tint.getAlpha() * s.alpha);
            Draw2D.texture(MoonPipelines.SHAPE_TEX_TINT, fb.target().texture(), s.x, s.y, s.w, s.h, u0, v0, u1, v1,
               a << 24 | tint.getRed() << 16 | tint.getGreen() << 8 | tint.getBlue());
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

  /** GlowESP 光晕：对场景帧缓冲（当遮罩）跑模块自己的描边 + 模糊着色器，再贴回。场景应关闭 floor。 */
   public static void glow(Preview.Stage s, GlowESP glow, Framebuffer mask) {
      glowA = Framebuffer.ensure(glowA);
      glowA.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
      glowB = Framebuffer.ensure(glowB);
      glowB.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
      com.mojang.blaze3d.pipeline.RenderTarget result = lastGlow = glow.renderPreviewGlow(mask.target().renderTarget(), glowA.target().renderTarget(), glowB.target().renderTarget());
      draw(s, result == glowA.target().renderTarget() ? glowA : glowB);
   }

  /** 卡片透明度对应的 DropdownStyle 颜色（便于在 2D 叠加里用）。 */
   static Color faded(Color c) {
      return DropdownStyle.fade(c);
   }
}
