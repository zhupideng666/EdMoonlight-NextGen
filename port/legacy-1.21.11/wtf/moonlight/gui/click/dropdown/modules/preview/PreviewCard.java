// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 设置栏顶部的预览卡：夜空底（深色渐变 + 几颗缓慢闪烁的星）+ 左上 PREVIEW 标题 + 右上胶囊 + 舞台内容。
 * 所有预览共用这一个外框，保证 30 多个模块的预览看起来是一套。
 */
public final class PreviewCard {
   private static final float CHIP_GAP = 4.0F;
   private final Preview preview;
   private final Preview.Stage stage = new Preview.Stage();
   private float[][] chipRects = new float[0][];
   private boolean dragging;
   private int lastMx;
   private int lastMy;

   private PreviewCard(Preview preview) {
      this.preview = preview;
   }

   /** 模块的预览卡；没有预览的模块返回 null。 */
   public static PreviewCard of(Module module) {
      Preview p = Previews.create(module);
      return p == null ? null : new PreviewCard(p);
   }

   public float height() {
      return this.preview.height();
   }

   public void draw(DropdownGUI gui, float x, float y, float w, int mx, int my) {
      float h = this.height();
      Preview.Stage s = this.stage;
      s.gui = gui;
      s.x = x;
      s.y = y;
      s.w = w;
      s.h = h;
      s.mx = mx;
      s.my = my;
      s.alpha = DropdownStyle.alpha();
      s.now = System.currentTimeMillis();
      s.hover = DropdownStyle.hovered(x, y, w, h, mx, my);
      if (this.dragging) {
         if (!Mouse.isButtonDown(0)) {
            this.dragging = false;
         } else {
            this.preview.drag(mx - this.lastMx, my - this.lastMy);
            this.lastMx = mx;
            this.lastMy = my;
         }
      }

      PreviewUtil.drawNightStage(x, y, w, h, s.now);
      gui.scissor(x, y, w, h);
      try {
         this.preview.draw(s);
      } finally {
         RenderUtil.stopGlScissor();
         DropdownStyle.setAlpha(s.alpha);
         PreviewUtil.resetState();
      }

      DropdownFont small = DropdownStyle.small();
      float ty = DropdownStyle.textY(small, y + 9.0F);
      small.drawString("PREVIEW", x + 8.0F, ty, DropdownStyle.TEXT_FAINT.getRGB());
      String sub = this.preview.subtitle();
      if (sub != null && !sub.isEmpty()) {
         float sx = x + 8.0F + small.getStringWidth("PREVIEW") + 6.0F;
         small.drawString(DropdownStyle.trim(small, sub, w * 0.45F), sx, ty, DropdownStyle.TEXT_DIM.getRGB());
      }

      this.drawChips(x, y, w, mx, my);
      String hint = this.preview.hint();
      if (hint != null && s.hover && !this.dragging) {
         small.drawString(DropdownStyle.trim(small, hint, w - 16.0F), x + 8.0F, DropdownStyle.textY(small, y + h - 8.0F), DropdownStyle.TEXT_FAINT.getRGB());
      }
   }

   private void drawChips(float x, float y, float w, int mx, int my) {
      String[] chips = this.preview.chips();
      if (chips == null || chips.length == 0) {
         this.chipRects = new float[0][];
         return;
      }

      this.chipRects = new float[chips.length][];
      float right = x + w - 6.0F;
      float cy = y + 9.0F;
      for (int i = 0; i < chips.length; i++) {
         float cw = DropdownStyle.chipWidth(chips[i]);
         float[] r = {right - cw, cy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H};
         this.chipRects[i] = r;
         boolean hover = DropdownStyle.hovered(r[0], r[1], r[2], r[3], mx, my);
         DropdownStyle.drawChip(right, cy, chips[i], this.preview.chipActive(i), false, hover);
         right -= cw + CHIP_GAP;
      }
   }

   /** 点击：胶囊 → 舞台左键拖动 / 右键复位。返回是否消费。 */
   public boolean mouseClicked(int mx, int my, int button) {
      for (int i = 0; i < this.chipRects.length; i++) {
         float[] r = this.chipRects[i];
         if (button == 0 && mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
            this.preview.chipClicked(i);
            return true;
         }
      }

      Preview.Stage s = this.stage;
      if (s.gui == null || mx < s.x || mx > s.x + s.w || my < s.y || my > s.y + s.h) {
         return false;
      }

      if (button == 0 && this.preview.draggable()) {
         this.dragging = true;
         this.lastMx = mx;
         this.lastMy = my;
      } else if (button == 1) {
         this.preview.reset();
      }

      return true;
   }
}
