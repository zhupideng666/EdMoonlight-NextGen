// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;

import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.impl.visual.MotionBlur;
import wtf.moonlight.util.render.RenderUtil;

/**
 * MotionBlur：一颗主题色的光球沿 ∞ 形轨迹忽快忽慢地运动，身后是运动模糊的残影。
 * 与游戏内同一个模型：motion_blur 着色器每帧 out = mix(上一帧, 本帧, f)，f = 1 - min(Amount / 10, 0.9)，
 * 所以 n 帧前的画面权重 = f · (1 - f)^n（Amount 越大保留越多、拖尾越长，当前帧本身也越淡）。残影按实际帧率逐帧回溯。
 */
final class MotionBlurPreview extends Preview {
   private static final int MAX_GHOSTS = 120;
   private final MotionBlur blur;

   MotionBlurPreview(MotionBlur blur) {
      super(blur);
      this.blur = blur;
   }

   @Override
   public float height() {
      return 112.0F;
   }

   @Override
   public String subtitle() {
      return "Amount " + Math.round(this.blur.amount.getValue());
   }

   /** 轨迹：∞ 形（李萨如 1:2），相位按 sin 加减速，经过中间最快。 */
   private float[] path(Stage s, double t) {
      double p = t * 0.9 + Math.sin(t * 0.9) * 0.55;
      float rx = s.w / 2.0F - 26.0F;
      float ry = (s.h - 34.0F) / 2.0F;
      float cx = s.cx();
      float cy = s.y + 18.0F + (s.h - 26.0F) / 2.0F;
      return new float[]{cx + (float)Math.sin(p) * rx, cy + (float)Math.sin(p * 2.0) * ry * 0.8F};
   }

   @Override
   public void draw(Stage s) {
      float f = 1.0F - Math.min(this.blur.amount.getValue() / 10.0F, 0.9F);
      int fps = Math.max(30, Math.min(240, net.minecraft.client.Minecraft.getInstance().getFps()));
      double frame = 1.0 / fps;
      double t = s.now / 1000.0;
      int rgb = PreviewUtil.theme(0) & 0xFFFFFF;
      float r = 5.0F;
      s.scissor(s.x, s.y, s.w, s.h);
      PreviewGl.begin(s.alpha);
      try {
         // 暗底上用加色叠：各帧权重相加正好是着色器的指数滑动平均
         PreviewGl.additive(true);
         float keep = 1.0F - f;
         for (int n = MAX_GHOSTS; n >= 0; n--) {
            float wgt = f * (float)Math.pow(keep, n);
            if (wgt < 0.004F) {
               continue;
            }

            float[] p = this.path(s, t - n * frame);
            PreviewGl.dot(p[0], p[1], r, PreviewGl.withAlpha(rgb, Math.min(1.0F, wgt)));
         }

         // 当前位置的柔光（不参与模糊，只是让球更好认）
         float[] head = this.path(s, t);
         PreviewGl.disc(head[0], head[1], r * 3.2F, PreviewGl.withAlpha(rgb, 0.22F), rgb);
         PreviewGl.additive(false);
      } finally {
         PreviewGl.end();
         RenderUtil.stopGlScissor();
      }

      DropdownFont small = DropdownStyle.small();
      int frames = f >= 0.99F ? 1 : (int)Math.ceil(Math.log(0.004 / f) / Math.log(1.0F - f));
      String text = Math.max(1, frames) + " frames  ·  " + fps + " fps";
      small.drawString(text, s.x + 8.0F, DropdownStyle.textY(small, s.y + s.h - 8.0F), DropdownStyle.TEXT_FAINT.getRGB());
   }
}
