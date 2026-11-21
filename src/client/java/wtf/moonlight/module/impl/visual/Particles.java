package wtf.moonlight.module.impl.visual;
import net.minecraft.client.CameraType;
import wtf.moonlight.Client;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Tessellator;
import wtf.moonlight.util.render.legacy.Tessellator.WorldRenderer;
import wtf.moonlight.util.render.legacy.DefaultVertexFormats;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.advanced.impl.SmoothStepAnimation;

@ModuleInfo(
   name = "Particles",
   category = Categor.Visual
)
public class Particles extends Module {
   /** 1.8 client Entity.getSmoothDistanceToCoord: distance from the entity's partial-tick position. */
   private static float getSmoothDistanceToCoord(net.minecraft.world.entity.Entity entity, float x, float y, float z) {
      float pTicks = wtf.moonlight.util.MathUtil.partialTicks();
      double xposme = entity.xOld + (entity.getX() - entity.xOld) * pTicks;
      double yposme = entity.yOld + (entity.getY() - entity.yOld) * pTicks;
      double zposme = entity.zOld + (entity.getZ() - entity.zOld) * pTicks;
      float f = (float)(xposme - x);
      float f1 = (float)(yposme - y);
      float f2 = (float)(zposme - z);
      return net.minecraft.util.Mth.sqrt(f * f + f1 * f1 + f2 * f2);
   }

   /** 1.8 RenderManager.playerViewX: the pitch, not mirrored in front view (the 1.21 camera negates it there). */
   private static float playerViewX() {
      float pitch = mc.gameRenderer.mainCamera().xRot();
      return mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT ? -pitch : pitch;
   }

   /** 1.8 client {@code WorldRenderer.color(int argb)} overload (the legacy buffer only has the 4-component versions). */
   private static Tessellator.WorldRenderer argb(Tessellator.WorldRenderer buffer, int color) {
      return buffer.color(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, color >>> 24 & 0xFF);
   }

   private final ListValue physics = new ListValue("Physics", new String[]{"Drop", "Fly"}, "Fly", this);
   public final ListValue mode = new ListValue("Mode", new String[]{"Bloom", "Stars", "Hearts", "Dollars", "SnowFlake"}, "SnowFlake", this);
   private final BoolValue lime = new BoolValue("Lime", false, this);
   private final BoolValue lighting = new BoolValue("Lighting", false, this);
   private final SliderValue size = new SliderValue("Size", 7.0F, 1.0F, 200.0F, this);
   private final SliderValue count = new SliderValue("Count", 100.0F, 20.0F, 1000.0F, this);
   private final ArrayList<Particles.FirePart> FIRE_PARTS_LIST = new ArrayList<>();
   private final Random random = new Random();
   private final Tessellator tessellator = Tessellator.getInstance();
   private final WorldRenderer buffer = this.tessellator.getWorldRenderer();
   private boolean updating;

   private Interface ui;

   private int getPartColor(Particles.FirePart part) {
      if (this.ui == null) this.ui = this.getModule(Interface.class);
      return this.ui.color(0, (int)(part.animation.getOutput() * 255.0));
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      // ShadowPlayer prediction can fire UpdateEvent recursively. The particle
      // collection is render-thread state and must not be touched from Netty.
      if (!mc.isSameThread() || this.updating) {
         return;
      }

      this.updating = true;
      try {
         if (mc.player == null || mc.level == null) {
            this.FIRE_PARTS_LIST.clear();
            return;
         }

         if (mc.player.tickCount == 1) {
            this.FIRE_PARTS_LIST.forEach(Particles.FirePart::setToRemove);
         }

         this.FIRE_PARTS_LIST.forEach(Particles.FirePart::updatePart);
         this.FIRE_PARTS_LIST.removeIf(Particles.FirePart::isToRemove);

         while (this.FIRE_PARTS_LIST.size() < this.count.getValue()) {
            Vec3 spawnPos = mc.player
               .position()
               .add(MathUtil.randomizeDouble(-72.0, 72.0), MathUtil.randomizeDouble(-20.0, 80.0), MathUtil.randomizeDouble(-85.0, 85.0));
            Particles.FirePart newPart;
            if (this.physics.is("Drop")) {
               newPart = new Particles.FirePart(spawnPos);
               newPart.motionX = 0.0F;
               newPart.motionZ = 0.0F;
               newPart.motionY = (float)MathUtil.randomizeDouble(-0.08F, -0.03F);
            } else {
               newPart = new Particles.FirePart(spawnPos);
               newPart.motionX = (float)MathUtil.randomizeDouble(-0.4F, 0.4F);
               newPart.motionZ = (float)MathUtil.randomizeDouble(-0.4F, 0.4F);
               newPart.motionY = (float)MathUtil.randomizeDouble(-0.1F, 0.1F);
            }

            this.FIRE_PARTS_LIST.add(newPart);
         }
      } finally {
         this.updating = false;
      }
   }

   /** Particle with its trail and sparks inside the view frustum (parts spawn all around the player). */
   private final List<Particles.FirePart> visible = new ArrayList<>();

   private boolean inView(Particles.FirePart part) {
      Vec3 p = part.getPosVec();
      double x0 = p.x, y0 = p.y, z0 = p.z, x1 = p.x, y1 = p.y, z1 = p.z;
      // oldest and middle trail point: the trail is a short, nearly straight path (scanning all points cost more than the test)
      int n = part.TRAIL_PARTS.size();
      for (int i = 0; i < 2 && n > 0; i++) {
         Particles.TrailPart t = part.TRAIL_PARTS.get(i == 0 ? 0 : n / 2);
         x0 = Math.min(x0, t.x);
         y0 = Math.min(y0, t.y);
         z0 = Math.min(z0, t.z);
         x1 = Math.max(x1, t.x);
         y1 = Math.max(y1, t.y);
         z1 = Math.max(z1, t.z);
      }
      // sprite half size (the lighting sprite is 3x) and spark spread
      double r = Math.max(1.5, this.size.getValue() * 0.1 * (this.lighting.get() ? 1.5 : 0.5) + 0.5);
      return wtf.moonlight.util.render.RenderUtil.isBBInFrustum(new net.minecraft.world.phys.AABB(x0 - r, y0 - r, z0 - r, x1 + r, y1 + r, z1 + r));
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.FIRE_PARTS_LIST.isEmpty()) {
         this.setupGLDrawsFireParts(() -> {
            String var2 = this.mode.getValue();
            switch (var2) {
               case "Bloom":
                  this.bindResource(Client.id("texture/fireflies/firefly.png"));
                  break;
               case "Stars":
                  this.bindResource(Client.id("texture/fireflies/star.png"));
                  break;
               case "Hearts":
                  this.bindResource(Client.id("texture/fireflies/heart.png"));
                  break;
               case "Dollars":
                  this.bindResource(Client.id("texture/fireflies/dollar.png"));
                  break;
               case "SnowFlake":
                  this.bindResource(Client.id("texture/fireflies/snowflake.png"));
            }

            // all trails / sparks first, then all sprites: Draw3D flushes a batch whenever blend or texture changes, and
            // drawing part by part switched both twice per particle (one Vulkan render pass each)
            this.visible.clear();
            for (Particles.FirePart part : this.FIRE_PARTS_LIST) {
               if (this.inView(part)) this.visible.add(part);
            }
            List<Particles.FirePart> visible = this.visible;
            float pTicks = event.partialTicks();
            if (this.lime.get()) {
               GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
               for (Particles.FirePart part : visible) {
                  int color = this.getPartColor(part);
                  this.drawSparkPartsList(color, part, pTicks);
                  this.drawTrailPartsList(color, part);
               }
               GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
            }
            for (Particles.FirePart part : visible) {
               this.drawPart(part, pTicks);
            }
         });
      }
   }

   private void bindResource(Identifier toBind) {
      RenderUtil.bindTexture(toBind);
   }

   private void drawBindedTexture(float x, float y, float x2, float y2, int c) {
      // EdMoonlight-TODO: the legacy GL world path draws quads untextured (Draw3D has no textured pipeline), so the particle textures (star, heart, ...) are lost
      this.buffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
      argb(this.buffer.pos(x, y, 0.0).tex(0.0, 0.0), c).endVertex();
      argb(this.buffer.pos(x, y2, 0.0).tex(0.0, 1.0), c).endVertex();
      argb(this.buffer.pos(x2, y2, 0.0).tex(1.0, 1.0), c).endVertex();
      argb(this.buffer.pos(x2, y, 0.0).tex(1.0, 0.0), c).endVertex();
      this.tessellator.draw();
   }

   /** The sprite of one particle (its sparks and trail are drawn before all sprites, see onRender3D). */
   private void drawPart(Particles.FirePart part, float pTicks) {
      Vec3 pos = part.getRenderPosVec(pTicks);
      GlStateManager.pushMatrix();
      GlStateManager.translate(pos.x, pos.y, pos.z);
      GL11.glNormal3d(1.0, 1.0, 1.0);
      GlStateManager.rotate(-mc.gameRenderer.mainCamera().yRot(), 0.0F, 1.0F, 0.0F);
      GlStateManager.rotate(playerViewX(), mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT ? -1.0F : 1.0F, 0.0F, 0.0F);
      GlStateManager.scale(-0.1, -0.1, 0.1);
      float scale = this.size.getValue();
      int color = this.getPartColor(part);
      this.drawBindedTexture(-scale / 2.0F, -scale / 2.0F, scale / 2.0F, scale / 2.0F, color);
      if (this.lighting.get()) {
         float var5;
         this.drawBindedTexture(
            -(var5 = scale * 3.0F) / 2.0F,
            -var5 / 2.0F,
            var5 / 2.0F,
            var5 / 2.0F,
            ColorUtil.applyOpacity(ColorUtil.darker(color, 0.2F), (float)(part.animation.getOutput() / 7.0))
         );
      }

      GlStateManager.popMatrix();
   }

   private void drawSparkPartsList(int color, Particles.FirePart firePart, float partialTicks) {
      if (firePart.SPARK_PARTS.size() >= 2) {
         GL11.glDisable(3553);
         GL11.glEnable(3042);
         GL11.glDisable(3008);
         GL11.glEnable(2832);
         GL11.glPointSize(
            1.5F
               + 6.0F
                  * Mth.clamp(
                     1.0F
                        - (
                              getSmoothDistanceToCoord(
                                       mc.player,
                                       (float)firePart.getPosVec().x, (float)firePart.getPosVec().y + 1.6F, (float)firePart.getPosVec().z
                                    )
                                 - 3.0F
                           )
                           / 10.0F,
                     0.0F,
                     1.0F
                  )
         );
         GL11.glBegin(0);

         for (Particles.SparkPart spark : firePart.SPARK_PARTS) {
            RenderUtil.color(color);
            double x = spark.prevPosX + (spark.posX - spark.prevPosX) * partialTicks;
            double y = spark.prevPosY + (spark.posY - spark.prevPosY) * partialTicks;
            double z = spark.prevPosZ + (spark.posZ - spark.prevPosZ) * partialTicks;
            GL11.glVertex3d(x, y, z);
         }

         GL11.glEnd();
         GlStateManager.resetColor();
         GL11.glEnable(3008);
         GL11.glEnable(3553);
      }
   }

   private void setupGLDrawsFireParts(Runnable partsRender) {
      double glX = Draw3D.cameraPos().x;
      double glY = Draw3D.cameraPos().y;
      double glZ = Draw3D.cameraPos().z;
      GlStateManager.pushMatrix();
      GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
      // 1.8 entityRenderer.disableLightmap(): the client world pipeline has no lightmap
      GL11.glEnable(3042);
      GL11.glLineWidth(1.0F);
      GL11.glEnable(3553);
      GL11.glDisable(2896);
      GL11.glShadeModel(7425);
      GL11.glDisable(3008);
      GL11.glDisable(2884);
      GL11.glDepthMask(false);

      try {
         GlStateManager.translate(-glX, -glY, -glZ);

         try {
            partsRender.run();
         } catch (Throwable ignored) {
            // 1.8 buffer.reset(): the legacy buffer is cleared by the next begin()
         }

         GlStateManager.translate(glX, glY, glZ);
      } finally {
         GL11.glDepthMask(true);
         GL11.glEnable(2884);
         GL11.glEnable(3008);
         GL11.glLineWidth(1.0F);
         GL11.glShadeModel(7424);
         GL11.glEnable(3553);
         GlStateManager.resetColor();
         GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
         GlStateManager.popMatrix();
      }
   }

   private void drawTrailPartsList(int color, Particles.FirePart firePart) {
      if (firePart.TRAIL_PARTS.size() >= 2) {
         GL11.glDisable(3553);
         GL11.glLineWidth(
            1.0E-5F
               + 8.0F
                  * Mth.clamp(
                     1.0F
                        - (
                              getSmoothDistanceToCoord(
                                       mc.player,
                                       (float)firePart.getPosVec().x, (float)firePart.getPosVec().y + 1.6F, (float)firePart.getPosVec().z
                                    )
                                 - 3.0F
                           )
                           / 20.0F,
                     0.0F,
                     1.0F
                  )
         );
         GL11.glEnable(3042);
         GL11.glDisable(3008);
         GL11.glEnable(2848);
         GL11.glHint(3154, 4354);
         GL11.glBegin(3);

         for (Particles.TrailPart trail : firePart.TRAIL_PARTS) {
            RenderUtil.color(color);
            GL11.glVertex3d(trail.x, trail.y, trail.z);
         }

         GL11.glEnd();
         GlStateManager.resetColor();
         GL11.glEnable(3008);
         GL11.glDisable(2848);
         GL11.glHint(3154, 4352);
         GL11.glLineWidth(1.0F);
         GL11.glEnable(3553);
      }
   }

   private class FirePart {
      List<Particles.TrailPart> TRAIL_PARTS;
      List<Particles.SparkPart> SPARK_PARTS = new ArrayList<>();
      Vec3 prevPos;
      Vec3 pos;
      public SmoothStepAnimation animation = new SmoothStepAnimation(400, 1.0);
      float motionX;
      float motionY;
      float motionZ;
      protected int age = (int)MathUtil.randomizeDouble(100.0, 300.0);
      boolean toRemove;

      public FirePart(Vec3 pos) {
         this.pos = pos;
         this.prevPos = pos;
         this.TRAIL_PARTS = new ArrayList<>();
      }

      public Vec3 getPosVec() {
         return this.pos;
      }

      public Vec3 getRenderPosVec(float pTicks) {
         Vec3 pos = this.getPosVec();
         return pos.add(
            -(this.prevPos.x - pos.x) * pTicks, -(this.prevPos.y - pos.y) * pTicks, -(this.prevPos.z - pos.z) * pTicks
         );
      }

      public void updatePart() {
         double distanceSq = InstanceAccess.mc.player.distanceToSqr(this.pos.x, this.pos.y, this.pos.z);
         if (distanceSq > 4096.0) {
            this.age -= 8;
         } else if (!InstanceAccess.mc.level.isEmptyBlock(BlockPos.containing(this.pos.x, this.pos.y, this.pos.z))) {
            this.age -= 8;
         } else {
            this.age--;
         }

         this.prevPos = this.pos;
         this.pos = this.pos.add(this.motionX, this.motionY, this.motionZ);
         if (Particles.this.physics.is("Drop")) {
            this.motionX = this.motionX * (0.98F);
            this.motionZ = this.motionZ * (0.98F);
            this.motionY = this.motionY - (0.005F);
            if (this.pos.y < InstanceAccess.mc.player.getY() + 5.0) {
               this.motionY = this.motionY * (0.95F);
            }
         } else {
            this.motionX = this.motionX * (0.99F);
            this.motionZ = this.motionZ * (0.99F);
            this.motionY = this.motionY * (0.99F);
            if (Particles.this.random.nextInt(20) == 0) {
               this.motionX = this.motionX + (Particles.this.random.nextFloat() - 0.5F) * 0.02F;
               this.motionZ = this.motionZ + (Particles.this.random.nextFloat() - 0.5F) * 0.02F;
               this.motionY = this.motionY + (Particles.this.random.nextFloat() - 0.5F) * 0.01F;
            }
         }

         if (this.age <= 0) {
            this.setToRemove();
         }

         if (!this.TRAIL_PARTS.isEmpty()) {
            // 拖尾点原来从不衰减（age 恒为 30），每个粒子一生攒下几百个点、每帧全部重画；按设计只保留最近 30 tick
            for (Particles.TrailPart trailPart : this.TRAIL_PARTS) {
               trailPart.age--;
            }

            this.TRAIL_PARTS.removeIf(trailPart -> trailPart.age <= 0);
         }

         if (!this.SPARK_PARTS.isEmpty()) {
            this.SPARK_PARTS.removeIf(sparkPart -> sparkPart.age <= 0);
         }

         this.TRAIL_PARTS.add(new Particles.TrailPart(this));

         for (int i = 0; i < 2; i++) {
            this.SPARK_PARTS.add(new Particles.SparkPart(this));
         }

         this.SPARK_PARTS.forEach(Particles.SparkPart::motionSparkProcess);
      }

      public void setToRemove() {
         this.toRemove = true;
      }

      public boolean isToRemove() {
         return this.toRemove;
      }
   }

   private static class SparkPart {
      double posX;
      double posY;
      double posZ;
      double prevPosX;
      double prevPosY;
      double prevPosZ;
      double speed = Math.random() / 30.0;
      double radianYaw = Math.random() * 360.0;
      double radianPitch = -90.0 + Math.random() * 180.0;
      int age = 15;

      SparkPart(Particles.FirePart part) {
         this.posX = part.getPosVec().x;
         this.posY = part.getPosVec().y;
         this.posZ = part.getPosVec().z;
         this.prevPosX = this.posX;
         this.prevPosY = this.posY;
         this.prevPosZ = this.posZ;
      }

      void motionSparkProcess() {
         this.prevPosX = this.posX;
         this.prevPosY = this.posY;
         this.prevPosZ = this.posZ;
         double radYaw = Math.toRadians(this.radianYaw);
         this.posX = this.posX + Math.sin(radYaw) * this.speed;
         this.posY = this.posY + Math.cos(Math.toRadians(this.radianPitch - 90.0)) * this.speed;
         this.posZ = this.posZ + Math.cos(radYaw) * this.speed;
         this.age--;
      }
   }

   private static class TrailPart {
      double x;
      double y;
      double z;
      int age = 30;

      public TrailPart(Particles.FirePart part) {
         this.x = part.getPosVec().x;
         this.y = part.getPosVec().y;
         this.z = part.getPosVec().z;
      }
   }
}
