// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;

import java.util.Random;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.visual.DamageParticles;

/**
 * DamageParticles：每 1.5 秒从身体中部（碰撞箱半高、水平偏 −0.5..−0.1）冒出一个伤害数字，按模块的节奏上浮
 * （前 10 刻每刻 +ticks × 0.005 格，之后停住），第 21 刻消失；预览在最后 0.25 秒淡出。
 * 颜色同模块：普通 §e 黄、暴击 §c 红、回血 §a 绿，带 MC 式投影；数值一位小数，循环播放几种情况。
 * 字号按游戏里 0.03 格 / 像素换算（字高 8 像素 ≈ 0.24 格），用 DropdownFont 画（自动随卡片淡入淡出）。
 */
final class DamageParticlesPreview extends PlayerPreview {
   private static final float INTERVAL = 1.5F;
   private static final float LIFE = 21.0F / 20.0F;
   private static final float FADE = 0.25F;
   /** {文字颜色 RGB, 数值}：普通 / 暴击 / 普通 / 暴击 / 回血。 */
   private static final float[][] HITS = {{0xFFFF55, 1.5F}, {0xFF5555, 3.0F}, {0xFFFF55, 2.0F}, {0xFF5555, 4.5F}, {0x55FF55, 1.0F}};
   private final DropdownFont font = new DropdownFont(Fonts.interSemiBold, 15.0F);

   DamageParticlesPreview(DamageParticles particles) {
      super(particles, 0.0F);
   }

   @Override
   protected void overlay(Stage s) {
      float now = this.scene.seconds();
      int k = (int)Math.floor(now / INTERVAL);
      float age = now - k * INTERVAL;
      if (age >= LIFE) {
         return;
      }

      // 模块：location.y += ticks × 0.005（ticks = 1..10），连续化 = 0.0025 × t × (t + 1)
      float ticks = Math.min(10.0F, age * 20.0F);
      float rise = 0.0025F * ticks * (ticks + 1.0F);
      Random r = new Random(k * 31L + 7L);
      float x = -0.5F + r.nextInt(5) * 0.1F;
      float z = -0.5F + r.nextInt(5) * 0.1F;
      float y = Minecraft.getInstance().player.getBbHeight() / 2.0F + rise;
      float[] hit = HITS[Math.floorMod(k, HITS.length)];
      int rgb = (int)hit[0];
      String text = String.valueOf(DamageParticles.roundToPlace(hit[1], 1));
      float a = FxQuad.clamp01((LIFE - age) / FADE);
      if (a < 0.03F) {
         return;
      }

      float[] p = this.scene.project(x, y, z);
      // 游戏里文字底边贴在点上（y = −(FONT_HEIGHT − 1) 像素）：字高 8 像素 × 0.03 格
      float textH = 0.24F * this.scene.scale;
      float w = this.font.getStringWidth(text);
      float tx = p[0] - w / 2.0F;
      float cy = p[1] - textH / 2.0F;
      float shadow = 0.03F * this.scene.scale;
      float prev = DropdownStyle.alpha();
      DropdownStyle.setAlpha(prev * a);
      try {
         // MC drawStringWithShadow：投影色 = (rgb & 0xFCFCFC) >> 2，右下偏 1 像素
         this.font.drawString(text, tx + shadow, DropdownStyle.textY(this.font, cy) + shadow, 0xFF000000 | (rgb & 0xFCFCFC) >> 2);
         this.font.drawString(text, tx, DropdownStyle.textY(this.font, cy), 0xFF000000 | rgb);
      } finally {
         DropdownStyle.setAlpha(prev);
      }
   }
}
