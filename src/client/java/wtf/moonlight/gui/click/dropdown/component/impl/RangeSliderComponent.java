package wtf.moonlight.gui.click.dropdown.component.impl;

import net.minecraft.util.Mth;

import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/** 区间滑条：与普通滑条同一样式，两个把手，拖动离鼠标更近的一个。 */
public class RangeSliderComponent extends Component {
   private static final int HANDLE_NONE = 0;
   private static final int HANDLE_LOW = 1;
   private static final int HANDLE_HIGH = 2;

   private final RangeValue setting;
   private boolean dragging;
   private int dragHandle = HANDLE_NONE;
   private float animLow = -1.0F;
   private float animHigh = -1.0F;

   public RangeSliderComponent(RangeValue setting) {
      this.setting = setting;
      this.setHeight(SliderComponent.HEIGHT);
   }

   private float trackX() {
      return this.getX() + DropdownStyle.SET_PAD;
   }

   private float trackW() {
      return this.getWidth() - DropdownStyle.SET_PAD * 2.0F;
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      if (this.dragging) {
         float newValue = (float)MathUtil.incValue(this.valueAt(mouseX), this.setting.getIncrement());
         if (this.dragHandle == HANDLE_LOW) {
            this.setting.setLow(newValue);
         } else if (this.dragHandle == HANDLE_HIGH) {
            this.setting.setHigh(newValue);
         }
      }

      boolean hover = this.dragging || DropdownStyle.hovered(this.getX(), this.getY(), this.getWidth(), this.getHeight(), mouseX, mouseY);
      float trackX = this.trackX();
      float trackW = this.trackW();
      float trackY = this.getY() + SliderComponent.TRACK_Y;
      float lowTarget = trackW * this.fraction(this.setting.getLow());
      float highTarget = trackW * this.fraction(this.setting.getHigh());
  // the handle being dragged follows the mouse exactly (like the normal slider)
      boolean dragLow = this.dragging && this.dragHandle == HANDLE_LOW;
      boolean dragHigh = this.dragging && this.dragHandle == HANDLE_HIGH;
      this.animLow = this.animLow < 0.0F || dragLow ? lowTarget : RenderUtil.animate(this.animLow, lowTarget, 18.0F);
      this.animHigh = this.animHigh < 0.0F || dragHigh ? highTarget : RenderUtil.animate(this.animHigh, highTarget, 18.0F);
      float increment = this.setting.getIncrement();
      String value = DropdownStyle.format(this.setting.getLow(), increment) + " - " + DropdownStyle.format(this.setting.getHigh(), increment);
      SliderComponent.drawRow(this, this.setting.getName(), value, hover, this.dragging);
      DropdownStyle.round(trackX, trackY, trackW, SliderComponent.TRACK_H, SliderComponent.TRACK_H / 2.0F, DropdownStyle.white(hover ? 34 : 24));
      float lowX = trackX + this.animLow;
      float highX = trackX + this.animHigh;
      if (highX - lowX > 0.5F) {
         DropdownStyle.round(lowX, trackY, highX - lowX, SliderComponent.TRACK_H, SliderComponent.TRACK_H / 2.0F, DropdownStyle.accent());
      }

      float cy = trackY + SliderComponent.TRACK_H / 2.0F;
      SliderComponent.drawKnob(lowX, cy, hover && !dragHigh);
      SliderComponent.drawKnob(highX, cy, hover && !dragLow);
   }

   private float fraction(float value) {
      float min = this.setting.getMin();
      float max = this.setting.getMax();
      if (max <= min) {
         return 0.0F;
      }

      return Mth.clamp((value - min) / (max - min), 0.0F, 1.0F);
   }

   private double valueAt(int mouseX) {
      float trackW = this.trackW();
      float ratio = trackW <= 0.0F ? 0.0F : Mth.clamp((mouseX - this.trackX()) / trackW, 0.0F, 1.0F);
      return this.setting.getMin() + ratio * (this.setting.getMax() - this.setting.getMin());
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      float trackY = this.getY() + SliderComponent.TRACK_Y;
      if (mouseButton == 0
         && mouseX >= this.getX()
         && mouseX <= this.getX() + this.getWidth()
         && mouseY >= trackY - 5.0F
         && mouseY <= trackY + SliderComponent.TRACK_H + 5.0F) {
         this.dragging = true;
         float lowX = this.trackX() + this.trackW() * this.fraction(this.setting.getLow());
         float highX = this.trackX() + this.trackW() * this.fraction(this.setting.getHigh());
         if (Math.abs(highX - lowX) < 0.5F) {
  // 两个把手重合时按点击方向决定拖哪一个
            this.dragHandle = mouseX < lowX ? HANDLE_LOW : HANDLE_HIGH;
         } else {
            this.dragHandle = Math.abs(mouseX - lowX) <= Math.abs(mouseX - highX) ? HANDLE_LOW : HANDLE_HIGH;
         }
      }
   }

   @Override
   public void mouseReleased(int mouseX, int mouseY, int state) {
      if (state == 0) {
         this.dragging = false;
         this.dragHandle = HANDLE_NONE;
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
