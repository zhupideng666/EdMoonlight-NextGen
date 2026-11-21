package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import wtf.moonlight.util.render.legacy.GlStateManager;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "HitParticles",
   category = Categor.Visual
)
public class HitParticles extends Module {
   public final ListValue modeValue = new ListValue("Mode", new String[]{"Triangle", "Circle"}, "Triangle", this);
   private final SliderValue amount = new SliderValue("Amount", 3.0F, 0.0F, 10.0F, this);
   private final BoolValue physics = new BoolValue("Physics", true, this);
   private final List<HitParticles.AttackParticle> particles = new ArrayList<>();
   private final TimerUtil timer = new TimerUtil();

   @EventTarget
   private void onUpdate(UpdateEvent event) {
      KillAura killAura = this.getModule(KillAura.class);
      if (killAura.isEnabled() && killAura.target != null && killAura.target.hurtTime != 0) {
         for (int i = 1; i < this.amount.getValue(); i++) {
            this.particles
               .add(
                  new HitParticles.AttackParticle(
                     new Vec3(
                        killAura.target.getX() + (Math.random() - 0.5) * 0.5,
                        killAura.target.getY() + Math.random() + 0.5,
                        killAura.target.getZ() + (Math.random() - 0.5) * 0.5
                     )
                  )
               );
         }
      }
   }

   @EventTarget
   private void onRender3D(Render3DEvent event) {
      if (!this.particles.isEmpty()) {
         for (int i = 0; i <= this.timer.getTime() / 1.0E11; i++) {
            if (this.physics.get()) {
               this.particles.forEach(HitParticles.AttackParticle::update);
            } else {
               this.particles.forEach(HitParticles.AttackParticle::updateWithoutPhysics);
            }
         }

         this.particles.removeIf(particle -> mc.player.distanceToSqr(particle.position.x, particle.position.y, particle.position.z) > 300.0);
         this.timer.reset();
         this.renderParticles(this.particles);
      }
   }

   public void renderParticles(List<HitParticles.AttackParticle> particles) {
      GL11.glEnable(3042);
      GL11.glDisable(3553);
      GL11.glEnable(2848);
      GL11.glBlendFunc(770, 771);
      long currentMillis = System.currentTimeMillis();
      int i = 0;
      int count = 0;

      for (HitParticles.AttackParticle particle : particles) {
         Vector3d v = particle.position;
         boolean draw = true;
         i++;
         float aOffset = (float)((currentMillis + i * 100L) % 2000L) / 1000.0F;
         double x = v.x - Draw3D.cameraPos().x;
         double y = v.y - Draw3D.cameraPos().y;
         double z = v.z - Draw3D.cameraPos().z;
         double distanceFromPlayer = mc.player.distanceToSqr(v.x, v.y - 1.0, v.z);
         Color color = new Color(this.getModule(Interface.class).color(count));
         int quality = (int)(distanceFromPlayer * 4.0 + 10.0);
         if (quality > 350) {
            quality = 350;
         }

         if (!RenderUtil.isBBInFrustum(new AABB(v.x - 0.125, v.y, v.z - 0.125, v.x + 0.125, v.y + 0.25, v.z + 0.125) /* 1.8: new EntityEgg(world, x, y, z) bounding box */)) {
            draw = false;
         }

         if (i % 10 != 0 && distanceFromPlayer > 25.0) {
            draw = false;
         }

         if (i % 3 == 0 && distanceFromPlayer > 15.0) {
            draw = false;
         }

         if (draw) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            GlStateManager.scale(-0.04F, -0.04F, -0.04F);
            GlStateManager.rotate(-mc.gameRenderer.mainCamera().yRot(), 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(playerViewX(), mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT ? -1.0F : 1.0F, 0.0F, 0.0F);
            if (this.modeValue.getValue().equals("Triangle")) {
               glDrawTriangle(0.0, -1.5, -1.0, 0.0, 1.0, 0.0, color.hashCode());
               if (distanceFromPlayer < 4.0) {
                  glDrawTriangle(0.0, -1.5, -1.0, 0.0, 1.0, 0.0, new Color(color.getRed(), color.getGreen(), color.getBlue(), 50).hashCode());
               }

               if (distanceFromPlayer < 20.0) {
                  glDrawTriangle(0.0, -1.5, -1.0, 0.0, 1.0, 0.0, new Color(color.getRed(), color.getGreen(), color.getBlue(), 30).hashCode());
               }
            }

            if (Objects.equals(this.modeValue.getValue(), "Circle")) {
               drawFilledCircleNoGL(0.0F, 0.0F, 0.7, color.hashCode(), quality);
               if (distanceFromPlayer < 4.0) {
                  drawFilledCircleNoGL(0.0F, 0.0F, 1.4, new Color(color.getRed(), color.getGreen(), color.getBlue(), 50).hashCode(), quality);
               }

               if (distanceFromPlayer < 20.0) {
                  drawFilledCircleNoGL(0.0F, 0.0F, 2.3, new Color(color.getRed(), color.getGreen(), color.getBlue(), 30).hashCode(), quality);
               }
            }

            GlStateManager.scale(0.8F, 0.8F, 0.8F);
            GlStateManager.popMatrix();
            count += 15;
         }
      }

      GL11.glDisable(2848);
      GL11.glEnable(3553);
      GL11.glDisable(3042);
      GL11.glColor3d(255.0, 255.0, 255.0);
   }

   /** 1.8 RenderManager.playerViewX: the pitch, not mirrored in front view (the 1.21 camera negates it there). */
   private static float playerViewX() {
      float pitch = mc.gameRenderer.mainCamera().xRot();
      return mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT ? -pitch : pitch;
   }

   // 1.8 RenderUtil.glDrawTriangle / drawFilledCircleNoGL: immediate-mode GL, so they draw in the current (world) matrix.
   // The 1.21 RenderUtil versions draw through Draw2D (GUI only), hence these copies on the legacy GL emulation.
   private static void glDrawTriangle(double x, double y, double x1, double y1, double x2, double y2, int colour) {
      RenderUtil.color(colour);
      GL11.glBegin(4);
      GL11.glVertex2d(x, y);
      GL11.glVertex2d(x1, y1);
      GL11.glVertex2d(x2, y2);
      GL11.glEnd();
   }

   private static void drawFilledCircleNoGL(float x, float y, double r, int c, int quality) {
      RenderUtil.color(c);
      GL11.glBegin(6);

      for (int i = 0; i <= 360 / quality; i++) {
         double x2 = Math.sin(i * quality * Math.PI / 180.0) * r;
         double y2 = Math.cos(i * quality * Math.PI / 180.0) * r;
         GL11.glVertex2d(x + x2, y + y2);
      }

      GL11.glEnd();
   }

   public static class AttackParticle {
      private final TimerUtil removeTimer = new TimerUtil();
      // 1.8 Vec3 (client copy had mutable coordinates); 1.21 Vec3 is immutable
      public final Vector3d position;
      private final Vector3d delta;

      public AttackParticle(Vec3 position) {
         this.position = new Vector3d(position.x, position.y, position.z);
         this.delta = new Vector3d((Math.random() * 2.5 - 1.25) * 0.04 + 0.0, (Math.random() * 0.5 - 0.2) * 0.04 + 0.0, (Math.random() * 2.5 - 1.25) * 0.04 + 0.0);
         this.removeTimer.reset();
      }

      public void update() {
         Block block1 = getBlock(this.position.x, this.position.y, this.position.z + this.delta.z);
         if (!(block1 instanceof AirBlock) && !(block1 instanceof VegetationBlock) && !(block1 instanceof LiquidBlock)) {
            this.delta.z *= -0.8;
         }

         Block block2;
         if (!((block2 = getBlock(this.position.x, this.position.y + this.delta.y, this.position.z)) instanceof AirBlock)
            && !(block2 instanceof VegetationBlock)
            && !(block2 instanceof LiquidBlock)) {
            this.delta.x *= 0.99F;
            this.delta.z *= 0.99F;
            this.delta.y *= -0.5;
         }

         Block block3;
         if (!((block3 = getBlock(this.position.x + this.delta.x, this.position.y, this.position.z)) instanceof AirBlock)
            && !(block3 instanceof VegetationBlock)
            && !(block3 instanceof LiquidBlock)) {
            this.delta.x *= -0.8;
         }

         this.updateWithoutPhysics();
      }

      public void updateWithoutPhysics() {
         this.position.x = this.position.x + this.delta.x;
         this.position.y = this.position.y + this.delta.y;
         this.position.z = this.position.z + this.delta.z;
         this.delta.x *= 0.998F;
         this.delta.y -= 3.1E-5;
         this.delta.z *= 0.998F;
      }

      public static Block getBlock(double offsetX, double offsetY, double offsetZ) {
         return Minecraft.getInstance().level.getBlockState(BlockPos.containing(offsetX, offsetY, offsetZ)).getBlock();
      }
   }
}
