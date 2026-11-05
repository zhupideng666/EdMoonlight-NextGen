// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.particle;

import wtf.moonlight.util.render.ScaledResolution;

import java.util.Random;

public class Particle {
   public float x;
   public float y;
   public float radius;
   public float speed;
   public float ticks;
   public float opacity;

   public Particle(ScaledResolution sr, float r, float s) {
      this.x = new Random().nextFloat() * sr.getScaledWidth();
      this.y = new Random().nextFloat() * sr.getScaledHeight();
      this.ticks = new Random().nextFloat() * sr.getScaledHeight() / 2.0F;
      this.radius = r;
      this.speed = s;
   }
}
