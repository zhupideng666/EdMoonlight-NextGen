package wtf.moonlight.module.impl.visual;
import wtf.moonlight.Client;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import com.cubk.EventTarget;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;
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
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.SmoothStepAnimation;

@ModuleInfo(
   name = "DashTrail",
   category = Categor.Visual
)
public class DashTrail extends Module {
   /** 1.8 RenderManager.playerViewX: the pitch, not mirrored in front view (the 1.21 camera negates it there). */
   static float playerViewX() {
      float pitch = mc.gameRenderer.getMainCamera().xRot();
      return mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT ? -pitch : pitch;
   }

   /** 1.8 client {@code WorldRenderer.color(int argb)} overload (the legacy buffer only has the 4-component versions). */
   private static Tessellator.WorldRenderer argb(Tessellator.WorldRenderer buffer, int color) {
      return buffer.color(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, color >>> 24 & 0xFF);
   }

   private final BoolValue dashSegments = new BoolValue("Dash Segments", false, this);
   private final BoolValue dashDots = new BoolValue("Dash Dots", true, this);
   private final SliderValue animTime = new SliderValue("Anim Time", 20.0F, 100.0F, 500.0F, 20.0F, this);
   private final SliderValue time = new SliderValue("Time", 400.0F, 100.0F, 2000.0F, 100.0F, this);
   private static final String format = ".png";
   private final Identifier DASH_CUBIC_BLOOM_TEX = Client.id("texture/dashtrail/dashbloomsample.png");
   private final List<DashTrail.ResourceLocationWithSizes> DASH_CUBIC_TEXTURES = new ArrayList<>();
   private final List<List<DashTrail.ResourceLocationWithSizes>> DASH_CUBIC_ANIMATED_TEXTURES = new ArrayList<>();
   private final Random RANDOM = new Random();
   private final List<DashTrail.DashCubic> DASH_CUBICS = new ArrayList<>();
   private final Tessellator tessellator = Tessellator.getInstance();
   private final WorldRenderer buffer = this.tessellator.getWorldRenderer();

   private void addAll_DASH_CUBIC_TEXTURES() {
      int dashTexturesCount = 21;
      int ct = 0;

      while (ct < dashTexturesCount) {
         this.DASH_CUBIC_TEXTURES
            .add(new DashTrail.ResourceLocationWithSizes(Client.id("texture/dashtrail/dashcubics/dashcubic" + ++ct + ".png")));
      }
   }

   private void addAll_DASH_CUBIC_ANIMATED_TEXTURES() {
      int[] dashGroupsNumber = new int[]{11, 23, 32, 16, 32};
      int packageNumber = 0;
      int[] var3 = dashGroupsNumber;
      int var4 = dashGroupsNumber.length;

      for (int var5 = 0; var5 < var4; var5++) {
         Integer dashFragsNumber = var3[var5];
         packageNumber++;
         ArrayList<DashTrail.ResourceLocationWithSizes> animatedTexuresList = new ArrayList<>();
         int fragNumber = 0;

         while (fragNumber < dashFragsNumber) {
            animatedTexuresList.add(
               new DashTrail.ResourceLocationWithSizes(
                  Client.id("texture/dashtrail/dashcubics/group_dashs/group" + packageNumber + "/dashcubic" + ++fragNumber + ".png")
               )
            );
         }

         if (!animatedTexuresList.isEmpty()) {
            this.DASH_CUBIC_ANIMATED_TEXTURES.add(animatedTexuresList);
         }
      }
   }

   public DashTrail() {
      this.addAll_DASH_CUBIC_TEXTURES();
      this.addAll_DASH_CUBIC_ANIMATED_TEXTURES();
      this.RANDOM.setSeed(1234567891L);
   }

   private int getColorDashCubic(DashTrail.DashCubic dashCubic, int alpha) {
      return this.getModule(Interface.class).color(0, (int)(dashCubic.animation.getOutput() * alpha));
   }

   private int[] getTextureResolution(Identifier location) {
      try {
         int[] var4;
         try (InputStream stream = mc.getResourceManager().getResource(location).orElseThrow().open()) {
            BufferedImage image = ImageIO.read(stream);
            var4 = new int[]{image.getWidth(), image.getHeight()};
         }

         return var4;
      } catch (Exception var7) {
         var7.printStackTrace();
         return new int[]{0, 0};
      }
   }

   private int randomTextureNumber() {
      return this.RANDOM.nextInt(this.DASH_CUBIC_TEXTURES.size());
   }

   private int randomAnimatedTexturesGroupNumber() {
      return this.RANDOM.nextInt(this.DASH_CUBIC_ANIMATED_TEXTURES.size());
   }

   private DashTrail.ResourceLocationWithSizes getDashCubicTextureRandom(int random) {
      return this.DASH_CUBIC_TEXTURES.get(random);
   }

   private List<DashTrail.ResourceLocationWithSizes> getDashCubicAnimatedTextureGroupRandom(int random) {
      return this.DASH_CUBIC_ANIMATED_TEXTURES.get(random);
   }

   private boolean hasChancedAnimatedTexutreSet() {
      return this.RANDOM.nextInt(100) > 40;
   }

   private void setDashElementsRender(Runnable render, boolean texture2d, boolean bloom) {
      GlStateManager.pushMatrix();
      GlStateManager.tryBlendFuncSeparate(770, bloom ? '耄' : 771, 1, 0);
      GL11.glEnable(3042);
      GL11.glLineWidth(1.0F);
      if (!texture2d) {
         GL11.glDisable(3553);
      } else {
         GL11.glEnable(3553);
      }

      GlStateManager.disableLight(0);
      GlStateManager.disableLight(1);
      GlStateManager.disableColorMaterial();
      GL11.glDisable(2896);
      GL11.glShadeModel(7425);
      GL11.glDisable(3008);
      GL11.glDisable(2884);
      GL11.glDepthMask(false);
      GL11.glTexParameteri(3553, 10241, 9729);

      try {
         render.run();
      } catch (Throwable ignored) {
         // 1.8 buffer.reset(): the legacy buffer is cleared by the next begin()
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

   private List<DashTrail.DashCubic> DASH_CUBICS_FILTERED() {
      return this.DASH_CUBICS;
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.DASH_CUBICS.removeIf(dashCubic -> dashCubic.animation.finished(Direction.BACKWARDS));
      int next = 0;
      int max = this.DASH_CUBICS.size();

      for (DashTrail.DashCubic dashCubic2 : this.DASH_CUBICS) {
         next++;
         dashCubic2.motionCubicProcess(next < max ? this.DASH_CUBICS.get(next) : null);
      }
   }

   private int getRandomTimeAnimationPerTime() {
      return this.time.getValue().intValue();
   }

   public void onEntityMove(LivingEntity baseIn, Vec3 prev) {
      Vec3 pos = baseIn.position();
      double dx = pos.x - prev.x;
      double dy = pos.y - prev.y;
      double dz = pos.z - prev.z;
      double entitySpeed = Math.sqrt(dx * dx + dy * dy + dz * dz);
      double entitySpeedXZ = Math.sqrt(dx * dx + dz * dz);
      if (!(entitySpeedXZ < 0.04F)) {
         boolean animated = true;
         boolean[] dashDops = this.getDashPops();
         int countMax = (int)Mth.clamp((int)(entitySpeed / 0.045), 1.0F, 16.0F);

         for (int count = 0; count < countMax; count++) {
            this.DASH_CUBICS
               .add(
                  new DashTrail.DashCubic(
                     new DashTrail.DashBase(baseIn, 0.04F, new DashTrail.DashTexture(animated), (float)count / countMax, this.getRandomTimeAnimationPerTime()),
                     dashDops[0] || dashDops[1]
                  )
               );
         }
      }
   }

   boolean[] getDashPops() {
      return new boolean[]{this.dashSegments.get(), this.dashDots.get()};
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      float partialTicks = event.partialTicks();
      Matrix4f view = new Matrix4f().rotation(event.camera().rotation().conjugate(new Quaternionf()));
      Frustum frustum = new Frustum(event.projection(), view);
      frustum.prepare(event.camera().position().x, event.camera().position().y, event.camera().position().z);
      boolean[] dashDops = this.getDashPops();
      List<DashTrail.DashCubic> FILTERED_LEVEL2_CUBICS = this.DASH_CUBICS_FILTERED()
         .stream()
         .filter(
            dashCubic -> frustum.isVisible(
               new AABB(
                  dashCubic.getRenderPosX(partialTicks), dashCubic.getRenderPosY(partialTicks), dashCubic.getRenderPosZ(partialTicks),
                  dashCubic.getRenderPosX(partialTicks), dashCubic.getRenderPosY(partialTicks), dashCubic.getRenderPosZ(partialTicks)
               ).inflate(0.2 * dashCubic.animation.getOutput())
            )
         )
         .toList();
      if (dashDops[0] || dashDops[1]) {
         GlStateManager.translate(-Draw3D.cameraPos().x, -Draw3D.cameraPos().y, -Draw3D.cameraPos().z);
         if (dashDops[1]) {
            this.setDashElementsRender(
               () -> {
                  GL11.glEnable(2832);
                  GL11.glPointSize(2.0F);
                  GL11.glBegin(0);
                  FILTERED_LEVEL2_CUBICS.forEach(
                     dashCubic -> {
                        double[] renderDashPos = new double[]{
                           dashCubic.getRenderPosX(partialTicks), dashCubic.getRenderPosY(partialTicks), dashCubic.getRenderPosZ(partialTicks)
                        };
                        dashCubic.DASH_SPARKS_LIST
                           .forEach(
                              spark -> {
                                 double[] renderSparkPos = new double[]{
                                    spark.getRenderPosX(partialTicks), spark.getRenderPosY(partialTicks), spark.getRenderPosZ(partialTicks)
                                 };
                                 int c = ColorUtil.interpolateColor(this.getColorDashCubic(dashCubic, 255), -1, (float)dashCubic.animation.getOutput());
                                 RenderUtil.color(c);
                                 GL11.glVertex3d(
                                    renderSparkPos[0] + renderDashPos[0], renderSparkPos[1] + renderDashPos[1], renderSparkPos[2] + renderDashPos[2]
                                 );
                                 GL11.glVertex3d(
                                    -renderSparkPos[0] + renderDashPos[0], -renderSparkPos[1] + renderDashPos[1], -renderSparkPos[2] + renderDashPos[2]
                                 );
                              }
                           );
                     }
                  );
                  GL11.glEnd();
               },
               false,
               false
            );
         }

         if (dashDops[0]) {
            this.setDashElementsRender(
               () -> FILTERED_LEVEL2_CUBICS.forEach(
                  dashCubic -> {
                     double[] renderDashPos = new double[]{
                        dashCubic.getRenderPosX(partialTicks), dashCubic.getRenderPosY(partialTicks), dashCubic.getRenderPosZ(partialTicks)
                     };
                     GL11.glBegin(7);
                     dashCubic.DASH_SPARKS_LIST
                        .forEach(
                           spark -> {
                              double[] renderSparkPos = new double[]{
                                 spark.getRenderPosX(partialTicks), spark.getRenderPosY(partialTicks), spark.getRenderPosZ(partialTicks)
                              };
                              int c = ColorUtil.interpolateColor(this.getColorDashCubic(dashCubic, 255), -1, (float)(1.0 - dashCubic.animation.getOutput()));
                              RenderUtil.color(c);
                              GL11.glVertex3d(renderSparkPos[0] + renderDashPos[0], renderSparkPos[1] + renderDashPos[1], renderSparkPos[2] + renderDashPos[2]);
                              GL11.glVertex3d(
                                 -renderSparkPos[0] + renderDashPos[0], -renderSparkPos[1] + renderDashPos[1], -renderSparkPos[2] + renderDashPos[2]
                              );
                           }
                        );
                     GL11.glEnd();
                  }
               ),
               false,
               true
            );
         }

         GlStateManager.translate(Draw3D.cameraPos().x, Draw3D.cameraPos().y, Draw3D.cameraPos().z);
      }

      if (!FILTERED_LEVEL2_CUBICS.isEmpty()) {
         this.setDashElementsRender(() -> {
            GlStateManager.translate(-Draw3D.cameraPos().x, -Draw3D.cameraPos().y, -Draw3D.cameraPos().z);
            FILTERED_LEVEL2_CUBICS.forEach(dashCubic -> dashCubic.drawDash(partialTicks, false));
            this.bindResource(this.DASH_CUBIC_BLOOM_TEX);
            FILTERED_LEVEL2_CUBICS.forEach(dashCubic -> dashCubic.drawDash(partialTicks, true));
         }, true, true);
      }
   }

   private void bindResource(Identifier toBind) {
      RenderUtil.bindTexture(toBind);
   }

   private void drawBindedTexture(float x, float y, float x2, float y2, int c, int c2, int c3, int c4) {
      // EdMoonlight-TODO: the legacy GL world path draws quads untextured with the first vertex colour (Draw3D has no textured pipeline), so the dash / bloom textures are lost
      this.buffer.begin(9, DefaultVertexFormats.POSITION_TEX_COLOR);
      argb(this.buffer.pos(x, y, 0.0).tex(0.0, 0.0), c).endVertex();
      argb(this.buffer.pos(x, y2, 0.0).tex(0.0, 1.0), c2).endVertex();
      argb(this.buffer.pos(x2, y2, 0.0).tex(1.0, 1.0), c3).endVertex();
      argb(this.buffer.pos(x2, y, 0.0).tex(1.0, 0.0), c4).endVertex();
      this.tessellator.draw();
   }

   private void drawBindedTexture(float x, float y, float x2, float y2, int c) {
      this.drawBindedTexture(x, y, x2, y2, c, c, c, c);
   }

   private void set3dDashPos(double[] renderPos, Runnable renderPart, float[] rotateImageValues) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(renderPos[0], renderPos[1], renderPos[2]);
      GlStateManager.rotate((float)(-rotateImageValues[0]), 0.0F, 1.0F, 0.0F);
      GlStateManager.rotate((float)(rotateImageValues[1]), mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT ? -1.0F : 1.0F, 0.0F, 0.0F);
      GlStateManager.scale(-0.1F, -0.1F, 0.1F);
      renderPart.run();
      GlStateManager.popMatrix();
   }

   void addDashSparks(DashTrail.DashCubic cubic) {
      cubic.DASH_SPARKS_LIST.add(new DashTrail.DashSpark());
   }

   void dashSparksRemoveAuto(DashTrail.DashCubic cubic) {
      if (!cubic.DASH_SPARKS_LIST.isEmpty()) {
         if (cubic.addDops) {
            cubic.DASH_SPARKS_LIST.removeIf(dashSpark -> cubic.animation.finished(Direction.BACKWARDS));
         } else {
            cubic.DASH_SPARKS_LIST.clear();
         }
      }
   }

   private class DashBase {
      private LivingEntity entity;
      private double motionX;
      private double motionY;
      private double motionZ;
      private double posX;
      private double posY;
      private double posZ;
      private double prevPosX;
      private double prevPosY;
      private double prevPosZ;
      private DashTrail.DashTexture dashTexture;

      private double eMotionX() {
         return -(this.entity.xo - this.entity.getX());
      }

      private double eMotionY() {
         return -(this.entity.yo - this.entity.getY());
      }

      private double eMotionZ() {
         return -(this.entity.zo - this.entity.getZ());
      }

      private DashBase(LivingEntity entity, float speedDash, DashTrail.DashTexture dashTexture, float offsetTickPC, int rmTime) {
         if (entity != null) {
            this.entity = entity;
            this.motionX = this.eMotionX();
            this.motionY = this.eMotionY();
            this.motionZ = this.eMotionZ();
            this.posX = entity.xOld - this.motionX * offsetTickPC + (-0.0875F + 0.175F * Math.random());
            this.posY = entity.yOld - this.motionY * offsetTickPC + (entity.getBbHeight() / 1.0 / 3.0 + entity.getBbHeight() / 1.0 / 4.0 * Math.random() * 0.7F);
            this.posZ = entity.zOld - this.motionZ * offsetTickPC + (-0.0875F + 0.175F * Math.random());
            this.prevPosX = this.posX;
            this.prevPosY = this.posY;
            this.prevPosZ = this.posZ;
            this.motionX = this.motionX * (speedDash);
            this.motionY = this.motionY * (speedDash);
            this.motionZ = this.motionZ * (speedDash);
            this.dashTexture = dashTexture;
         }
      }

      private int getMotionYaw() {
         int motionYaw = (int)Math.toDegrees(Math.atan2(this.motionZ, this.motionX) - 90.0);
         return motionYaw < 0 ? motionYaw + 360 : motionYaw;
      }
   }

   private class DashCubic {
      public SmoothStepAnimation animation = new SmoothStepAnimation(DashTrail.this.animTime.getValue().intValue(), 1.0);
      private final DashTrail.DashBase base;
      private final float[] rotate = new float[]{0.0F, 0.0F};
      List<DashTrail.DashSpark> DASH_SPARKS_LIST = new ArrayList<>();
      private final boolean addDops;

      private DashCubic(DashTrail.DashBase base, boolean addDops) {
         this.base = base;
         this.addDops = addDops;
         if (Math.sqrt(base.motionX * base.motionX + base.motionZ * base.motionZ) < 5.0E-4) {
            this.rotate[0] = (float)(360.0 * Math.random());
            this.rotate[1] = DashTrail.playerViewX();
         } else {
            float motionYaw = base.getMotionYaw();
            this.rotate[0] = motionYaw - 45.0F - 15.0F - (base.entity.yRotO - base.entity.getYRot()) * 3.0F;
            float yawDiff = RotationUtil.getAngleDifference(motionYaw + 26.3F, base.entity.getYRot());
            this.rotate[1] = !(yawDiff < 10.0F) && !(yawDiff > 160.0F) ? DashTrail.playerViewX() : -90.0F;
         }
      }

      private double getRenderPosX(float pTicks) {
         return this.base.prevPosX + (this.base.posX - this.base.prevPosX) * pTicks;
      }

      private double getRenderPosY(float pTicks) {
         return this.base.prevPosY + (this.base.posY - this.base.prevPosY) * pTicks;
      }

      private double getRenderPosZ(float pTicks) {
         return this.base.prevPosZ + (this.base.posZ - this.base.prevPosZ) * pTicks;
      }

      private void motionCubicProcess(DashTrail.DashCubic nextCubic) {
         if (nextCubic != null && nextCubic.base.entity.getId() != this.base.entity.getId()) {
            nextCubic = null;
         }

         this.base.prevPosX = this.base.posX;
         this.base.prevPosY = this.base.posY;
         this.base.prevPosZ = this.base.posZ;
         this.base.motionX = (nextCubic != null ? nextCubic.base.motionX : this.base.motionX) / 1.05F;
         this.base.posX = this.base.posX + 5.0 * this.base.motionX;
         this.base.motionY = (nextCubic != null ? nextCubic.base.motionY : this.base.motionY) / 1.05F;
         this.base.posY = this.base.posY + 5.0 * this.base.motionY / (this.base.motionY < 0.0 ? 1.0 : 3.5);
         this.base.motionZ = (nextCubic != null ? nextCubic.base.motionZ : this.base.motionZ) / 1.05F;
         this.base.posZ = this.base.posZ + 5.0 * this.base.motionZ;
         if (this.addDops) {
            if (DashTrail.this.RANDOM.nextInt(12) > 5) {
               for (int i = 0; i < (DashTrail.this.getDashPops()[0] ? 1 : 3); i++) {
                  DashTrail.this.addDashSparks(this);
               }
            }

            this.DASH_SPARKS_LIST.forEach(DashTrail.DashSpark::motionSparkProcess);
         }

         DashTrail.this.dashSparksRemoveAuto(this);
         if (this.animation.timerUtil.hasTimeElapsed((long)DashTrail.this.getRandomTimeAnimationPerTime())) {
            this.animation.setDirection(Direction.BACKWARDS);
         }
      }

      private void drawDash(float partialTicks, boolean isBloomRenderer) {
         DashTrail.ResourceLocationWithSizes texureSized = this.base.dashTexture.getResourceWithSizes();
         if (texureSized != null) {
            float scale = (float)(0.02F * this.animation.getOutput());
            float extX = texureSized.getResolution()[0] * scale;
            float extY = texureSized.getResolution()[1] * scale;
            double[] renderPos = new double[]{this.getRenderPosX(partialTicks), this.getRenderPosY(partialTicks), this.getRenderPosZ(partialTicks)};
            if (isBloomRenderer) {
               DashTrail.this.set3dDashPos(renderPos, () -> {
                  float extXY = (float)Math.sqrt(extX * extX + extY * extY);
                  DashTrail.this.drawBindedTexture(-extXY * 2.0F, -extXY * 2.0F, extXY * 2.0F, extXY * 2.0F, DashTrail.this.getColorDashCubic(this, 64));
               }, new float[]{Module.mc.gameRenderer.getMainCamera().yRot(), DashTrail.playerViewX()});
            } else {
               DashTrail.this.set3dDashPos(
                  renderPos,
                  () -> {
                     DashTrail.this.bindResource(texureSized.getResource());
                     DashTrail.this.drawBindedTexture(
                        -extX / 2.0F, -extY / 2.0F, extX / 2.0F, extY / 2.0F, ColorUtil.darker(DashTrail.this.getColorDashCubic(this, 64), 1.0F)
                     );
                  },
                  this.rotate
               );
            }
         }
      }
   }

   private static class DashSpark {
      double posX;
      double posY;
      double posZ;
      double prevPosX;
      double prevPosY;
      double prevPosZ;
      double speed = Math.random() / 50.0;
      double radianYaw = Math.random() * 360.0;
      double radianPitch = -90.0 + Math.random() * 180.0;

      DashSpark() {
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

   private class DashTexture {
      private final List<DashTrail.ResourceLocationWithSizes> TEXTURES;
      private final boolean animated;
      private long timeAfterSpawn;
      private long animationPerTime;

      private boolean isAnimated() {
         return this.animated;
      }

      private DashTexture(boolean animated) {
         this.animated = animated && DashTrail.this.hasChancedAnimatedTexutreSet();
         if (this.animated) {
            this.timeAfterSpawn = System.currentTimeMillis();
            this.TEXTURES = DashTrail.this.getDashCubicAnimatedTextureGroupRandom(DashTrail.this.randomAnimatedTexturesGroupNumber());
            this.animationPerTime = DashTrail.this.getRandomTimeAnimationPerTime();
         } else {
            this.TEXTURES = new ArrayList<>();
            this.TEXTURES.add(DashTrail.this.getDashCubicTextureRandom(DashTrail.this.randomTextureNumber()));
         }
      }

      private DashTrail.ResourceLocationWithSizes getResourceWithSizes() {
         DashTrail.ResourceLocationWithSizes fragTexure;
         float fragCount;
         return this.isAnimated()
               && (fragCount = this.TEXTURES.size()) > 0.0F
               && (
                     fragTexure = this.TEXTURES
                        .get(
                           (int)Mth.clamp(
                              (int)(System.currentTimeMillis() - this.timeAfterSpawn) % (int)this.animationPerTime / (float)this.animationPerTime * fragCount,
                              0.0F,
                              fragCount
                           )
                        )
                  )
                  != null
            ? fragTexure
            : this.TEXTURES.get(0);
      }
   }

   private class ResourceLocationWithSizes {
      private final Identifier source;
      private final int[] resolution;

      private ResourceLocationWithSizes(Identifier source) {
         this.source = source;
         this.resolution = DashTrail.this.getTextureResolution(source);
      }

      private Identifier getResource() {
         return this.source;
      }

      private int[] getResolution() {
         return this.resolution;
      }
   }
}
