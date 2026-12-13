package wtf.moonlight.gui.click.dropdown.component.impl;


import java.awt.Color;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.MouseUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;

/** 文本设置：名称 + 单行输入框，点击输入框获得焦点，内容过长时显示末尾。 */
public class StringComponent extends Component {
   private static final float LABEL_H = 13.0F;
   private static final float BOX_H = 14.0F;
   private final StringValue setting;
   private final Animation input = new DecelerateAnimation(200, 1.0);
   private boolean inputting;

   public StringComponent(StringValue setting) {
      this.setting = setting;
      this.setHeight(LABEL_H + BOX_H + 4.0F);
      this.input.setDirection(Direction.BACKWARDS);
   }

   private float boxX() {
      return this.getX() + DropdownStyle.SET_PAD - 2.0F;
   }

   private float boxY() {
      return this.getY() + LABEL_H;
   }

   private float boxW() {
      return this.getWidth() - (DropdownStyle.SET_PAD - 2.0F) * 2.0F;
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      this.input.setDirection(this.inputting ? Direction.FORWARDS : Direction.BACKWARDS);
      float t = (float)this.input.getOutput();
      DropdownFont label = DropdownStyle.label();
      label.drawString(
         DropdownStyle.trim(label, this.setting.getName(), this.getWidth() - DropdownStyle.SET_PAD * 2.0F),
         this.getX() + DropdownStyle.SET_PAD,
         DropdownStyle.textY(label, this.getY() + LABEL_H / 2.0F + 0.5F),
         DropdownStyle.TEXT_DIM.getRGB()
      );
      boolean hover = DropdownStyle.hovered(this.boxX(), this.boxY(), this.boxW(), BOX_H, mouseX, mouseY);
      Color bg = DropdownStyle.lerp(DropdownStyle.white(hover ? 20 : 12), DropdownStyle.white(26), t);
      DropdownStyle.round(this.boxX(), this.boxY(), this.boxW(), BOX_H, 3.0F, bg);
      DropdownFont font = DropdownStyle.small();
      String value = this.setting.getValue();
      float textX = this.boxX() + 4.0F;
      float maxW = this.boxW() - 8.0F - 2.0F;
      float textY = DropdownStyle.textY(font, this.boxY() + BOX_H / 2.0F);
      if (value.isEmpty() && !this.inputting) {
         font.drawString("Empty", textX, textY, DropdownStyle.TEXT_FAINT.getRGB());
      } else {
         String shown = value;
         while (shown.length() > 0 && font.getStringWidth(shown) > maxW) {
            shown = shown.substring(1);
         }

         font.drawString(shown, textX, textY, DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, t).getRGB());
         if (this.inputting) {
            wtf.moonlight.ingameime.TextInputs.report(this, textX + font.getStringWidth(shown), this.boxY() + 3.5F);
         }

         if (this.inputting && System.currentTimeMillis() / 530L % 2L == 0L) {
            float caretX = textX + font.getStringWidth(shown) + 0.5F;
            DropdownStyle.rect(caretX, this.boxY() + 3.5F, 0.75F, BOX_H - 7.0F, DropdownStyle.TEXT.getRGB());
            GlStateManager.resetColor();
         }
      }
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      if (mouseButton == 0 && MouseUtil.isHovered2(this.boxX(), this.boxY(), this.boxW(), BOX_H, mouseX, mouseY)) {
         this.inputting = !this.inputting;
      } else {
         this.inputting = false;
      }
   }

   public void blur() {
      this.inputting = false;
   }

   public boolean isInputting() {
      return this.inputting;
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      if (!this.inputting) {
         return;
      }

      String text = this.setting.getValue();
      if (wtf.moonlight.util.render.legacy.LegacyScreen.isKeyComboCtrlV(keyCode)) {
         StringBuilder out = new StringBuilder(text);
         String clip = wtf.moonlight.util.render.legacy.LegacyScreen.getClipboardString();
         for (char c : (clip == null ? "" : clip).toCharArray()) {
            if (out.length() >= 32) {
               break;
            }
            if (this.allowed(c)) {
               out.append(c);
            }
         }
         this.setting.setText(out.toString());
         return;
      }

      if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_BACK) {
         if (wtf.moonlight.util.render.legacy.LegacyScreen.isCtrlKeyDown()) {
            this.setting.setText(""); // same as the search box
         } else if (!text.isEmpty()) {
            this.setting.setText(text.substring(0, text.length() - 1));
         }

         return;
      }

      if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_RETURN) {
         this.inputting = false;
         return;
      }

  // 文本 HUD 等需要标点；§ 颜色码不允许（ChatAllowedCharacters 已排除）
      if (this.allowed(typedChar) && text.length() < 32) {
         this.setting.setText(text + typedChar);
      }
   }

   private boolean allowed(char c) {
      return this.setting.isOnlyNumber()
         ? Character.isDigit(c) || c == '.' || c == '-'
         : net.minecraft.util.StringUtil.isAllowedChatCharacter(c);
   }

   @Override
   public boolean isVisible() {
      return this.setting.visible.get();
   }
}
