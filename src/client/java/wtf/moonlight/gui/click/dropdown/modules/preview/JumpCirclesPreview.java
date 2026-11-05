// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;
import wtf.moonlight.Client;

import net.minecraft.resources.Identifier;

import java.awt.Color;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.JumpCircles;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.ColorUtil;

/**
 * JumpCircles：每 1.6 秒在脚下“落地”一次，生成一个与游戏内同样缓动（弹性放大 → 回缩、边转边淡）的贴图圆，
 * 贴图（含 CubicalPieces / Leeches 帧动画）、Radius、Deepest Light 光柱、颜色（Interface color 偏白 10%）都取模块当前设置。
 * Max Time 换算成预览里的 1..2 秒寿命（游戏里 2..8 秒太长，看不出循环）。
 */
final class JumpCirclesPreview extends PlayerPreview {
   private static final Identifier JUMP_CIRCLE = Client.id("texture/newjumpcircles/default/circle.png");
   private static final Identifier JUMP_KONCHAL = Client.id("texture/newjumpcircles/default/konchal.png");
   private static final float INTERVAL = 1.6F;
   private final JumpCircles circles;

   JumpCirclesPreview(JumpCircles circles) {
      super(circles, 20.0F);
      this.circles = circles;
      // Radius 最大 3 格、弹性还会超出一点：比默认镜头稍远，整圈都在舞台里
      this.blockSize = 40.0F;
   }

   private String texture() {
      ListValue v = FxQuad.setting(this.circles, "Texture", ListValue.class);
      return v == null ? "Leeches" : v.getValue();
   }

   private float slider(String name, float def) {
      SliderValue v = FxQuad.setting(this.circles, name, SliderValue.class);
      return v == null ? def : v.getValue();
   }

   @Override
   public String subtitle() {
      return this.texture();
   }

   @Override
   protected void fx3d(Stage s) {
      float now = this.scene.seconds();
      // 游戏里的 "Max TIme"（2000..8000ms）→ 预览寿命 1..2 秒
      float life = 1.0F + FxQuad.clamp01((this.slider("Max TIme", 3000.0F) - 2000.0F) / 6000.0F);
      float radius = this.slider("Radius", 2.0F);
      BoolValue deep = FxQuad.setting(this.circles, "Deepest Light", BoolValue.class);
      float light = deep == null || deep.get() ? 1.0F : 0.0F;
      String tex = this.texture();
      float strength = 0.0F;
      if (light > 0.0F) {
         strength = switch (tex) {
            case "Circle" -> 0.1F;
            case "KonchalEbal", "CubicalPieces" -> 0.075F;
            case "Leeches" -> 0.2F;
            default -> 0.0F;
         };
      }

      int first = (int)Math.floor((now - life) / INTERVAL) + 1;
      int last = (int)Math.floor(now / INTERVAL);
      FxQuad.beginGlow();
      try {
         for (int k = Math.max(0, first); k <= last; k++) {
            float delta = (now - k * INTERVAL) / life;
            if (delta >= 0.0F && delta < 1.0F) {
               this.doCircle(tex, radius, 1.0F - delta, k * 30, light, strength);
            }
         }
      } finally {
         FxQuad.endGlow();
      }
   }

   /** 与 JumpCircles.doCircle 相同的缓动 / 颜色 / 光柱；位置换成脚底（模型空间原点）。 */
   private void doCircle(String tex, float radius, float var4, int index, float light, float strength) {
      float var9 = JumpCircles.valWave01(1.0F - var4);
      float var10 = (float)JumpCircles.easeOutCirc(JumpCircles.valWave01(1.0F - var4));
      if (var4 < 0.5F) {
         var10 *= (float)JumpCircles.easeInOutExpo(var10);
      }

      float size = (float)((var4 > 0.5F ? JumpCircles.easeOutElastic(var9 * var9) : JumpCircles.easeOutBack(var9)) * radius);
      double rot = JumpCircles.easeInOutElastic(var9) * 90.0 / (1.0 + var9);
      int color = ColorUtil.getOverallColorFrom(PreviewUtil.module(Interface.class).color(), new Color(255, 255, 255, (int)(255.0F * var10)).getRGB(), 0.1F);
      final float alpha = var10;
      FxQuad.withTexture(this.frame(tex, index, var4), () -> {
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.0F, 0.005F, 0.0F);
         GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
         FxQuad.quad(0.0F, 0.0F, size, (float)rot, color, color, color, color);
         GlStateManager.popMatrix();
         if (light > 0.0F && strength > 0.0F) {
            // 光柱：40 层逐渐变大、变暗的水平贴图，叠出向上散开的光
            GlStateManager.pushMatrix();
            GlStateManager.translate(0.0F, 0.005F, 0.0F);
            GlStateManager.rotate((float)rot, 0.0F, 1.0F, 0.0F);
            float layers = 40.0F;
            float height = size / 3.5F;
            float spread = size / 7.0F;
            float k = strength * light;
            GL11.glBegin(GL11.GL_QUADS);
            for (int i = 1; i < (int)layers; i++) {
               float f = i / layers;
               float y = height * i / layers - height / layers;
               float dim = MathUtil.lerp(alpha * k, 0.0F, f);
               if (dim * 255.0F >= 1.0F) {
                  float w = (size + (float)JumpCircles.easeOutCirc(JumpCircles.valWave01(f - 1.5F / layers)) * spread) / 2.0F;
                  Fx3D.color(ColorUtil.darker(color, dim));
                  GL11.glTexCoord2f(0.0F, 0.0F);
                  GL11.glVertex3f(-w, y, -w);
                  GL11.glTexCoord2f(0.0F, 1.0F);
                  GL11.glVertex3f(-w, y, w);
                  GL11.glTexCoord2f(1.0F, 1.0F);
                  GL11.glVertex3f(w, y, w);
                  GL11.glTexCoord2f(1.0F, 0.0F);
                  GL11.glVertex3f(w, y, -w);
               }
            }

            GL11.glEnd();
            GlStateManager.popMatrix();
         }
      });
   }

   /** 与 JumpCircles.jumpTexture 相同的选帧：Leeches 按寿命进度（+0.6 相位），CubicalPieces 按真实时间 1.5 秒一轮。 */
   @SuppressWarnings("unchecked")
   private Identifier frame(String tex, int index, float progress) {
      if (!tex.equals("CubicalPieces") && !tex.equals("Leeches")) {
         return tex.equals("Circle") ? JUMP_CIRCLE : JUMP_KONCHAL;
      }

      List<Identifier> frames = this.circles.animatedGroups[tex.equals("CubicalPieces") ? 0 : 1];
      boolean leeches = tex.equals("Leeches");
      float p = (leeches ? progress + 0.6F : progress) % 1.0F;
      if (!leeches) {
         p = (float)((System.currentTimeMillis() + index) % 1500L) / 1500.0F;
      }

      return frames.isEmpty() ? JUMP_CIRCLE : frames.get(Math.min((int)(p * (frames.size() - 0.5F)), frames.size() - 1));
   }
}
