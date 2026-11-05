package wtf.moonlight.util.render.legacy;

// EdMoonlight: 1.8 GuiTextField (with the EdMoonlight out-of-world style) kept for the client's own screens.

import com.google.common.base.Predicate;
import com.google.common.base.Predicates;
import net.minecraft.client.gui.Font;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import wtf.moonlight.util.render.RenderUtil;

public class LegacyTextField {
   /** 1.8 GuiPageButtonList.GuiResponder (text changed callback). */
   public interface Responder {
      void func_175319_a(int id, String text);
   }

   private final int id;
   public final Font fontRendererInstance;
   public int xPosition;
   public int yPosition;
   /** 不再是 final：轨道上的表单按可用宽度每帧调整输入框宽度 */
   public int width;
   public final int height;
   public String text = "";
   private int maxStringLength = 32;
   public int cursorCounter;
   public boolean enableBackgroundDrawing = true;
   public boolean canLoseFocus = true;
   public boolean isFocused;
   public boolean isEnabled = true;
   public int lineScrollOffset;
   public int cursorPosition;
   public int selectionEnd;
   public int enabledColor = 14737632;
   public int disabledColor = 7368816;
   public boolean visible = true;
   private LegacyTextField.Responder field_175210_x;
   private Predicate<String> validator = Predicates.alwaysTrue();

   public LegacyTextField(int componentId, Font fontrendererObj, int x, int y, int par5Width, int par6Height) {
      this.id = componentId;
      this.fontRendererInstance = fontrendererObj;
      this.xPosition = x;
      this.yPosition = y;
      this.width = par5Width;
      this.height = par6Height;
   }

   public void func_175207_a(LegacyTextField.Responder p_175207_1_) {
      this.field_175210_x = p_175207_1_;
   }

   public void updateCursorCounter() {
      this.cursorCounter++;
   }

   public void setText(String p_146180_1_) {
      if (this.validator.apply(p_146180_1_)) {
         if (p_146180_1_.length() > this.maxStringLength) {
            this.text = p_146180_1_.substring(0, this.maxStringLength);
         } else {
            this.text = p_146180_1_;
         }

         this.setCursorPositionEnd();
      }
   }

   public String getText() {
      return this.text;
   }

   public String getSelectedText() {
      int i = this.cursorPosition < this.selectionEnd ? this.cursorPosition : this.selectionEnd;
      int j = this.cursorPosition < this.selectionEnd ? this.selectionEnd : this.cursorPosition;
      return this.text.substring(i, j);
   }

   public void setValidator(Predicate<String> theValidator) {
      this.validator = theValidator;
   }

   public void writeText(String p_146191_1_) {
      String s = "";
      String s1 = StringUtil.filterText(p_146191_1_);
      int i = this.cursorPosition < this.selectionEnd ? this.cursorPosition : this.selectionEnd;
      int j = this.cursorPosition < this.selectionEnd ? this.selectionEnd : this.cursorPosition;
      int k = this.maxStringLength - this.text.length() - (i - j);
      int l = 0;
      if (!this.text.isEmpty()) {
         s = s + this.text.substring(0, i);
      }

      if (k < s1.length()) {
         s = s + s1.substring(0, k);
         l = k;
      } else {
         s = s + s1;
         l = s1.length();
      }

      if (!this.text.isEmpty() && j < this.text.length()) {
         s = s + this.text.substring(j);
      }

      if (this.validator.apply(s)) {
         this.text = s;
         this.moveCursorBy(i - this.selectionEnd + l);
         if (this.field_175210_x != null) {
            this.field_175210_x.func_175319_a(this.id, this.text);
         }
      }
   }

   public void deleteWords(int p_146177_1_) {
      if (!this.text.isEmpty()) {
         if (this.selectionEnd != this.cursorPosition) {
            this.writeText("");
         } else {
            this.deleteFromCursor(this.getNthWordFromCursor(p_146177_1_) - this.cursorPosition);
         }
      }
   }

   public void deleteFromCursor(int p_146175_1_) {
      if (!this.text.isEmpty()) {
         if (this.selectionEnd != this.cursorPosition) {
            this.writeText("");
         } else {
            boolean flag = p_146175_1_ < 0;
            int i = flag ? this.cursorPosition + p_146175_1_ : this.cursorPosition;
            int j = flag ? this.cursorPosition : this.cursorPosition + p_146175_1_;
            String s = "";
            if (i >= 0) {
               s = this.text.substring(0, i);
            }

            if (j < this.text.length()) {
               s = s + this.text.substring(j);
            }

            if (this.validator.apply(s)) {
               this.text = s;
               if (flag) {
                  this.moveCursorBy(p_146175_1_);
               }

               if (this.field_175210_x != null) {
                  this.field_175210_x.func_175319_a(this.id, this.text);
               }
            }
         }
      }
   }

   public int getId() {
      return this.id;
   }

   public int getNthWordFromCursor(int p_146187_1_) {
      return this.getNthWordFromPos(p_146187_1_, this.getCursorPosition());
   }

   public int getNthWordFromPos(int p_146183_1_, int p_146183_2_) {
      return this.func_146197_a(p_146183_1_, p_146183_2_, true);
   }

   public int func_146197_a(int p_146197_1_, int p_146197_2_, boolean p_146197_3_) {
      int i = p_146197_2_;
      boolean flag = p_146197_1_ < 0;
      int j = Math.abs(p_146197_1_);

      for (int k = 0; k < j; k++) {
         if (!flag) {
            int l = this.text.length();
            i = this.text.indexOf(32, i);
            if (i == -1) {
               i = l;
            } else {
               while (p_146197_3_ && i < l && this.text.charAt(i) == ' ') {
                  i++;
               }
            }
         } else {
            while (p_146197_3_ && i > 0 && this.text.charAt(i - 1) == ' ') {
               i--;
            }

            while (i > 0 && this.text.charAt(i - 1) != ' ') {
               i--;
            }
         }
      }

      return i;
   }

   public void moveCursorBy(int p_146182_1_) {
      this.setCursorPosition(this.selectionEnd + p_146182_1_);
   }

   public void setCursorPosition(int p_146190_1_) {
      this.cursorPosition = p_146190_1_;
      int i = this.text.length();
      this.cursorPosition = Mth.clamp(this.cursorPosition, 0, i);
      this.setSelectionPos(this.cursorPosition);
   }

   public void setCursorPositionZero() {
      this.setCursorPosition(0);
   }

   public void setCursorPositionEnd() {
      this.setCursorPosition(this.text.length());
   }

   public boolean textboxKeyTyped(char p_146201_1_, int p_146201_2_) {
      if (!this.isFocused) {
         return false;
      } else if (LegacyScreen.isKeyComboCtrlA(p_146201_2_)) {
         this.setCursorPositionEnd();
         this.setSelectionPos(0);
         return true;
      } else if (LegacyScreen.isKeyComboCtrlC(p_146201_2_)) {
         LegacyScreen.setClipboardString(this.getSelectedText());
         return true;
      } else if (LegacyScreen.isKeyComboCtrlV(p_146201_2_)) {
         if (this.isEnabled) {
            this.writeText(LegacyScreen.getClipboardString());
         }

         return true;
      } else if (LegacyScreen.isKeyComboCtrlX(p_146201_2_)) {
         LegacyScreen.setClipboardString(this.getSelectedText());
         if (this.isEnabled) {
            this.writeText("");
         }

         return true;
      } else {
         switch (p_146201_2_) {
            case org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE:
               if (LegacyScreen.isCtrlKeyDown()) {
                  if (this.isEnabled) {
                     this.deleteWords(-1);
                  }
               } else if (this.isEnabled) {
                  this.deleteFromCursor(-1);
               }

               return true;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_HOME:
               if (LegacyScreen.isShiftKeyDown()) {
                  this.setSelectionPos(0);
               } else {
                  this.setCursorPositionZero();
               }

               return true;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT:
               if (LegacyScreen.isShiftKeyDown()) {
                  if (LegacyScreen.isCtrlKeyDown()) {
                     this.setSelectionPos(this.getNthWordFromPos(-1, this.getSelectionEnd()));
                  } else {
                     this.setSelectionPos(this.getSelectionEnd() - 1);
                  }
               } else if (LegacyScreen.isCtrlKeyDown()) {
                  this.setCursorPosition(this.getNthWordFromCursor(-1));
               } else {
                  this.moveCursorBy(-1);
               }

               return true;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT:
               if (LegacyScreen.isShiftKeyDown()) {
                  if (LegacyScreen.isCtrlKeyDown()) {
                     this.setSelectionPos(this.getNthWordFromPos(1, this.getSelectionEnd()));
                  } else {
                     this.setSelectionPos(this.getSelectionEnd() + 1);
                  }
               } else if (LegacyScreen.isCtrlKeyDown()) {
                  this.setCursorPosition(this.getNthWordFromCursor(1));
               } else {
                  this.moveCursorBy(1);
               }

               return true;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_END:
               if (LegacyScreen.isShiftKeyDown()) {
                  this.setSelectionPos(this.text.length());
               } else {
                  this.setCursorPositionEnd();
               }

               return true;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE:
               if (LegacyScreen.isCtrlKeyDown()) {
                  if (this.isEnabled) {
                     this.deleteWords(1);
                  }
               } else if (this.isEnabled) {
                  this.deleteFromCursor(1);
               }

               return true;
            default:
               if (StringUtil.isAllowedChatCharacter(p_146201_1_)) {
                  if (this.isEnabled) {
                     this.writeText(Character.toString(p_146201_1_));
                  }

                  return true;
               } else {
                  return false;
               }
         }
      }
   }

   public void mouseClicked(int p_146192_1_, int p_146192_2_, int p_146192_3_) {
      boolean flag = p_146192_1_ >= this.xPosition
         && p_146192_1_ < this.xPosition + this.width
         && p_146192_2_ >= this.yPosition
         && p_146192_2_ < this.yPosition + this.height;
      if (this.canLoseFocus) {
         this.setFocused(flag);
      }

      if (this.isFocused && flag && p_146192_3_ == 0 && this.modern()) {
         this.clickModern(p_146192_1_);
         return;
      }

      if (this.isFocused && flag && p_146192_3_ == 0) {
         int i = p_146192_1_ - this.xPosition;
         if (this.enableBackgroundDrawing) {
            i -= 4;
         }

         String s = this.fontRendererInstance.plainSubstrByWidth(this.text.substring(this.lineScrollOffset), this.getWidth());
         this.setCursorPosition(this.fontRendererInstance.plainSubstrByWidth(s, i).length() + this.lineScrollOffset);
      }
   }

   // ───────────── 世界外的输入框：Inter 字、细竖线光标、主题色底线 ─────────────
   /** 整个输入框的不透明度（轨道上的表单展开时淡入），画之前由调用方设置，画完复位 */
   public static float drawAlpha = 1.0F;
   /** 世界外绘制用的滚动位置（Inter 的字宽和原版不同，不能用 lineScrollOffset） */
   private int modernScroll;
   private float focusAnim;
   private long lastModernFrame;
   private long blinkStart;
   private int lastCursor = -1;
   private int lastTextLength = -1;

   private boolean modern() {
      return this.getEnableBackgroundDrawing() && wtf.moonlight.gui.main.MenuSky.active();
   }

   private static wtf.moonlight.gui.font.FontRenderer modernFont() {
      return wtf.moonlight.gui.font.Fonts.interMedium.get(wtf.moonlight.gui.main.MenuStyle.FIELD_TEXT);
   }

   /** 世界外绘制时显示的文字（PasswordField 换成圆点） */
   protected String displayText() {
      return this.text;
   }

   private float modernWidth(String s) {
      return modernFont().getStringWidth(s);
   }

   /** 文字可用宽度：两边各留一点 */
   private float modernInner() {
      return this.width - 6.0F;
   }

   /** 让光标保持在可见范围里 */
   private void updateModernScroll() {
      String d = this.displayText();
      int cursor = Math.max(0, Math.min(this.cursorPosition, d.length()));
      if (this.modernScroll > cursor) {
         this.modernScroll = cursor;
      }

      this.modernScroll = Math.max(0, Math.min(this.modernScroll, d.length()));
      while (this.modernScroll < cursor && this.modernWidth(d.substring(this.modernScroll, cursor)) > this.modernInner()) {
         this.modernScroll++;
      }
   }

   private void drawModern() {
      long now = System.nanoTime();
      float dt = this.lastModernFrame == 0L ? 1.0F : Math.min(0.1F, (now - this.lastModernFrame) / 1.0E9F);
      this.lastModernFrame = now;
      this.focusAnim += ((this.isFocused ? 1.0F : 0.0F) - this.focusAnim) * (1.0F - (float)Math.exp(-14.0F * dt));
      // 打字 / 移动光标时光标重新从亮开始
      if (this.cursorPosition != this.lastCursor || this.text.length() != this.lastTextLength) {
         this.lastCursor = this.cursorPosition;
         this.lastTextLength = this.text.length();
         this.blinkStart = now;
      }

      float alpha = drawAlpha;
      wtf.moonlight.gui.main.MenuStyle.textField(this.xPosition, this.yPosition, this.width, this.height, this.isFocused, this.focusAnim, alpha);
      this.updateModernScroll();
      String d = this.displayText();
      wtf.moonlight.gui.font.FontRenderer font = modernFont();
      float tx = this.xPosition + 3.0F;
      float cy = this.yPosition + this.height / 2.0F - 0.5F;
      // 可见部分：从 modernScroll 开始，截到可用宽度
      int end = this.modernScroll;
      while (end < d.length() && this.modernWidth(d.substring(this.modernScroll, end + 1)) <= this.modernInner()) {
         end++;
      }

      String visible = d.substring(this.modernScroll, end);
      wtf.moonlight.gui.main.MenuStyle.scissor(this.xPosition, this.yPosition, this.width, this.height);
      // 选区：一层淡淡的主题色
      int a = Math.max(this.modernScroll, Math.min(this.cursorPosition, this.selectionEnd));
      int b = Math.min(end, Math.max(this.cursorPosition, this.selectionEnd));
      if (b > a) {
         float sx0 = tx + this.modernWidth(d.substring(this.modernScroll, a));
         float sx1 = tx + this.modernWidth(d.substring(this.modernScroll, b));
         java.awt.Color c = wtf.moonlight.gui.main.MenuStyle.accent();
         wtf.moonlight.util.render.RenderUtil.drawRect(sx0, cy - 6.0F, sx1 - sx0, 12.0F, new java.awt.Color(c.getRed(), c.getGreen(), c.getBlue(), (int)(80.0F * alpha)));
      }

      wtf.moonlight.gui.main.MenuStyle.text(visible, tx, cy, wtf.moonlight.gui.main.MenuStyle.FIELD_TEXT, true, (this.isEnabled ? 0.92F : 0.4F) * alpha);
      // 光标：一条细竖线，平滑地明暗闪烁（输入时重新开始，保持亮着）
      if (this.isFocused && this.cursorPosition >= this.modernScroll && this.cursorPosition <= end) {
         float t = (now - this.blinkStart) / 1.0E9F;
         float blink = t < 0.5F ? 1.0F : 0.5F + 0.5F * (float)Math.cos((t - 0.5F) * Math.PI * 2.0);
         float cx = tx + this.modernWidth(d.substring(this.modernScroll, this.cursorPosition)) - 0.5F;
         wtf.moonlight.util.render.RenderUtil.drawRect(cx, cy - 6.0F, 1.0F, 12.0F, new java.awt.Color(1.0F, 1.0F, 1.0F, Math.max(0.0F, Math.min(1.0F, 0.9F * blink * alpha * this.focusAnim))));
      }

      wtf.moonlight.gui.main.MenuStyle.endScissor();
      // IngameIME：组合串/候选框贴在光标处（Inter 字体下的光标位置）
      int imeCaret = Math.max(this.modernScroll, Math.min(this.cursorPosition, end));
      wtf.moonlight.ingameime.Hooks.onDrawCaretModern(this, (int)(tx + this.modernWidth(d.substring(this.modernScroll, imeCaret))), (int)(cy - 4.0F));
   }

   /** 世界外点击：按 Inter 的字宽把光标放到最近的字缝。 */
   private void clickModern(int mouseX) {
      this.updateModernScroll();
      String d = this.displayText();
      float rel = mouseX - (this.xPosition + 3.0F);
      int best = this.modernScroll;
      float bestDist = Float.MAX_VALUE;
      for (int i = this.modernScroll; i <= d.length(); i++) {
         float dist = Math.abs(this.modernWidth(d.substring(this.modernScroll, i)) - rel);
         if (dist < bestDist) {
            bestDist = dist;
            best = i;
         }
      }

      this.setCursorPosition(best);
   }

   public void drawTextBox() {
      if (this.getVisible() && this.modern()) {
         this.drawModern();
         return;
      }

      this.drawTextBoxVanilla();
      // IngameIME：MixinGuiTextField.onDrawCaret（drawTextBox RETURN）
      wtf.moonlight.ingameime.Hooks.onDrawCaret(
         this, this.fontRendererInstance, this.xPosition, this.yPosition, this.width, this.height, this.cursorPosition, this.lineScrollOffset, this.enableBackgroundDrawing
      );
   }

   private void drawTextBoxVanilla() {

      if (this.getVisible()) {
         if (this.getEnableBackgroundDrawing()) {
            Gui.drawRect(this.xPosition - 1, this.yPosition - 1, this.xPosition + this.width + 1, this.yPosition + this.height + 1, -6250336);
            Gui.drawRect(this.xPosition, this.yPosition, this.xPosition + this.width, this.yPosition + this.height, -16777216);
         }

         int i = this.isEnabled ? this.enabledColor : this.disabledColor;
         int j = this.cursorPosition - this.lineScrollOffset;
         int k = this.selectionEnd - this.lineScrollOffset;
         String s = this.fontRendererInstance.plainSubstrByWidth(this.text.substring(this.lineScrollOffset), this.getWidth());
         boolean flag = j >= 0 && j <= s.length();
         boolean flag1 = this.isFocused && this.cursorCounter / 6 % 2 == 0 && flag;
         int l = this.enableBackgroundDrawing ? this.xPosition + 4 : this.xPosition;
         int i1 = this.enableBackgroundDrawing ? this.yPosition + (this.height - 8) / 2 : this.yPosition;
         int j1 = l;
         if (k > s.length()) {
            k = s.length();
         }

         if (!s.isEmpty()) {
            String s1 = flag ? s.substring(0, j) : s;
            j1 = RenderUtil.drawVanillaShadow(this.fontRendererInstance, s1, l, i1, i);
         }

         boolean flag2 = this.cursorPosition < this.text.length() || this.text.length() >= this.getMaxStringLength();
         int k1 = j1;
         if (!flag) {
            k1 = j > 0 ? l + this.width : l;
         } else if (flag2) {
            k1 = j1 - 1;
            j1--;
         }

         if (!s.isEmpty() && flag && j < s.length()) {
            j1 = RenderUtil.drawVanillaShadow(this.fontRendererInstance, s.substring(j), j1, i1, i);
         }

         if (flag1) {
            if (flag2) {
               Gui.drawRect(k1, i1 - 1, k1 + 1, i1 + 1 + this.fontRendererInstance.lineHeight, -3092272);
            } else {
               RenderUtil.drawVanillaShadow(this.fontRendererInstance, "_", k1, i1, i);
            }
         }

         if (k != j) {
            int l1 = l + this.fontRendererInstance.width(s.substring(0, k));
            this.drawCursorVertical(k1, i1 - 1, l1 - 1, i1 + 1 + this.fontRendererInstance.lineHeight);
         }
      }
   }

   public void drawCursorVertical(int p_146188_1_, int p_146188_2_, int p_146188_3_, int p_146188_4_) {
      if (p_146188_1_ < p_146188_3_) {
         int i = p_146188_1_;
         p_146188_1_ = p_146188_3_;
         p_146188_3_ = i;
      }

      if (p_146188_2_ < p_146188_4_) {
         int j = p_146188_2_;
         p_146188_2_ = p_146188_4_;
         p_146188_4_ = j;
      }

      if (p_146188_3_ > this.xPosition + this.width) {
         p_146188_3_ = this.xPosition + this.width;
      }

      if (p_146188_1_ > this.xPosition + this.width) {
         p_146188_1_ = this.xPosition + this.width;
      }

      // 1.8 used an inverting colour logic op; 1.21 has the same effect as the text highlight pipeline
      net.minecraft.client.gui.GuiGraphicsExtractor g = wtf.moonlight.util.render.engine.RenderContext.graphics();
      if (g != null) {
         g.textHighlight(Math.min(p_146188_1_, p_146188_3_), Math.min(p_146188_2_, p_146188_4_), Math.max(p_146188_1_, p_146188_3_), Math.max(p_146188_2_, p_146188_4_), true);
      }
   }

   public void setMaxStringLength(int p_146203_1_) {
      this.maxStringLength = p_146203_1_;
      if (this.text.length() > p_146203_1_) {
         this.text = this.text.substring(0, p_146203_1_);
      }
   }

   public int getMaxStringLength() {
      return this.maxStringLength;
   }

   public int getCursorPosition() {
      return this.cursorPosition;
   }

   public boolean getEnableBackgroundDrawing() {
      return this.enableBackgroundDrawing;
   }

   public void setEnableBackgroundDrawing(boolean p_146185_1_) {
      this.enableBackgroundDrawing = p_146185_1_;
   }

   public void setTextColor(int p_146193_1_) {
      this.enabledColor = p_146193_1_;
   }

   public void setDisabledTextColour(int p_146204_1_) {
      this.disabledColor = p_146204_1_;
   }

   public void setFocused(boolean p_146195_1_) {
      // IngameIME：MixinGuiTextField.onSetFocus（setFocused HEAD）
      wtf.moonlight.ingameime.Hooks.onSetFocus(this, p_146195_1_);
      if (p_146195_1_ && !this.isFocused) {
         this.cursorCounter = 0;
      }

      this.isFocused = p_146195_1_;
   }

   public boolean isFocused() {
      return this.isFocused;
   }

   public void setEnabled(boolean p_146184_1_) {
      this.isEnabled = p_146184_1_;
   }

   public int getSelectionEnd() {
      return this.selectionEnd;
   }

   public int getWidth() {
      return this.getEnableBackgroundDrawing() ? this.width - 8 : this.width;
   }

   public void setSelectionPos(int p_146199_1_) {
      int i = this.text.length();
      if (p_146199_1_ > i) {
         p_146199_1_ = i;
      }

      if (p_146199_1_ < 0) {
         p_146199_1_ = 0;
      }

      this.selectionEnd = p_146199_1_;
      if (this.fontRendererInstance != null) {
         if (this.lineScrollOffset > i) {
            this.lineScrollOffset = i;
         }

         int j = this.getWidth();
         String s = this.fontRendererInstance.plainSubstrByWidth(this.text.substring(this.lineScrollOffset), j);
         int k = s.length() + this.lineScrollOffset;
         if (p_146199_1_ == this.lineScrollOffset) {
            this.lineScrollOffset = this.lineScrollOffset - this.fontRendererInstance.plainSubstrByWidth(this.text, j, true).length();
         }

         if (p_146199_1_ > k) {
            this.lineScrollOffset += p_146199_1_ - k;
         } else if (p_146199_1_ <= this.lineScrollOffset) {
            this.lineScrollOffset = this.lineScrollOffset - (this.lineScrollOffset - p_146199_1_);
         }

         this.lineScrollOffset = Mth.clamp(this.lineScrollOffset, 0, i);
      }
   }

   public void setCanLoseFocus(boolean p_146205_1_) {
      this.canLoseFocus = p_146205_1_;
   }

   public boolean getVisible() {
      return this.visible;
   }

   public void setVisible(boolean p_146189_1_) {
      this.visible = p_146189_1_;
   }
}
