package wtf.moonlight.gui.click.dropdown.component.impl;

import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.modules.Widgets;
import wtf.moonlight.module.values.impl.KeyValue;
import wtf.moonlight.util.KeyUtil;
import wtf.moonlight.util.input.Keyboard;

/**
 * 按键设置：左侧名称，右侧按键胶囊 —— 与模块标题栏的绑定胶囊同一套样式。
 * 点胶囊进入等待状态（胶囊呼吸 + 整行淡亮），接下来按下的键 / 鼠标键就是新的绑定；
 * Esc 取消，Backspace / Delete 清空，未绑定时右键胶囊也能清空。
 */
public class KeyComponent extends Component {
   /** 界面上同一时间只有一个按键按钮在等待按键。 */
   private static KeyComponent listening;

   private final KeyValue setting;
   private boolean waiting;

   public KeyComponent(KeyValue setting) {
      this.setting = setting;
      this.setHeight(DropdownStyle.SET_ROW_H);
   }

   public boolean isListening() {
      return this.waiting;
   }

   /** 失去焦点：取消等待（不动已绑定的键）。 */
   public void blur() {
      if (this.waiting) {
         this.waiting = false;
      }
      if (listening == this) {
         listening = null;
      }
   }

   private void beginListening() {
      if (listening != null && listening != this) {
         listening.blur();
      }
      this.waiting = true;
      listening = this;
   }

   private String chipLabel() {
      if (this.waiting) {
         return "Press a key";
      }

      String name = this.setting.getKeyName();
      return name == null ? "Bind" : name;
   }

   /** 胶囊不能挤掉名称：太宽时退化成省略号。 */
   private String fittedChipLabel(DropdownFont font) {
      String label = this.chipLabel();
      float max = Math.max(28.0F, this.getWidth() * 0.62F - DropdownStyle.SET_PAD);
      if (font.getStringWidth(label) <= max) {
         return label;
      }

      return this.waiting ? "..." : label;
   }

   private float chipWidth(DropdownFont font, String label) {
      return font.getStringWidth(label) + 8.0F;
   }

   private float chipLeft(DropdownFont font, String label) {
      return this.getX() + this.getWidth() - DropdownStyle.SET_PAD - this.chipWidth(font, label);
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      DropdownFont font = DropdownStyle.small();
      DropdownFont label = DropdownStyle.label();
      float cy = this.getY() + this.getHeight() / 2.0F;
      String text = this.fittedChipLabel(font);
      float w = this.chipWidth(font, text);
      float chipX = this.chipLeft(font, text);
      if (this.waiting) {
         DropdownStyle.round(this.getX() + 1.0F, this.getY() + 0.5F, this.getWidth() - 2.0F, this.getHeight() - 1.0F, 3.0F, Widgets.accent(24));
      }

      boolean hover = DropdownStyle.hovered(chipX, cy - DropdownStyle.CHIP_H / 2.0F, w, DropdownStyle.CHIP_H, mouseX, mouseY);
      String name = DropdownStyle.trim(label, this.setting.getName(), chipX - this.getX() - DropdownStyle.SET_PAD - 5.0F);
      label.drawString(name, this.getX() + DropdownStyle.SET_PAD, DropdownStyle.textY(label, cy), DropdownStyle.TEXT_DIM.getRGB());
      DropdownStyle.drawChip(this.getX() + this.getWidth() - DropdownStyle.SET_PAD, cy, text, this.waiting, false, hover);
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      boolean inRow = mouseX >= this.getX() && mouseX <= this.getX() + this.getWidth()
         && mouseY >= this.getY() && mouseY <= this.getY() + this.getHeight();
      if (this.waiting) {
  // 等待按键时：点在这一行上 = 用这个鼠标键绑定；点别处 = 取消（Esc 也能取消）
         if (inRow) {
            this.setting.set(KeyUtil.mouseCode(mouseButton));
         }

         this.blur();
         return;
      }

      if (!this.overChip(mouseX, mouseY)) {
         return;
      }

      if (mouseButton == 0) {
         this.beginListening();
      } else if (mouseButton == 1) {
         this.setting.set(KeyUtil.NONE);
      }
   }

   private boolean overChip(int mouseX, int mouseY) {
      DropdownFont font = DropdownStyle.small();
      String text = this.fittedChipLabel(font);
  // 点击范围比胶囊高一点（整行），11 单位高的胶囊在 15 单位行里太难点
      return mouseX >= this.chipLeft(font, text) && mouseX <= this.chipLeft(font, text) + this.chipWidth(font, text)
         && mouseY >= this.getY() && mouseY <= this.getY() + this.getHeight();
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      if (!this.waiting) {
         return;
      }

      if (keyCode == Keyboard.KEY_ESCAPE) {
         this.blur();
      } else if (keyCode == Keyboard.KEY_BACK || keyCode == Keyboard.KEY_DELETE) {
         this.setting.set(KeyUtil.NONE);
         this.blur();
      } else if (keyCode > 0) {
         this.setting.set(keyCode);
         this.blur();
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
