// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.hud;



import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * 给原本画在固定位置的内置元素（通知、ArrayList）加上可拖动的偏移与缩放。
 * 偏移按屏幕比例保存（换分辨率后位置相对不变），缩放以 anchor 为原点。
 */
public final class HudTransform {
   public final SliderValue scale;
  /** 偏移（屏幕宽高的比例）。 */
   public float offsetX;
   public float offsetY;
   private boolean pushed;

  /** 默认缩放范围 50%–200%（ArrayList、通知等普通 HUD）。 */
   public HudTransform() {
      this(0.5F, 2.0F);
   }

  /** 自定义缩放范围：胜利横幅这类可以放得很大的元素用（100% 恒为默认大小）。 */
   public HudTransform(float minScale, float maxScale) {
      this.scale = new SliderValue("Scale", 1.0F, minScale, maxScale, 0.05F, null);
   }

   public boolean isIdentity() {
      return this.offsetX == 0.0F && this.offsetY == 0.0F && Math.abs(this.scale.getValue() - 1.0F) < 1.0E-3F;
   }

   public float dx(float screenW) {
      return this.offsetX * screenW;
   }

   public float dy(float screenH) {
      return this.offsetY * screenH;
   }

  /** 在原坐标系里以 (ax, ay) 为锚点：先缩放，再整体平移。 */
   public void begin(float ax, float ay, float screenW, float screenH) {
      this.pushed = !this.isIdentity();
      if (!this.pushed) {
         return;
      }

      float s = this.scale.getValue();
      GlStateManager.pushMatrix();
      GlStateManager.translate(ax + this.dx(screenW), ay + this.dy(screenH), 0.0F);
      GlStateManager.scale(s, s, 1.0F);
      GlStateManager.translate(-ax, -ay, 0.0F);
      if (Math.abs(s - 1.0F) > 1.0E-3F) {
         FontRenderer.linearFilter = true;
      }
   }

   public void end() {
      if (this.pushed) {
         FontRenderer.linearFilter = false;
         GlStateManager.popMatrix();
         this.pushed = false;
      }
   }

  /** 把原坐标系里的矩形换到屏幕上。 */
   public float[] apply(float[] r, float ax, float ay, float screenW, float screenH) {
      float s = this.scale.getValue();
      float x = ax + (r[0] - ax) * s + this.dx(screenW);
      float y = ay + (r[1] - ay) * s + this.dy(screenH);
      return new float[]{x, y, r[2] * s, r[3] * s};
   }

  /** 拖动：让屏幕上的矩形左上角落到 (x, y)。 */
   public void moveTo(float[] base, float ax, float ay, float x, float y, float screenW, float screenH) {
      float s = this.scale.getValue();
  // keep it on screen: an element dragged or nudged off the edge could never be clicked again
      x = Math.max(0.0F, Math.min(screenW - base[2] * s, x));
      y = Math.max(0.0F, Math.min(screenH - base[3] * s, y));
      float nx = ax + (base[0] - ax) * s;
      float ny = ay + (base[1] - ay) * s;
      this.offsetX = (x - nx) / screenW;
      this.offsetY = (y - ny) / screenH;
   }
}
