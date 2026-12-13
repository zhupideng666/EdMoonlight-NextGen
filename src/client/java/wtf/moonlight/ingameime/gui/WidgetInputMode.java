package wtf.moonlight.ingameime.gui;

import wtf.moonlight.util.render.animations.Ease;
import ingameime.InputMode;
import net.minecraft.client.Minecraft;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.ingameime.Config;
import wtf.moonlight.util.render.ScaledResolution;

/** 中/英模式提示：光标下方一个小白卡片，切换或打开输入法时显示 3 秒，最后 300ms 淡出 */
public class WidgetInputMode extends Widget {
   public final long ActiveTime = 3000L;
   private static final float SIZE = 12.0F;
   private long LastActive = 0L;
   private InputMode Mode = InputMode.AlphaNumeric;
   private String label = "A";
   private float labelW;

   public WidgetInputMode() {
      this.Padding = 5;
      this.DrawInline = false;
   }

   @Override
   public boolean isActive() {
      return System.currentTimeMillis() - this.LastActive <= 3000L;
   }

   public void setActive(boolean active) {
      if (active) {
         this.LastActive = System.currentTimeMillis();
      } else {
         this.LastActive = 0L;
      }
   }

   public void setMode(InputMode mode) {
      this.Mode = mode;
      this.setActive(true);
      this.isDirty = true;
      this.layout();
   }

   @Override
   public void layout() {
      if (this.isDirty) {
         this.label = this.Mode == InputMode.AlphaNumeric ? Config.AlphaModeText.getString() : Config.NativeModeText.getString();
         FontRenderer f = ImeStyle.font();
         f.preload(this.label);
         this.labelW = f.getStringWidth(this.label);
         this.Width = (int)Math.ceil(Math.max(SIZE, this.labelW + 6.0F));
         this.Height = (int)SIZE;
         ScaledResolution sr = new ScaledResolution(Minecraft.getInstance());
         this.X = Math.max(1, Math.min(this.offsetX, sr.getScaledWidth() - this.Width - 1));
         int below = this.offsetY + Minecraft.getInstance().font.lineHeight + 3;
         this.Y = below + this.Height > sr.getScaledHeight() - 1 ? this.offsetY - this.Height - 3 : below;
         this.isDirty = false;
      }
   }

   @Override
   public void draw() {
      if (this.isActive()) {
         long age = System.currentTimeMillis() - this.LastActive;
         float a = Ease.easeOutCubic(age / 110.0F) * Math.min(1.0F, (3000L - age) / 300.0F);
         if (a <= 0.01F) {
            return;
         }

         float w = this.Width;
         ImeStyle.card(this.X, this.Y, w, SIZE, 3.0F, a);
         int c = ImeStyle.argb(this.Mode == InputMode.AlphaNumeric ? ImeStyle.TEXT : ImeStyle.ACCENT, a);
         if (c != 0) {
            ImeStyle.font().drawString(this.label, this.X + (w - this.labelW) / 2.0F, ImeStyle.textY(this.Y + SIZE / 2.0F), c);
         }
      }
   }
}
