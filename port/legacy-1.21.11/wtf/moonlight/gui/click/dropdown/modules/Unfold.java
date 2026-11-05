// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules;



import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.MoonIcon;

/**
 * 三栏的切换动画：新内容从被点的地方展开。
 * 切换分类时中栏从被点的分类那一行展开，切换模块时右栏从被点的模块那一行展开。
 * 每个块（行 / 卡片 / 标题）先挤在锚点附近，再沿弹簧回到自己的位置；离锚点越远出发越晚，于是像涟漪一样向上下两侧散开。
 * 同时锚点处亮起一团很淡的月光，随展开向上下拉长并消散。旧内容不做退场，直接让位，不会两套内容叠在一起。
 */
public final class Unfold {
   /** 出发时离锚点的比例：0 = 从锚点出发，1 = 就在原位。 */
   private static final float PULL = 0.18F;
   /** 每离锚点 1 个虚拟单位多延迟的毫秒数，延迟上限。 */
   private static final float DELAY_PER_UNIT = 0.9F;
   private static final float MAX_DELAY = 150.0F;
   private static final float FADE_MS = 150.0F;
   private static final float MAX_TRAVEL = 70.0F;
   private static final float GLOW_MS = 520.0F;
   private static final float DURATION = 560.0F;
   private long startedAt;
   private float anchorY = Float.NaN;

   public void start(float anchorY) {
      this.anchorY = anchorY;
      this.startedAt = System.currentTimeMillis();
   }

   /** 没有锚点（如搜索时自动跳到第一个匹配项）：直接到位。 */
   public void snap() {
      this.anchorY = Float.NaN;
   }

   public boolean active() {
      return Widgets.animated() && !Float.isNaN(this.anchorY) && System.currentTimeMillis() - this.startedAt < DURATION;
   }

   /** 前半程关闭悬停反馈，避免块从鼠标下滑过时闪高亮。 */
   public boolean settling() {
      return this.active() && System.currentTimeMillis() - this.startedAt < DURATION * 0.55F;
   }

   /** 中心在 centerY 的块当前的 {纵向偏移, 透明度}。 */
   public float[] motion(float centerY) {
      if (!this.active()) {
         return new float[]{0.0F, 1.0F};
      }

      float dist = Math.abs(centerY - this.anchorY);
      float t = System.currentTimeMillis() - this.startedAt - Math.min(MAX_DELAY, dist * DELAY_PER_UNIT);
      // 出发点：挤向锚点，但最远只走 MAX_TRAVEL，远处的块不会横穿整栏
      float start = Math.max(-MAX_TRAVEL, Math.min(MAX_TRAVEL, (this.anchorY - centerY) * (1.0F - PULL)));
      if (t <= 0.0F) {
         return new float[]{start, 0.0F};
      }

      float p = DropdownGUI.springStep(t / 1000.0F, 19.0F, 0.72F);
      float offset = start * (1.0F - p);
      return new float[]{offset, Widgets.smooth(t / FADE_MS)};
   }

   /** 锚点处的柔光（由调用方裁剪到栏内）。 */
   public void drawGlow(float x, float w, float top, float h) {
      if (!this.active() || !DropdownStyle.setting().dropdownGlow.get()) {
         return;
      }

      float t = (System.currentTimeMillis() - this.startedAt) / GLOW_MS;
      if (t >= 1.0F) {
         return;
      }

      // 以锚点为中心的一团柔光：竖向随展开拉长，同时变淡。
      // 用径向渐变纹理拉成椭圆，四周都是平滑衰减到 0，没有任何硬边（之前两条光带的亮边朝外，扫动时看起来像一条线）。
      // 宽度小于栏宽，不会被栏的裁剪切出竖直边。
      float ease = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
      float height = 40.0F + ease * Math.max(80.0F, h * 0.9F);
      int a = Math.round(40.0F * (1.0F - t) * Math.min(1.0F, t * 5.0F));
      if (a <= 1) {
         return;
      }

      MoonIcon.drawGlow(x + w / 2.0F, this.anchorY, w * 0.86F, height, Widgets.accent(a));
   }
}
