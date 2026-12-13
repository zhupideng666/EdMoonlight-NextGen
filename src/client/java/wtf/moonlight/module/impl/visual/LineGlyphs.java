package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.core.Vec3i;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Tessellator;
import wtf.moonlight.util.render.legacy.DefaultVertexFormats;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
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
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.SmoothStepAnimation;

@ModuleInfo(
   name = "LineGlyphs",
   category = Categor.Visual
)
public class LineGlyphs extends Module {
  /** 1.8 client {@code WorldRenderer.color(int argb)} overload (the legacy buffer only has the 4-component versions). */
   private static Tessellator.WorldRenderer argb(Tessellator.WorldRenderer buffer, int color) {
      return buffer.color(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, color >>> 24 & 0xFF);
   }

  /** 1.8 RenderManager.viewerPosX/Y/Z (= renderPosX/Y/Z): the view entity's partial-tick position. */
   private static Vec3 viewerPos() {
      Entity view = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
      return view.getPosition(MathUtil.partialTicks());
   }

  /** 1.8 client Vec3i.distanceTo(Vec3). */
   private static double distanceTo(Vec3i vec3i, Vec3 vec) {
      double dx = vec3i.getX() - vec.x;
      double dy = vec3i.getY() - vec.y;
      double dz = vec3i.getZ() - vec.z;
      return Math.sqrt(dx * dx + dy * dy + dz * dz);
   }

  /** 1.8 client Vec3.getDistanceAtEyeByVec(self, x, y, z). */
   private static double getDistanceAtEyeByVec(Vec3 vec, Entity self, double x, double y, double z) {
      double d0 = vec.x - x;
      double d1 = vec.y + (self == null ? 0.0F : self.getEyeHeight()) - y;
      double d2 = vec.z - z;
      return (float)Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2);
   }

   public final BoolValue slowSpeed = new BoolValue("Slow Speed", false, this);
   public final SliderValue glyphsCount = new SliderValue("Glyphs Count", 70.0F, 0.0F, 200.0F, 1.0F, this);
   private final Random RAND = new Random(93882L);
   private final List<Vec3> temp3dVecs = new ArrayList<>();
   private static final Tessellator tessellator = Tessellator.getInstance();
   private final List<LineGlyphs.GliphsVecGen> GLIPHS_VEC_GENS = new ArrayList<>();

   private int[] lineMoveSteps() {
      return new int[]{0, 3};
   }

   private int[] lineStepsAmount() {
      return new int[]{7, 12};
   }

   private int[] spawnRanges() {
      return new int[]{6, 24, 0, 12};
   }

   private int maxObjCount() {
      return this.glyphsCount.getValue().intValue();
   }

   private int getR360X() {
      return this.RAND.nextInt(0, 4) * 90;
   }

   private int getR360Y() {
      return this.RAND.nextInt(-2, 2) * 90;
   }

   private int[] getR360XY() {
      return new int[]{this.RAND.nextInt(0, 4) * 90, this.RAND.nextInt(-1, 1) * 90};
   }

   private int[] getA90R(int[] outdated) {
      int a;
      int ao = a = outdated[0];
      int b;
      int bo = b = outdated[1];

      for (int maxAttempt = 150; maxAttempt > 0 && Math.abs(b - bo) != 90; maxAttempt--) {
         b = this.getR360Y();
      }

      for (int var7 = 5; var7 > 0 && (Math.abs(a - ao) != 90 || Math.abs(a - ao) != 270); var7--) {
         a = this.getR360X();
      }

      return new int[]{a, b};
   }

   private Vec3i offsetFromRXYR(Vec3i vec3i, int[] rxy, int r) {
      double yawR = Math.toRadians(rxy[0]);
      double pitchR = Math.toRadians(rxy[1]);
      double r1 = r;
      int ry = (int)(Math.sin(pitchR) * r1);
      if (pitchR != 0.0) {
         r1 = 0.0;
      }

      int rx = (int)(-(Math.sin(yawR) * r1));
      int rz = (int)(Math.cos(yawR) * r1);
      int xi = vec3i.getX() + rx;
      int yi = vec3i.getY() + ry;
      int zi = vec3i.getZ() + rz;
      return new Vec3i(xi, yi, zi);
   }

   private float moveAdvanceFromTicks(int ticksSet, int ticksExpiring, float pTicks) {
      return Math.min(Math.max(1.0F - (ticksExpiring - pTicks) / ticksSet, 0.0F), 1.0F);
   }

   private List<Vec3> getSmoothTickedFromList(List<Vec3i> vec3is, float moveAdvance) {
      this.temp3dVecs.clear();

      for (Vec3i vec3i : vec3is) {
         double x = vec3i.getX();
         double y = vec3i.getY();
         double z = vec3i.getZ();
         if (!vec3is.isEmpty() && vec3i == vec3is.get(vec3is.size() - 1)) {
            Vec3i prevVec3i = vec3is.get(vec3is.size() - 2);
            x = MathUtil.lerp((double)moveAdvance, (double)prevVec3i.getX(), x);
            y = MathUtil.lerp((double)moveAdvance, (double)prevVec3i.getY(), y);
            z = MathUtil.lerp((double)moveAdvance, (double)prevVec3i.getZ(), z);
         }

         this.temp3dVecs.add(new Vec3(x, y, z));
      }

      return this.temp3dVecs;
   }

   private Vec3i randGliphSpawnPos() {
      int[] spawnRanges = this.spawnRanges();
      double dst = this.RAND.nextInt(spawnRanges[0], spawnRanges[1]);
      double fov = mc.options.fov().get();
      double radianYaw = Math.toRadians(this.RAND.nextInt((int)(mc.player.getYRot() - fov * 0.75), (int)(mc.player.getYRot() + fov * 0.75)));
      int randXOff = (int)(-(Math.sin(radianYaw) * dst));
      int randYOff = this.RAND.nextInt(-spawnRanges[2], spawnRanges[3]);
      int randZOff = (int)(Math.cos(radianYaw) * dst);
  // 1.8 RenderManager.viewerPos = interpolated position of the view entity; 1.8 Vec3i(double...) floored
      Vec3 viewerPos = viewerPos();
      return new Vec3i(Mth.floor(viewerPos.x + randXOff), Mth.floor(viewerPos.y + randYOff), Mth.floor(viewerPos.z + randZOff));
   }

   private void addAllGliphs(int countCap) {
      for (int maxAttempt = 8; maxAttempt > 0 && this.GLIPHS_VEC_GENS.size() < countCap; maxAttempt--) {
         int[] lineStepsAmount = this.lineStepsAmount();

         while (this.GLIPHS_VEC_GENS.size() < countCap) {
            Vec3i pos = this.randGliphSpawnPos();
            this.GLIPHS_VEC_GENS.add(new LineGlyphs.GliphsVecGen(pos, this.RAND.nextInt(lineStepsAmount[0], lineStepsAmount[1])));
         }
      }
   }

   private void gliphsRemoveAuto() {
      this.GLIPHS_VEC_GENS.removeIf(LineGlyphs.GliphsVecGen::isToRemove);
   }

   private void gliphsUpdate() {
      if (!this.GLIPHS_VEC_GENS.isEmpty()) {
         this.GLIPHS_VEC_GENS.forEach(LineGlyphs.GliphsVecGen::update);
      }
   }

   private void drawAllGliphs(float pTicks) {
      if (!this.GLIPHS_VEC_GENS.isEmpty()) {
         List<LineGlyphs.GliphsVecGen> filteredGens = this.GLIPHS_VEC_GENS;
         LineGlyphs.GliphVecRenderer.set3DRendering(() -> {
            int colorIndex = 0;

            for (LineGlyphs.GliphsVecGen filteredGen : filteredGens) {
               ++colorIndex;
  // glyphs spawn ahead of the player but stay where they are when the camera turns: skip the ones out of view
               if (!inView(filteredGen)) continue;
               LineGlyphs.GliphVecRenderer.clientColoredBegin(filteredGen, colorIndex, (float)filteredGen.animation.getOutput(), pTicks);
            }
         });
      }
   }

   private static boolean inView(LineGlyphs.GliphsVecGen gen) {
      if (gen.vecGens.isEmpty()) return false;
      int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
      for (Vec3i v : gen.vecGens) {
         x0 = Math.min(x0, v.getX());
         y0 = Math.min(y0, v.getY());
         z0 = Math.min(z0, v.getZ());
         x1 = Math.max(x1, v.getX());
         y1 = Math.max(y1, v.getY());
         z1 = Math.max(z1, v.getZ());
      }
      return wtf.moonlight.util.render.RenderUtil.isBBInFrustum(new net.minecraft.world.phys.AABB(x0 - 0.5, y0 - 0.5, z0 - 0.5, x1 + 0.5, y1 + 0.5, z1 + 0.5));
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.gliphsUpdate();
      this.addAllGliphs(this.maxObjCount());
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      this.gliphsRemoveAuto();
      this.drawAllGliphs(event.partialTicks());
   }

   private class GliphVecRenderer {
      private static int[] colorCache = new int[32];
      private static void set3DRendering(Runnable render) {
         double glX = Draw3D.cameraPos().x;
         double glY = Draw3D.cameraPos().y;
         double glZ = Draw3D.cameraPos().z;
         GlStateManager.pushMatrix();
         GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
         GL11.glEnable(3042);
         GL11.glLineWidth(1.0F);
         GL11.glPointSize(1.0F);
         GL11.glEnable(2832);
         GL11.glDisable(3553);
  // 1.8 entityRenderer.disableLightmap(): the client world pipeline has no lightmap
         GL11.glDisable(2896);
         GL11.glShadeModel(7425);
         GL11.glAlphaFunc(516, 0.003921569F);
         GL11.glDisable(2884);
         GL11.glDepthMask(false);
         GL11.glEnable(2848);
         GL11.glHint(3154, 4354);
         GlStateManager.translate(-glX, -glY, -glZ);
         render.run();
         GlStateManager.translate(glX, glY, glZ);
         GL11.glLineWidth(1.0F);
         GL11.glHint(3154, 4352);
         GL11.glDepthMask(true);
         GL11.glEnable(2884);
         GL11.glAlphaFunc(516, 0.1F);
         GL11.glLineWidth(1.0F);
         GL11.glPointSize(1.0F);
         GL11.glShadeModel(7424);
         GL11.glEnable(3553);
         GlStateManager.resetColor();
         GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
         GlStateManager.popMatrix();
      }

      private static float calcLineWidth(LineGlyphs.GliphsVecGen gliphVecGen) {
  // 1.8 RenderManager.renderPos = interpolated position of the view entity (feet)
         Vec3 cameraPos = viewerPos();
  // the farthest point (was a sorted stream per glyph per frame)
         Vec3i pos = new Vec3i(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
         double farthest = -1.0;
         for (Vec3i v : gliphVecGen.vecGens) {
            double d = distanceTo(v, cameraPos);
            if (d > farthest) {
               farthest = d;
               pos = v;
            }
         }
         double dst = getDistanceAtEyeByVec(cameraPos, InstanceAccess.mc.player, pos.getX(), pos.getY(), pos.getZ());
         return 1.0E-4F + 3.0F * (float)Mth.clamp(1.0 - dst / 20.0, 0.0, 1.0);
      }

      private static void clientColoredBegin(LineGlyphs.GliphsVecGen gliphVecGen, int objIndex, float alphaPC, float pTicks) {
         if (gliphVecGen.vecGens.size() >= 2) {
            float lineWidth = calcLineWidth(gliphVecGen);
            GL11.glLineWidth(lineWidth);
  // positions and colours once for both the line strip and the points
            List<Vec3> points = gliphVecGen.getPosVectors(pTicks);
            Interface ui = Client.INSTANCE.getModuleManager().getModule(Interface.class);
            int alpha = (int)(alphaPC * 255.0F);
            int n = points.size();
            if (colorCache.length < n) colorCache = new int[Math.max(n, colorCache.length * 2)];
            int[] colors = colorCache;
            int colorIndex = objIndex;
            for (int i = 0; i < n; i++) {
               colors[i] = ui.color(colorIndex, alpha);
               colorIndex += 180;
            }

            LineGlyphs.tessellator.getWorldRenderer().begin(3, DefaultVertexFormats.POSITION_COLOR);
            for (int i = 0; i < n; i++) {
               Vec3 vec3d = points.get(i);
               LineGlyphs.tessellator.getWorldRenderer().pos(vec3d.x, vec3d.y, vec3d.z);
               argb(LineGlyphs.tessellator.getWorldRenderer(), colors[i]).endVertex();
            }

            LineGlyphs.tessellator.draw();
            GL11.glPointSize(lineWidth * 3.0F);
            LineGlyphs.tessellator.getWorldRenderer().begin(0, DefaultVertexFormats.POSITION_COLOR);
            for (int i = 0; i < n; i++) {
               Vec3 vec3d = points.get(i);
               LineGlyphs.tessellator.getWorldRenderer().pos(vec3d.x, vec3d.y, vec3d.z);
               argb(LineGlyphs.tessellator.getWorldRenderer(), colors[i]).endVertex();
            }

            LineGlyphs.tessellator.draw();
         }
      }
   }

   private class GliphsVecGen {
      private final List<Vec3i> vecGens = new ArrayList<>();
      private int currentStepTicks;
      private int lastStepSet;
      private int stepsAmount;
      private int[] lastYawPitch;
      private final SmoothStepAnimation animation = new SmoothStepAnimation(400, 1.0);

      public GliphsVecGen(Vec3i spawnPos, int maxStepsAmount) {
         this.vecGens.add(spawnPos);
         this.lastYawPitch = LineGlyphs.this.getR360XY();
         this.stepsAmount = maxStepsAmount;
         this.animation.setDirection(Direction.FORWARDS);
      }

      private void update() {
         if (this.stepsAmount == 0) {
            this.animation.setDirection(Direction.BACKWARDS);
         }

         if (this.currentStepTicks > 0) {
            this.currentStepTicks = this.currentStepTicks - (LineGlyphs.this.slowSpeed.get() ? 1 : 2);
            if (this.currentStepTicks < 0) {
               this.currentStepTicks = 0;
            }
         } else {
            this.lastYawPitch = LineGlyphs.this.getA90R(this.lastYawPitch);
            this.lastStepSet = this.currentStepTicks = LineGlyphs.this.RAND.nextInt(LineGlyphs.this.lineMoveSteps()[0], LineGlyphs.this.lineMoveSteps()[1]);
            this.vecGens.add(LineGlyphs.this.offsetFromRXYR(this.vecGens.get(this.vecGens.size() - 1), this.lastYawPitch, this.currentStepTicks));
            this.stepsAmount--;
         }
      }

      public List<Vec3> getPosVectors(float pTicks) {
         return LineGlyphs.this.getSmoothTickedFromList(this.vecGens, LineGlyphs.this.moveAdvanceFromTicks(this.lastStepSet, this.currentStepTicks, pTicks));
      }

      public boolean isToRemove() {
         return this.animation.finished(Direction.BACKWARDS) && this.animation.getOutput() == 0.0;
      }
   }
}
