// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click;



import java.awt.Color;
import wtf.moonlight.module.impl.visual.ClickGUI;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

public class Component implements IComponent {
   private float x;
   private float y;
   private float width;
   private float height;
   private Color color = INSTANCE.getModuleManager().getModule(ClickGUI.class).color.getValue();
   private int colorRGB = this.color.getRGB();

   public void drawBackground(Color color) {
      RenderUtil.drawRect(this.x, this.y, this.width, this.height, color.getRGB());
   }

   public void drawRoundBackground(Color color) {
      RoundedUtil.drawRound(this.x, this.y, this.width, this.height, 3.0F, color);
   }

   public boolean isHovered(float mouseX, float mouseY) {
      return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + this.height;
   }

   public boolean isHovered(float mouseX, float mouseY, float height) {
      return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + height;
   }

   public boolean isVisible() {
      return true;
   }

   public float getX() {
      return this.x;
   }

   public float getY() {
      return this.y;
   }

   public float getWidth() {
      return this.width;
   }

   public float getHeight() {
      return this.height;
   }

   public Color getColor() {
      return this.color;
   }

   public int getColorRGB() {
      return this.colorRGB;
   }

   public void setX(float x) {
      this.x = x;
   }

   public void setY(float y) {
      this.y = y;
   }

   public void setWidth(float width) {
      this.width = width;
   }

   public void setHeight(float height) {
      this.height = height;
   }

   public void setColor(Color color) {
      this.color = color;
   }

   public void setColorRGB(int colorRGB) {
      this.colorRGB = colorRGB;
   }
}
