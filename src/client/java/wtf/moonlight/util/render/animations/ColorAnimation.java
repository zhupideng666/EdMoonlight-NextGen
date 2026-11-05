package wtf.moonlight.util.render.animations;

import java.awt.Color;

public class ColorAnimation {
   private Color color;
   private float r;
   private float g;
   private float b;
   private float a;

   public ColorAnimation(Color color) {
      this.color = color;
   }

   public void animateTo(Color color, float speed) {
      this.r = LinearAnimation.animate(this.r, color.getRed(), speed);
      this.g = LinearAnimation.animate(this.g, color.getGreen(), speed);
      this.b = LinearAnimation.animate(this.b, color.getBlue(), speed);
      this.a = LinearAnimation.animate(this.a, color.getAlpha(), speed);
      this.color = new Color((int)this.r, (int)this.g, (int)this.b, (int)this.a);
   }

   public Color getColor() {
      return this.color;
   }

   public void setColor(Color color) {
      this.color = color;
   }
}
