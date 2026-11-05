package wtf.moonlight.ingameime.gui;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Draw2D;

public class Widget {
   public int offsetX;
   public int offsetY;
   public int TextColor = -16777216;
   public int Background = -336860181;
   public int Padding = 1;
   public int X;
   public int Y;
   public int Width;
   public int Height;
   public boolean DrawInline = true;
   protected boolean isDirty = true;

   public boolean isActive() {
      return false;
   }

   public void layout() {
      this.Width = this.Width + 2 * this.Padding;
      this.Height = this.Height + 2 * this.Padding;
      this.X = this.offsetX;
      this.Y = this.offsetY + (this.DrawInline ? 0 : Minecraft.getInstance().font.lineHeight);
      ScaledResolution scaledresolution = new ScaledResolution(Minecraft.getInstance());
      int displayHeight = scaledresolution.getScaledHeight();
      int displayWidth = scaledresolution.getScaledWidth();
      if (this.X + this.Width > displayWidth) {
         this.X = Math.max(0, displayWidth - this.Width);
      }

      if (this.Y + this.Height > displayHeight) {
         this.Y = (this.DrawInline ? displayHeight : this.offsetY) - this.Height;
      }

      this.isDirty = false;
   }

   public void draw() {
      Draw2D.rect(this.X, this.Y, this.Width, this.Height, this.Background);
   }

   public void setPos(int x, int y) {
      if (this.offsetX != x || this.offsetY != y) {
         this.offsetX = x;
         this.offsetY = y;
         this.isDirty = true;
         this.layout();
      }
   }
}
