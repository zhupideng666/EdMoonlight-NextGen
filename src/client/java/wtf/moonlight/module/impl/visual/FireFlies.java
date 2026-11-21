package wtf.moonlight.module.impl.visual;
import wtf.moonlight.Client;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.client.CameraType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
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
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.SmoothStepAnimation;

@ModuleInfo(
   name = "FireFlies",
   category = Categor.Visual
)
public class FireFlies extends Module {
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

   private final BoolValue darkImprint = new BoolValue("Dark Imprint", false, this);
   private final BoolValue lighting = new BoolValue("Lighting", false, this);
   private final SliderValue spawnDelay = new SliderValue("Spawn Delay", 3.0F, 1.0F, 10.0F, this);
   private final SliderValue maxAliveTime = new SliderValue("Max Alive Time", 1000.0F, 500.0F, 6000.0F, 500.0F, this);
   private final ArrayList<FireFlies.FirePart> FIRE_PARTS_LIST = new ArrayList<>();
   private final Identifier FIRE_PART_TEX = Client.id("texture/fireflies/firepart.png");
   private final Tessellator tessellator = Tessellator.getInstance();
   private final WorldRenderer buffer = this.tessellator.getWorldRenderer();

   private int getPartColor(FireFlies.FirePart part) {
      int color = this.getModule(Interface.class).color();
      float alpha = (float)part.animation.getOutput();
      return ColorUtil.applyOpacity(color, alpha);
   }

   private float getRandom(double min, double max) {
      return (float)MathUtil.randomizeDouble(min, max);
   }

   private Vec3 generateVecForPart(double rangeXZ, double rangeY) {
      Vec3 pos = mc.player
         .position()
         .add(this.getRandom(-rangeXZ, rangeXZ), this.getRandom(-rangeY / 2.0, rangeY), this.getRandom(-rangeXZ, rangeXZ));

      for (int i = 0; i < 30; i++) {
         pos = mc.player
            .position()
            .add(this.getRandom(-rangeXZ, rangeXZ), this.getRandom(-rangeY / 2.0, rangeY), this.getRandom(-rangeXZ, rangeXZ));
      }

      return pos;
   }

   private void setupGLDrawsFireParts(Runnable partsRender) {
      double glX = Draw3D.cameraPos().x;
      double glY = Draw3D.cameraPos().y;
      double glZ = Draw3D.cameraPos().z;
      GlStateManager.pushMatrix();
      GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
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

   private void bindResource(Identifier toBind) {
      RenderUtil.bindTexture(toBind);
   }

   private void drawBindedTexture(float x, float y, float x2, float y2, int c) {
      this.buffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
      argb(this.buffer.pos(x, y, 0.0).tex(0.0, 0.0), c).endVertex();
      argb(this.buffer.pos(x, y2, 0.0).tex(0.0, 1.0), c).endVertex();
      argb(this.buffer.pos(x2, y2, 0.0).tex(1.0, 1.0), c).endVertex();
      argb(this.buffer.pos(x2, y, 0.0).tex(1.0, 0.0), c).endVertex();
      this.tessellator.draw();
   }

   /** The sprite of one firefly (its sparks and trail are drawn before all sprites, see onRender3D). */
   private void drawPart(FireFlies.FirePart part, float pTicks) {
      Vec3 pos = part.getRenderPosVec(pTicks);
      GlStateManager.pushMatrix();
      GlStateManager.translate(pos.x, pos.y, pos.z);
      GL11.glNormal3d(1.0, 1.0, 1.0);
      // EdMoonlight-TODO: the legacy GL world path draws quads untextured (Draw3D has no textured pipeline), so the firepart glow texture is lost
      GlStateManager.rotate(-mc.gameRenderer.mainCamera().yRot(), 0.0F, 1.0F, 0.0F);
      GlStateManager.rotate(playerViewX(), mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT ? -1.0F : 1.0F, 0.0F, 0.0F);
      GlStateManager.scale(-0.1, -0.1, 0.1);
      float scale = 7.0F;
      this.drawBindedTexture(-scale / 2.0F, -scale / 2.0F, scale / 2.0F, scale / 2.0F, this.getPartColor(part));
      if (this.lighting.get()) {
         float var5;
         this.drawBindedTexture(
            -(var5 = scale * 3.0F) / 2.0F,
            -var5 / 2.0F,
            var5 / 2.0F,
            var5 / 2.0F,
            ColorUtil.applyOpacity(ColorUtil.darker(this.getPartColor(part), 0.2F), (float)(part.animation.getOutput() / 7.0))
         );
      }

      GlStateManager.popMatrix();
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null || mc.level == null) {
         this.FIRE_PARTS_LIST.clear();
         return;
      }

      if (mc.player.tickCount == 1) {
         this.FIRE_PARTS_LIST.forEach(FireFlies.FirePart::setToRemove);
      }

      this.FIRE_PARTS_LIST.forEach(FireFlies.FirePart::updatePart);
      this.FIRE_PARTS_LIST.removeIf(FireFlies.FirePart::isToRemove);
      if (mc.player.tickCount % (int)(this.spawnDelay.getValue() + 1.0F) == 0) {
         this.FIRE_PARTS_LIST.add(new FireFlies.FirePart(this.generateVecForPart(10.0, 4.0), this.maxAliveTime.getValue()));
         this.FIRE_PARTS_LIST.add(new FireFlies.FirePart(this.generateVecForPart(6.0, 5.0), this.maxAliveTime.getValue()));
      }
   }

   /** Particle with its trail and sparks inside the view frustum (parts spawn all around the player). */
   private final List<FireFlies.FirePart> visible = new ArrayList<>();

   private boolean inView(FireFlies.FirePart part) {
      Vec3 p = part.getPosVec();
      double x0 = p.x, y0 = p.y, z0 = p.z, x1 = p.x, y1 = p.y, z1 = p.z;
      // oldest and middle trail point: the trail is a short, nearly straight path (scanning all points cost more than the test)
      int n = part.TRAIL_PARTS.size();
      for (int i = 0; i < 2 && n > 0; i++) {
         FireFlies.TrailPart t = part.TRAIL_PARTS.get(i == 0 ? 0 : n / 2);
         x0 = Math.min(x0, t.x);
         y0 = Math.min(y0, t.y);
         z0 = Math.min(z0, t.z);
         x1 = Math.max(x1, t.x);
         y1 = Math.max(y1, t.y);
         z1 = Math.max(z1, t.z);
      }
      // sprite half size (the lighting sprite is 3x) and spark spread
      double r = 1.5;
      return wtf.moonlight.util.render.RenderUtil.isBBInFrustum(new net.minecraft.world.phys.AABB(x0 - r, y0 - r, z0 - r, x1 + r, y1 + r, z1 + r));
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.FIRE_PARTS_LIST.isEmpty()) {
         this.setupGLDrawsFireParts(() -> {
            this.bindResource(this.FIRE_PART_TEX);
            // all trails / sparks first, then all sprites: Draw3D flushes a batch whenever blend or texture changes, and
            // drawing part by part switched twice per firefly (one Vulkan render pass each)
            this.visible.clear();
            for (FireFlies.FirePart part : this.FIRE_PARTS_LIST) {
               if (this.inView(part)) this.visible.add(part);
            }
            List<FireFlies.FirePart> visible = this.visible;
            float pTicks = event.partialTicks();
            if (this.darkImprint.get()) GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            for (FireFlies.FirePart part : visible) {
               int color = this.getPartColor(part);
               this.drawSparkPartsList(color, part, pTicks);
               this.drawTrailPartsList(color, part);
            }
            if (this.darkImprint.get()) GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
            for (FireFlies.FirePart part : visible) {
               this.drawPart(part, pTicks);
            }
         });
      }
   }

   private void drawSparkPartsList(int color, FireFlies.FirePart firePart, float partialTicks) {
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
                                 mc.player, (float)firePart.getPosVec().x, (float)firePart.getPosVec().y + 1.6F, (float)firePart.getPosVec().z
                              )
                                 - 3.0F
                           )
                           / 10.0F,
                     0.0F,
                     1.0F
                  )
         );
         GL11.glBegin(0);

         for (FireFlies.SparkPart spark : firePart.SPARK_PARTS) {
            RenderUtil.color(color);
            GL11.glVertex3d(spark.getRenderPosX(partialTicks), spark.getRenderPosY(partialTicks), spark.getRenderPosZ(partialTicks));
         }

         GL11.glEnd();
         GlStateManager.resetColor();
         GL11.glEnable(3008);
         GL11.glEnable(3553);
      }
   }

   private void drawTrailPartsList(int color, FireFlies.FirePart firePart) {
      if (firePart.TRAIL_PARTS.size() >= 2) {
         if (firePart.TRAIL_PARTS.size() > 10 && System.currentTimeMillis() % 5L == 0L) {
            firePart.TRAIL_PARTS.remove(0);
         }

         GL11.glDisable(3553);
         GL11.glLineWidth(
            1.0E-5F
               + 8.0F
                  * Mth.clamp(
                     1.0F
                        - (
                              getSmoothDistanceToCoord(
                                 mc.player, (float)firePart.getPosVec().x, (float)firePart.getPosVec().y + 1.6F, (float)firePart.getPosVec().z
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
         int totalPoints = firePart.TRAIL_PARTS.size();
         int currentIndex = 0;

         for (FireFlies.TrailPart trail : firePart.TRAIL_PARTS) {
            float alpha = (float)currentIndex / totalPoints * (float)firePart.animation.getOutput();
            int pointColor = ColorUtil.applyOpacity(color, alpha);
            RenderUtil.color(pointColor);
            GL11.glVertex3d(trail.x, trail.y, trail.z);
            currentIndex++;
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
      List<FireFlies.TrailPart> TRAIL_PARTS;
      List<FireFlies.SparkPart> SPARK_PARTS = new ArrayList<>();
      Vec3 prevPos;
      Vec3 pos;
      public SmoothStepAnimation animation = new SmoothStepAnimation(400, 1.0);
      int msChangeSideRate = this.getMsChangeSideRate();
      float moveYawSet = FireFlies.this.getRandom(0.0, 360.0);
      float speed = FireFlies.this.getRandom(0.1, 0.25);
      float yMotion = FireFlies.this.getRandom(-0.075, 0.1);
      float moveYaw = this.moveYawSet;
      float maxAlive;
      long startTime;
      long rateTimer;
      boolean toRemove;

      public FirePart(Vec3 pos, float maxAlive) {
         this.rateTimer = this.startTime = System.currentTimeMillis();
         this.pos = pos;
         this.prevPos = pos;
         this.maxAlive = maxAlive;
         this.TRAIL_PARTS = new ArrayList<>();
      }

      public float getTimePC() {
         return Mth.clamp((float)(System.currentTimeMillis() - this.startTime) / this.maxAlive, 0.0F, 1.0F);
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
         if (System.currentTimeMillis() - this.rateTimer >= this.msChangeSideRate) {
            this.msChangeSideRate = this.getMsChangeSideRate();
            this.rateTimer = System.currentTimeMillis();
            this.moveYawSet = FireFlies.this.getRandom(0.0, 360.0);
         }

         this.moveYaw = MathUtil.lerp(this.moveYaw, this.moveYawSet, 0.065F);
         float motionX = -((float)Math.sin(Math.toRadians(this.moveYaw))) * (this.speed /= 1.005F);
         float motionZ = (float)Math.cos(Math.toRadians(this.moveYaw)) * this.speed;
         this.prevPos = this.pos;
         float scaleBox = 0.1F;
         float delente = !InstanceAccess.mc.level.noCollision(
               null,
               new AABB(
                  this.pos.x - scaleBox / 2.0F,
                  this.pos.y,
                  this.pos.z - scaleBox / 2.0F,
                  this.pos.x + scaleBox / 2.0F,
                  this.pos.y + scaleBox,
                  this.pos.z + scaleBox / 2.0F
               )
            )
            ? 0.3F
            : 1.0F;
         this.pos = this.pos.add(motionX / delente, (this.yMotion /= 1.02F) / delente, motionZ / delente);
         if (this.getTimePC() >= 1.0F || this.animation.timerUtil.hasTimeElapsed((double)FireFlies.this.maxAliveTime.getValue().floatValue())) {
            this.animation.setDirection(Direction.BACKWARDS);
         }

         if (this.animation.finished(Direction.BACKWARDS)) {
            this.setToRemove();
         }

         if (!this.TRAIL_PARTS.isEmpty()) {
            this.TRAIL_PARTS.removeIf(trailPart -> this.animation.finished(Direction.BACKWARDS));
         }

         if (!this.SPARK_PARTS.isEmpty()) {
            this.SPARK_PARTS.removeIf(sparkPart -> this.animation.finished(Direction.BACKWARDS));
         }

         this.TRAIL_PARTS.add(FireFlies.this.new TrailPart(this));

         for (int i = 0; i < 2; i++) {
            this.SPARK_PARTS.add(FireFlies.this.new SparkPart(this));
         }

         this.SPARK_PARTS.forEach(FireFlies.SparkPart::motionSparkProcess);
      }

      public void setToRemove() {
         this.toRemove = true;
      }

      int getMsChangeSideRate() {
         return (int)FireFlies.this.getRandom(300.5, 900.5);
      }

      public boolean isToRemove() {
         return this.toRemove;
      }
   }

   private class SparkPart {
      double posX;
      double posY;
      double posZ;
      double prevPosX;
      double prevPosY;
      double prevPosZ;
      double speed = Math.random() / 30.0;
      double radianYaw = Math.random() * 360.0;
      double radianPitch = -90.0 + Math.random() * 180.0;

      SparkPart(FireFlies.FirePart part) {
         this.posX = part.getPosVec().x;
         this.posY = part.getPosVec().y;
         this.posZ = part.getPosVec().z;
         this.prevPosX = this.posX;
         this.prevPosY = this.posY;
         this.prevPosZ = this.posZ;
      }

      void motionSparkProcess() {
         double radYaw = Math.toRadians(this.radianYaw);
         this.prevPosX = this.posX;
         this.prevPosY = this.posY;
         this.prevPosZ = this.posZ;
         this.posX = this.posX + Math.sin(radYaw) * this.speed;
         this.posY = this.posY + Math.cos(Math.toRadians(this.radianPitch - 90.0)) * this.speed;
         this.posZ = this.posZ + Math.cos(radYaw) * this.speed;
      }

      double getRenderPosX(float partialTicks) {
         return this.prevPosX + (this.posX - this.prevPosX) * partialTicks;
      }

      double getRenderPosY(float partialTicks) {
         return this.prevPosY + (this.posY - this.prevPosY) * partialTicks;
      }

      double getRenderPosZ(float partialTicks) {
         return this.prevPosZ + (this.posZ - this.prevPosZ) * partialTicks;
      }
   }

   private class TrailPart {
      double x;
      double y;
      double z;

      public TrailPart(FireFlies.FirePart part) {
         this.x = part.getPosVec().x;
         this.y = part.getPosVec().y;
         this.z = part.getPosVec().z;
      }
   }
}
