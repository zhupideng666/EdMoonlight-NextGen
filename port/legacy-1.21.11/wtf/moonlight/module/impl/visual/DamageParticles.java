package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Projection;
import org.joml.Vector3fc;

import net.minecraft.world.entity.LivingEntity;

import com.cubk.EventTarget;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Random;
import wtf.moonlight.events.misc.EntityUpdateEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;

@ModuleInfo(
   name = "DamageParticles",
   category = Categor.Visual
)
public class DamageParticles extends Module {
   private final Object2FloatOpenHashMap<LivingEntity> healthMap = new Object2FloatOpenHashMap<>();
   private final ArrayDeque<DamageParticles.Particles> particles = new ArrayDeque<>();

   @EventTarget
   public void onUpdate(EntityUpdateEvent e) {
      LivingEntity entity = e.getEntity();
      if (entity != mc.player) {
         if (!this.healthMap.containsKey(entity)) {
            this.healthMap.put(entity, entity.getHealth());
         }

         float floatValue = this.healthMap.getFloat(entity);
         float health = entity.getHealth();
         if (floatValue != health) {
            boolean heal = health > floatValue;
            boolean crit = entity.invulnerableTime < 18 || mc.player.getDeltaMovement().y < 0.0 && !mc.player.onGround();
            String color = heal ? "§a" : (crit ? "§c" : "§e");
            String text = floatValue - health < 0.0F ? color + roundToPlace((floatValue - health) * -1.0F, 1) : color + roundToPlace(floatValue - health, 1);
            DamageParticles.Location location = new DamageParticles.Location(entity);
            location.setY(entity.getBoundingBox().minY + (entity.getBoundingBox().maxY - entity.getBoundingBox().minY) / 2.0);
            location.setX(location.getX() - 0.5 + new Random(System.currentTimeMillis()).nextInt(5) * 0.1);
            location.setZ(location.getZ() - 0.5 + new Random(System.currentTimeMillis() + 1L).nextInt(5) * 0.1);
            this.particles.add(new DamageParticles.Particles(location, text));
            this.healthMap.remove(entity);
            this.healthMap.put(entity, entity.getHealth());
         }
      }
   }

   @EventTarget
   public void onRender(Render2DEvent e) {
      // 1.8 drew the text as a camera-facing billboard in the world pass (scale 0.03 per font pixel).
      // 1.21: text cannot be drawn in the world pass of the client renderer, so the billboard is projected
      // and drawn in the HUD pass with the same on-screen size.
      // EdMoonlight-TODO: 1.8 text was depth tested (hidden behind blocks); the HUD pass draws it through walls
      if (e.graphics() == null) {
         return;
      }

      Vector3fc up = mc.gameRenderer.getMainCamera().upVector();
      double size = 0.03;

      for (DamageParticles.Particles p : this.particles) {
         double x = p.location.getX();
         double y = p.location.getY();
         double z = p.location.getZ();
         float[] pos = Projection.project2D(x, y, z);
         float[] top = Projection.project2D(x + up.x() * size, y + up.y() * size, z + up.z() * size);
         if (pos == null || top == null) {
            continue;
         }

         float scale = (float)Math.hypot(top[0] - pos[0], top[1] - pos[1]);
         e.graphics().pose().pushMatrix();
         e.graphics().pose().translate(pos[0], pos[1]);
         e.graphics().pose().scale(scale, scale);
         RenderUtil.drawVanillaShadow(mc.font, p.text, -(mc.font.width(p.text) / 2), -(mc.font.lineHeight - 1), 0);
         RenderUtil.drawVanillaShadow(mc.font, p.text, -(mc.font.width(p.text) / 2), -(mc.font.lineHeight - 1), 0);
         e.graphics().pose().popMatrix();
      }
   }

   public static double roundToPlace(double p_roundToPlace_0_, int p_roundToPlace_2_) {
      if (p_roundToPlace_2_ < 0) {
         throw new IllegalArgumentException();
      } else {
         return new BigDecimal(p_roundToPlace_0_).setScale(p_roundToPlace_2_, RoundingMode.HALF_UP).doubleValue();
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent eventUpdate) {
      Iterator<DamageParticles.Particles> iterator = this.particles.iterator();

      while (iterator.hasNext()) {
         DamageParticles.Particles update = iterator.next();
         update.ticks++;
         if (update.ticks <= 10) {
            update.location.setY(update.location.getY() + update.ticks * 0.005);
         }

         if (update.ticks > 20) {
            iterator.remove();
         }
      }
   }

   public static class Location {
      private double x;
      private double y;
      private double z;
      private float yaw;
      private float pitch;

      public Location(double x, double y, double z, float yaw, float pitch) {
         this.x = x;
         this.y = y;
         this.z = z;
         this.yaw = yaw;
         this.pitch = pitch;
      }

      public Location(LivingEntity entity) {
         this.x = entity.getX();
         this.y = entity.getY();
         this.z = entity.getZ();
         this.yaw = 0.0F;
         this.pitch = 0.0F;
      }

      public double getX() {
         return this.x;
      }

      public double getY() {
         return this.y;
      }

      public double getZ() {
         return this.z;
      }

      public float getYaw() {
         return this.yaw;
      }

      public float getPitch() {
         return this.pitch;
      }

      public void setX(double x) {
         this.x = x;
      }

      public void setY(double y) {
         this.y = y;
      }

      public void setZ(double z) {
         this.z = z;
      }

      public void setYaw(float yaw) {
         this.yaw = yaw;
      }

      public void setPitch(float pitch) {
         this.pitch = pitch;
      }
   }

   public static class Particles {
      public int ticks;
      public DamageParticles.Location location;
      public String text;

      public Particles(DamageParticles.Location location, String text) {
         this.location = location;
         this.text = text;
         this.ticks = 0;
      }
   }
}
