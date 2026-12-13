package wtf.moonlight.gui.click.dropdown.component.impl;

import net.minecraft.util.Mth;

import java.awt.Color;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * 数值滑条：上行名称 + 当前值，下行细轨道；可点击轨道任意位置并拖动。
 * 点右上角的数值可直接输入（Enter / 点别处确认，Esc 放弃）；设置栏里按住 Shift 或 Ctrl 滚轮按步长微调（见 {@link #nudge}）。
 */
public class SliderComponent extends Component {
   static final float LABEL_H = 13.0F;
   static final float TRACK_Y = 16.0F;
   static final float TRACK_H = 2.0F;
   static final float HEIGHT = 23.0F;
   private final SliderValue setting;
   private float anim = -1.0F;
   private boolean dragging;
  /** 正在输入的数值文本；null = 没在输入。 */
   private String editing;
  /** 刚进入输入、还没按键：第一个按键替换整段（相当于全选）。 */
   private boolean fresh;

   public SliderComponent(SliderValue setting) {
      this.setting = setting;
      this.setHeight(HEIGHT);
   }

   private float trackX() {
      return this.getX() + DropdownStyle.SET_PAD;
   }

   private float trackW() {
      return this.getWidth() - DropdownStyle.SET_PAD * 2.0F;
   }

   private float fraction() {
      float range = this.setting.getMax() - this.setting.getMin();
      return range <= 0.0F ? 0.0F : Mth.clamp((this.setting.getValue() - this.setting.getMin()) / range, 0.0F, 1.0F);
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      if (this.dragging) {
         float ratio = Mth.clamp((mouseX - this.trackX()) / this.trackW(), 0.0F, 1.0F);
         double value = this.setting.getMin() + ratio * (this.setting.getMax() - this.setting.getMin());
         this.setting.setValue((float)MathUtil.incValue(value, this.setting.getIncrement()));
      }

      boolean hover = this.dragging || DropdownStyle.hovered(this.getX(), this.getY(), this.getWidth(), this.getHeight(), mouseX, mouseY);
      float target = this.trackW() * this.fraction();
  // 拖动时滑块紧跟鼠标（不再追赶缓动），松开或外部改值时才平滑过渡
      this.anim = this.anim < 0.0F || this.dragging ? target : RenderUtil.animate(this.anim, target, 18.0F);
      if (this.editing != null) {
         this.drawEditor();
      } else {
         drawRow(this, this.setting.getName(), this.formatted(), hover, this.dragging);
      }

      float trackY = this.getY() + TRACK_Y;
      DropdownStyle.round(this.trackX(), trackY, this.trackW(), TRACK_H, TRACK_H / 2.0F, DropdownStyle.white(hover ? 34 : 24));
      if (this.anim > 0.5F) {
         DropdownStyle.round(this.trackX(), trackY, this.anim, TRACK_H, TRACK_H / 2.0F, DropdownStyle.accent());
      }

      drawKnob(this.trackX() + this.anim, trackY + TRACK_H / 2.0F, hover);
   }

   private String formatted() {
      return DropdownStyle.format(this.setting.getValue(), this.setting.getIncrement());
   }

   private float valueRight() {
      return this.getX() + this.getWidth() - DropdownStyle.SET_PAD;
   }

  /** 数值文字的左边界（点击这片区域进入输入）；至少留 24 宽，短数字也好点中。 */
   private float valueX() {
      float w = Math.max(24.0F, DropdownStyle.label().getStringWidth(this.formatted()) + 6.0F);
      return this.valueRight() - w;
   }

  /** 输入状态：名称照常，右侧是带底色的输入框与光标。 */
   private void drawEditor() {
      DropdownFont font = DropdownStyle.label();
      float centerY = this.getY() + LABEL_H / 2.0F + 1.0F;
      String text = this.editing;
      float boxW = Math.max(30.0F, font.getStringWidth(text) + 10.0F);
      float right = this.valueRight() + 2.0F;
      DropdownStyle.round(right - boxW, centerY - 5.5F, boxW, 11.0F, 3.0F, this.fresh ? wtf.moonlight.gui.click.dropdown.modules.Widgets.accent(70) : DropdownStyle.white(26));
      float textX = right - 4.0F - font.getStringWidth(text) - 1.5F;
      font.drawString(text, textX, DropdownStyle.textY(font, centerY), (this.fresh ? DropdownStyle.TEXT : DropdownStyle.accent()).getRGB());
      if (System.currentTimeMillis() / 530L % 2L == 0L) {
         DropdownStyle.rect(textX + font.getStringWidth(text) + 0.5F, centerY - 3.5F, 0.75F, 7.0F, DropdownStyle.TEXT.getRGB());
      }

      String shown = DropdownStyle.trim(font, this.setting.getName(), right - boxW - 6.0F - (this.getX() + DropdownStyle.SET_PAD));
      font.drawString(shown, this.getX() + DropdownStyle.SET_PAD, DropdownStyle.textY(font, centerY), DropdownStyle.TEXT.getRGB());
   }

  /** 按步长微调 steps 格（正数增大），结果吸附到步长并夹在范围内。 */
   public void nudge(int steps) {
      double next = this.setting.getValue() + (double)steps * this.setting.getIncrement();
      this.setting.setValue((float)MathUtil.incValue(next, this.setting.getIncrement()));
   }

   public boolean isEditing() {
      return this.editing != null;
   }

  /** 放弃输入（Esc、切换模块、点到别的栏）。 */
   public void blur() {
      this.editing = null;
   }

   private void commit() {
      String text = this.editing;
      this.editing = null;
      if (text == null || text.isEmpty() || text.equals("-") || text.equals(".")) {
         return;
      }

      try {
         double v = Double.parseDouble(text);
         this.setting.setValue((float)MathUtil.incValue(v, this.setting.getIncrement()));
      } catch (NumberFormatException ignored) {
  // 非法输入保持原值
      }
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      if (this.editing == null) {
         return;
      }

      if (this.fresh && keyCode != wtf.moonlight.util.input.Keyboard.KEY_RETURN) {
         this.fresh = false;
         this.editing = "";
         if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_BACK) {
            return;
         }
      }

      if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_RETURN) {
         this.commit();
      } else if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_BACK) {
         if (!this.editing.isEmpty()) {
            this.editing = this.editing.substring(0, this.editing.length() - 1);
         }
      } else if (this.editing.length() < 12
         && (Character.isDigit(typedChar)
            || typedChar == '.' && !this.editing.contains(".")
            || typedChar == '-' && this.editing.isEmpty() && this.setting.getMin() < 0.0F)) {
         this.editing = this.editing + typedChar;
      }
   }

  /** 名称 + 右对齐数值，名称过长时截断给数值让位。 */
   static void drawRow(Component c, String name, String value, boolean hover) {
      drawRow(c, name, value, hover, false);
   }

  /** active = 正在拖动：数值用主题色，实时反馈。 */
   static void drawRow(Component c, String name, String value, boolean hover, boolean active) {
      DropdownFont font = DropdownStyle.label();
      float centerY = c.getY() + LABEL_H / 2.0F + 1.0F;
      float valueW = font.getStringWidth(value);
      float right = c.getX() + c.getWidth() - DropdownStyle.SET_PAD;
      Color valueColor = active ? DropdownStyle.accent() : hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM;
      font.drawString(value, right - valueW, DropdownStyle.textY(font, centerY), valueColor.getRGB());
      String shown = DropdownStyle.trim(font, name, right - valueW - 6.0F - (c.getX() + DropdownStyle.SET_PAD));
      font.drawString(shown, c.getX() + DropdownStyle.SET_PAD, DropdownStyle.textY(font, centerY), DropdownStyle.TEXT_DIM.getRGB());
   }

   static void drawKnob(float cx, float cy, boolean active) {
      float size = active ? 7.0F : 6.0F;
      DropdownStyle.round(cx - size / 2.0F, cy - size / 2.0F, size, size, size / 2.0F, Color.WHITE);
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      boolean onValue = mouseButton == 0
         && mouseX >= this.valueX() - 2.0F
         && mouseX <= this.valueRight() + 2.0F
         && mouseY >= this.getY()
         && mouseY <= this.getY() + LABEL_H;
      if (this.editing != null) {
  // 输入中点任何地方都先确认；再点数值不会重新开始
         this.commit();
         if (onValue) {
            return;
         }
      } else if (onValue) {
         this.editing = this.formatted();
         this.fresh = true;
         return;
      }

      float trackY = this.getY() + TRACK_Y;
      if (mouseButton == 0
         && mouseX >= this.getX()
         && mouseX <= this.getX() + this.getWidth()
         && mouseY >= trackY - 5.0F
         && mouseY <= trackY + TRACK_H + 5.0F) {
         this.dragging = true;
      }
   }

   @Override
   public void mouseReleased(int mouseX, int mouseY, int state) {
      if (state == 0) {
         this.dragging = false;
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
