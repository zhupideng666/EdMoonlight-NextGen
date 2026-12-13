package wtf.moonlight.module.impl.visual;

import wtf.moonlight.util.render.ColorUtil;
import com.cubk.EventTarget;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.neon.NeonPalette;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.Draw2D;

/** 光污染：屏幕四边一圈流动的霓虹边光（只在边缘，不挡中间）；受伤时闪红。 */
@ModuleInfo(name = "ScreenGlow", category = Categor.Visual)
public final class ScreenGlow extends Module {
   private final ListValue palette = new ListValue("Palette", NeonPalette.MODES, "Rainbow", this);
   private final SliderValue size = new SliderValue("Size", 26.0F, 6.0F, 80.0F, 1.0F, this);
   private final SliderValue alpha = new SliderValue("Alpha", 0.45F, 0.1F, 1.0F, 0.05F, this);
   private final SliderValue speed = new SliderValue("Speed", 1.0F, 0.2F, 3.0F, 0.1F, this);
   private final BoolValue breathe = new BoolValue("Breathe", true, this);
   private final BoolValue hurtFlash = new BoolValue("Hurt Flash", true, this);
   private final BoolValue hideInGui = new BoolValue("Hide In GUI", true, this);

   private static final int SEG = 24;

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (!this.isEnabled()) return;
      if (event.graphics() == null || mc.player == null) return;
      if (this.hideInGui.get() && mc.gui.screen() != null) return;
      float w = event.scaledResolution().getScaledWidth();
      float h = event.scaledResolution().getScaledHeight();
      float s = this.size.getValue();
      String pal = this.palette.getValue();
      float spd = this.speed.getValue();

      float a = this.alpha.getValue();
      if (this.breathe.get()) {
         a *= 0.7F + 0.3F * (float) Math.sin(System.currentTimeMillis() / 1000.0 * 2.2 * spd);
      }
      float hurt = this.hurtFlash.get() && mc.player.hurtTime > 0 ? mc.player.hurtTime / 10.0F : 0.0F;
      float alphaOut = Math.min(1.0F, a + hurt * 0.4F);

  // 周长上按位置取色：上边 0..0.25，右边 0.25..0.5，下边 0.5..0.75（反向），左边 0.75..1（反向）
      for (int i = 0; i < SEG; i++) {
         float f0 = (float) i / SEG, f1 = (float) (i + 1) / SEG;
         int c0 = tint(NeonPalette.color(pal, f0 * 0.25F, spd * 0.25F, alphaOut), hurt);
         int c1 = tint(NeonPalette.color(pal, f1 * 0.25F, spd * 0.25F, alphaOut), hurt);
         float x0 = w * f0, x1 = w * f1;
         Draw2D.gradient(x0, 0, x1 - x0, s, c0, c1, c0 & 0xFFFFFF, c1 & 0xFFFFFF);

         int r0 = tint(NeonPalette.color(pal, 0.25F + f0 * 0.25F, spd * 0.25F, alphaOut), hurt);
         int r1 = tint(NeonPalette.color(pal, 0.25F + f1 * 0.25F, spd * 0.25F, alphaOut), hurt);
         float y0 = h * f0, y1 = h * f1;
         Draw2D.gradient(w - s, y0, s, y1 - y0, r0 & 0xFFFFFF, r0, r1 & 0xFFFFFF, r1);

         int b0 = tint(NeonPalette.color(pal, 0.75F - f0 * 0.25F, spd * 0.25F, alphaOut), hurt);
         int b1 = tint(NeonPalette.color(pal, 0.75F - f1 * 0.25F, spd * 0.25F, alphaOut), hurt);
         Draw2D.gradient(x0, h - s, x1 - x0, s, b0 & 0xFFFFFF, b1 & 0xFFFFFF, b0, b1);

         int l0 = tint(NeonPalette.color(pal, 1.0F - f0 * 0.25F, spd * 0.25F, alphaOut), hurt);
         int l1 = tint(NeonPalette.color(pal, 1.0F - f1 * 0.25F, spd * 0.25F, alphaOut), hurt);
         Draw2D.gradient(0, y0, s, y1 - y0, l0, l0 & 0xFFFFFF, l1, l1 & 0xFFFFFF);
      }
   }

   private static int tint(int color, float hurt) {
      if (hurt <= 0.0F) return color;
      int alpha = color >>> 24;
      return (ColorUtil.mixRgb(color, 0xFFFF2040, Math.min(1.0F, hurt)) & 0xFFFFFF) | alpha << 24;
   }
}
