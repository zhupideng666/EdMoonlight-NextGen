// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.module.impl.visual.Breadcrumbs;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * Breadcrumbs：脚底一串正对镜头的小圆点（RenderUtil.renderBreadCrumbs 的样式：0.7 实心 + 4 格内 1.4 / 20 格内 2.3 两层淡光晕，
 * ×0.04 缩放，Interface color(0)，透视不被遮挡）。Live：原地走路，点按走路速度（每 tick 0.216 格）向身后流走；
 * Still：停住后留下的一小段弯曲轨迹。点数 = Time（Timeout 开）或最多 60 个（Timeout 关，游戏里不限长）。
 * 镜头默认斜 35°：正后方的轨迹在正视时会竖着穿过身体，斜一点才看得出是“身后的一条路”。
 */
final class BreadcrumbsPreview extends PlayerPreview {
   /** 走路每 tick 位移（格）：游戏里每 tick 记一个点，所以就是点间距。 */
   private static final float STEP = 0.216F;
   private static final float YAW = 35.0F;
   private final Breadcrumbs crumbs;

   BreadcrumbsPreview(Breadcrumbs crumbs) {
      super(crumbs, 18.0F);
      this.crumbs = crumbs;
      this.scene.viewYaw = YAW;
      this.angle();
   }

   /** 复位 = 回到斜 35° 的默认机位（Scene 只会回到 0°，这里补一次拖动）。 */
   private void angle() {
      this.scene.drag(YAW / 1.1F, 0.0F);
   }

   @Override
   public void reset() {
      super.reset();
      this.angle();
   }

   private int count() {
      BoolValue on = FxQuad.setting(this.crumbs, "Timeout", BoolValue.class);
      SliderValue time = FxQuad.setting(this.crumbs, "Time", SliderValue.class);
      if (on != null && !on.get()) {
         return 60;
      }

      return Math.max(1, Math.min(60, time == null ? 15 : time.getValue().intValue()));
   }

   @Override
   protected void overlay(Stage s) {
      this.scene.overlay(s, () -> {
         int n = this.count();
         float m = this.scene.motion();
         // 走路时整条轨迹每 tick 后移一个点距，连续滚动；最远的点渐隐着离开
         float phase = this.scene.seconds() * 20.0F % 1.0F;
         int color = PreviewUtil.theme(0);
         int rgb = color & 0xFFFFFF;
         for (int i = 0; i < n; i++) {
            float d = (i + phase * m) * STEP;
            // Still 的弯曲轨迹：从脚后方开始，往身后一侧拐过去
            float a = i / (float)Math.max(1, n - 1);
            float sx = (float)Math.sin(a * 1.9F) * 0.55F * Math.min(1.0F, n / 12.0F);
            float sz = -0.25F - i * STEP * 0.85F;
            float lx = sx * (1.0F - m);
            float lz = sz * (1.0F - m) + (-0.15F - d) * m;
            float fade = m > 0.0F && i == n - 1 ? 1.0F - phase * m : 1.0F;
            // 与模块相同：距离按 getDistance(x, y - 1, z) 算（点在脚底，所以竖直方向恒差 1 格）
            float dist = (float)Math.sqrt(lx * lx + lz * lz + 1.0F);
            Fx3D.billboard(lx, 0.02F, lz);
            if (dist < 20.0F) {
               FxQuad.dot(0.0F, 0.0F, 2.3F * 0.04F, PreviewUtil.withAlpha(30 << 24 | rgb, fade));
            }

            if (dist < 4.0F) {
               FxQuad.dot(0.0F, 0.0F, 1.4F * 0.04F, PreviewUtil.withAlpha(50 << 24 | rgb, fade));
            }

            FxQuad.dot(0.0F, 0.0F, 0.7F * 0.04F, PreviewUtil.withAlpha(0xFF000000 | rgb, fade));
            Fx3D.endBillboard();
         }
      });
   }
}
