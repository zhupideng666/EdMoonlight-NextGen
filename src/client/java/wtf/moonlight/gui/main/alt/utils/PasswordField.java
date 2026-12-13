// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.utils;

import wtf.moonlight.util.render.legacy.LegacyTextField;

// EdMoonlight-PORT: 1.8 import net.minecraft.client.gui.Font

public final class PasswordField extends LegacyTextField {
   public PasswordField(int componentId, net.minecraft.client.gui.Font fontrendererObj, int x, int y, int width, int height) {
      super(componentId, fontrendererObj, x, y, width, height);
   }

  /** 不允许把明文密码复制 / 剪切到剪贴板（与 Swing 的 JPasswordField 一致）。 */
   @Override
   public boolean textboxKeyTyped(char character, int key) {
      if (wtf.moonlight.util.render.legacy.LegacyScreen.isKeyComboCtrlC(key) || wtf.moonlight.util.render.legacy.LegacyScreen.isKeyComboCtrlX(key)) {
         return this.isFocused();
      }

      return super.textboxKeyTyped(character, key);
   }

  /** 世界外绘制时显示为圆点 */
   @Override
   protected String displayText() {
      return org.apache.commons.lang3.StringUtils.repeat('•', this.getText().length());
   }

   @Override
   public void drawTextBox() {
      if (wtf.moonlight.gui.main.MenuSky.active() && this.getEnableBackgroundDrawing()) {
         super.drawTextBox();
         return;
      }

  // 画之前临时换成同样长度的 *，画完换回来；光标和选区位置保留
      String s = this.getText();
      int cursor = this.getCursorPosition();
      int selection = this.getSelectionEnd();
      this.setText(org.apache.commons.lang3.StringUtils.repeat('*', s.length()));
      this.setCursorPosition(cursor);
      this.setSelectionPos(selection);
      super.drawTextBox();
      this.setText(s);
      this.setCursorPosition(cursor);
      this.setSelectionPos(selection);
   }
}
