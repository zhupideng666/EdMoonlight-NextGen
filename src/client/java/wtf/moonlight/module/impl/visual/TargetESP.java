package wtf.moonlight.module.impl.visual;
import wtf.moonlight.Client;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import wtf.moonlight.util.render.engine.Projection;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.Objects;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;

@ModuleInfo(
   name = "TargetESP",
   category = Categor.Visual
)
public class TargetESP extends Module {
   private final ListValue mode = new ListValue("Mark Mode", new String[]{"Points", "Ghost", "Image", "Exhi", "Circle", "Box (Remix)", "Circle (Remix)", "Fire Fly (Remix)", "Nurik Zapen (Remix)"}, "Points", this);
   // Remix (NTE) TargetMarker settings
   private final ListValue remixColor = new ListValue("Remix Color Mode", new String[]{"Sync", "Rainbow", "White"}, "Sync", this, () -> this.mode.is("Nurik Zapen (Remix)"));
   private final SliderValue remixLength = new SliderValue("Remix Length", 14.0F, 1.0F, 40.0F, 1.0F, this, () -> this.mode.is("Fire Fly (Remix)"));
   private final SliderValue remixFactor = new SliderValue("Remix Factor", 8.0F, 1.0F, 20.0F, 1.0F, this, () -> this.mode.is("Fire Fly (Remix)"));
   private final SliderValue remixShaking = new SliderValue("Remix Shaking", 1.8F, 1.5F, 10.0F, 0.1F, this, () -> this.mode.is("Fire Fly (Remix)"));
   private final SliderValue remixAmplitude = new SliderValue("Remix Amplitude", 3.0F, 0.1F, 8.0F, 0.1F, this, () -> this.mode.is("Fire Fly (Remix)"));
   private final ListValue imageMode = new ListValue(
      "Image Mode", new String[]{"Rectangle", "QuadStapple", "TriangleStapple", "TriangleStipple"}, "Rectangle", this, () -> this.mode.is("Image")
   );
   private final SliderValue circleSpeed = new SliderValue("Circle Speed", 2.0F, 1.0F, 5.0F, 0.1F, this, () -> this.mode.is("Circle"));
   private final BoolValue onlyPlayer = new BoolValue("Only Player", true, this);
   private LivingEntity target;
   private final TimerUtil timerUtil = new TimerUtil();
   private final long lastTime = System.currentTimeMillis();
   private final Animation alphaAnim = new DecelerateAnimation(400, 1.0);
   private final Identifier glowCircle = Client.id("texture/targetesp/glow_circle.png");
   private final Identifier rectangle = Client.id("texture/targetesp/rectangle.png");
   private final Identifier quadstapple = Client.id("texture/targetesp/quadstapple.png");
   private final Identifier trianglestapple = Client.id("texture/targetesp/trianglestapple.png");
   private final Identifier trianglestipple = Client.id("texture/targetesp/trianglestipple.png");
   public double prevCircleStep;
   public double circleStep;

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (event.getTargetEntity() != null && (this.onlyPlayer.get() && event.getTargetEntity() instanceof Player || !this.onlyPlayer.get())) {
         this.target = (LivingEntity)event.getTargetEntity();
         this.alphaAnim.setDirection(Direction.FORWARDS);
         this.timerUtil.reset();
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.timerUtil.hasTimeElapsed(100L)) {
         this.alphaAnim.setDirection(Direction.BACKWARDS);
         if (this.alphaAnim.isDone()) {
            this.target = null;
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      RemixTargetMarker.tick3D(this.mode.getValue());
      if (this.target != null) {
         if (this.mode.is("Points")) {
            this.points();
         }

         if (this.mode.is("Exhi")) {
            int color = this.target.hurtTime > 3
               ? new Color(200, 255, 100, 75).getRGB()
               : (this.target.hurtTime < 3 ? new Color(235, 40, 40, 75).getRGB() : new Color(255, 255, 255, 75).getRGB());
            GlStateManager.pushMatrix();

            try {
               GL11.glShadeModel(7425);
               GL11.glHint(3154, 4354);
               // 1.8 setupCameraTransform(pt, 2) 不需要：Render3DEvent 已是世界空间
               double x = this.target.xo + (this.target.getX() - this.target.xo) * event.partialTicks() - Draw3D.cameraPos().x;
               double y = this.target.yo + (this.target.getY() - this.target.yo) * event.partialTicks() - Draw3D.cameraPos().y;
               double z = this.target.zo + (this.target.getZ() - this.target.zo) * event.partialTicks() - Draw3D.cameraPos().z;
               double xMoved = this.target.getX() - this.target.xo;
               double yMoved = this.target.getY() - this.target.yo;
               double zMoved = this.target.getZ() - this.target.zo;
               double motionX = 0.0;
               double motionY = 0.0;
               double motionZ = 0.0;
               // Draw3D 使用绝对世界坐标：1.8 的 translate 偏移直接加到盒子上
               double offX = Draw3D.cameraPos().x + x + (xMoved + motionX + (mc.player.getDeltaMovement().x + 0.005));
               double offY = Draw3D.cameraPos().y + y + (yMoved + motionY + (mc.player.getDeltaMovement().y - 0.002));
               double offZ = Draw3D.cameraPos().z + z + (zMoved + motionZ + (mc.player.getDeltaMovement().z + 0.005));
               AABB axisAlignedBB = this.target.getBoundingBox();
               RenderUtil.drawAxisAlignedBB(
                  new AABB(
                     axisAlignedBB.minX - 0.1 - this.target.getX(),
                     axisAlignedBB.minY - 0.1 - this.target.getY(),
                     axisAlignedBB.minZ - 0.1 - this.target.getZ(),
                     axisAlignedBB.maxX + 0.1 - this.target.getX(),
                     axisAlignedBB.maxY + 0.2 - this.target.getY(),
                     axisAlignedBB.maxZ + 0.1 - this.target.getZ()
                  ).move(offX, offY, offZ),
                  true,
                  color
               );
            } finally {
               GlStateManager.popMatrix();
            }
         }

         if (this.mode.is("Ghost")) {
            GlStateManager.pushMatrix();

            try {
               GlStateManager.disableLighting();
               GlStateManager.depthMask(false);
               GlStateManager.enableBlend();
               GlStateManager.shadeModel(7425);
               GlStateManager.disableCull();
               GlStateManager.disableAlpha();
               GlStateManager.tryBlendFuncSeparate(770, 1, 0, 1);
            double radius = 0.67;
            float speed = 45.0F;
            float size = 0.4F;
            double distance = 19.0;
            int lenght = 20;
            Vec3 interpolated = MathUtil.interpolate(
               new Vec3(this.target.xOld, this.target.yOld, this.target.zOld), this.target.position(), event.partialTicks()
            );
            interpolated = interpolated.add(0.0, 0.75, 0.0);
            setupOrientationMatrix(interpolated.x, interpolated.y + 0.5, interpolated.z);
            float[] idk = new float[]{mc.gameRenderer.mainCamera().yRot(), mc.gameRenderer.mainCamera().xRot()};
            GlStateManager.rotate(-idk[0], 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(idk[1], 1.0F, 0.0F, 0.0F);

            for (int i = 0; i < lenght; i++) {
               double angle = 0.15F * (System.currentTimeMillis() - this.lastTime - i * distance) / speed;
               double s = Math.sin(angle) * radius;
               double c = Math.cos(angle) * radius;
               GlStateManager.translate(s, c, -c);
               GlStateManager.translate(-size / 2.0F, -size / 2.0F, 0.0F);
               GlStateManager.translate(size / 2.0F, size / 2.0F, 0.0F);
               int color = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(0)), (float)this.alphaAnim.getOutput()).getRGB();
               this.drawGlowSprite(0.0F, 0.0F, -size, -size, 0.0F, color);
               GlStateManager.translate(-size / 2.0F, -size / 2.0F, 0.0F);
               GlStateManager.translate(size / 2.0F, size / 2.0F, 0.0F);
               GlStateManager.translate(-s, -c, c);
            }

            for (int i = 0; i < lenght; i++) {
               double angle = 0.15F * (System.currentTimeMillis() - this.lastTime - i * distance) / speed;
               double s = Math.sin(angle) * radius;
               double c = Math.cos(angle) * radius;
               GlStateManager.translate(-s, s, -c);
               GlStateManager.translate(-size / 2.0F, -size / 2.0F, 0.0F);
               GlStateManager.translate(size / 2.0F, size / 2.0F, 0.0F);
               int color = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(0)), (float)this.alphaAnim.getOutput()).getRGB();
               this.drawGlowSprite(0.0F, 0.0F, -size, -size, 0.0F, color);
               GlStateManager.translate(-size / 2.0F, -size / 2.0F, 0.0F);
               GlStateManager.translate(size / 2.0F, size / 2.0F, 0.0F);
               GlStateManager.translate(s, -s, c);
            }

            for (int i = 0; i < lenght; i++) {
               double angle = 0.15F * (System.currentTimeMillis() - this.lastTime - i * distance) / speed;
               double s = Math.sin(angle) * radius;
               double c = Math.cos(angle) * radius;
               GlStateManager.translate(-s, -s, c);
               GlStateManager.translate(-size / 2.0F, -size / 2.0F, 0.0F);
               GlStateManager.translate(size / 2.0F, size / 2.0F, 0.0F);
               int color = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(0)), (float)this.alphaAnim.getOutput()).getRGB();
               this.drawGlowSprite(0.0F, 0.0F, -size, -size, 0.0F, color);
               GlStateManager.translate(-size / 2.0F, -size / 2.0F, 0.0F);
               GlStateManager.translate(size / 2.0F, size / 2.0F, 0.0F);
               GlStateManager.translate(s, s, -c);
            }

            } finally {
               GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
               GlStateManager.disableBlend();
               GlStateManager.enableCull();
               GlStateManager.enableAlpha();
               GlStateManager.depthMask(true);
               GlStateManager.popMatrix();
            }
         }

         if (this.mode.is("Circle")) {
            this.prevCircleStep = this.circleStep;
            this.circleStep = this.circleStep + this.circleSpeed.getValue().floatValue() * RenderUtil.deltaTime();
            float eyeHeight = this.target.getEyeHeight();
            if (this.target.isShiftKeyDown()) {
               eyeHeight -= 0.2F;
            }

            double cs = this.prevCircleStep + (this.circleStep - this.prevCircleStep) * mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
            double prevSinAnim = Math.abs(1.0 + Math.sin(cs - 0.5)) / 2.0;
            double sinAnim = Math.abs(1.0 + Math.sin(cs)) / 2.0;
            double x = this.target.xOld
               + (this.target.getX() - this.target.xOld) * mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)
               - Draw3D.cameraPos().x;
            double y = this.target.yOld
               + (this.target.getY() - this.target.yOld) * mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)
               - Draw3D.cameraPos().y
               + prevSinAnim * eyeHeight;
            double z = this.target.zOld
               + (this.target.getZ() - this.target.zOld) * mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)
               - Draw3D.cameraPos().z;
            double nextY = this.target.yOld
               + (this.target.getY() - this.target.yOld) * mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)
               - Draw3D.cameraPos().y
               + sinAnim * eyeHeight;
            GlStateManager.pushMatrix();

            try {
               GL11.glDisable(2884);
               GL11.glDisable(3553);
               GL11.glEnable(3042);
               GL11.glDisable(2929);
               GL11.glDisable(3008);
               GL11.glShadeModel(7425);
               // 1.8 用 GL_QUAD_STRIP 在上下两圈顶点间做 alpha 渐变（0.6 -> 0.01）；
               // 仿真层的世界四边形只取单色，这里把带子竖向切成若干段来保留渐变
               int bands = 8;
               Color bandColor = this.getModule(Interface.class).getMainColor();
               GL11.glBegin(7);

               for (int i = 0; i < 360; i++) {
                  double cos0 = Math.cos(Math.toRadians(i)) * this.target.getBbWidth() * 0.8;
                  double sin0 = Math.sin(Math.toRadians(i)) * this.target.getBbWidth() * 0.8;
                  double cos1 = Math.cos(Math.toRadians(i + 1)) * this.target.getBbWidth() * 0.8;
                  double sin1 = Math.sin(Math.toRadians(i + 1)) * this.target.getBbWidth() * 0.8;

                  for (int band = 0; band < bands; band++) {
                     double t0 = (double)band / bands;
                     double t1 = (double)(band + 1) / bands;
                     float alpha = (float)(0.6 + (0.01 - 0.6) * ((t0 + t1) / 2.0));
                     double y0 = nextY + (y - nextY) * t0;
                     double y1 = nextY + (y - nextY) * t1;
                     GL11.glColor4f(bandColor.getRed() / 255.0F, bandColor.getGreen() / 255.0F, bandColor.getBlue() / 255.0F, alpha);
                     GL11.glVertex3d(x + cos0, y0, z + sin0);
                     GL11.glVertex3d(x + cos0, y1, z + sin0);
                     GL11.glVertex3d(x + cos1, y1, z + sin1);
                     GL11.glVertex3d(x + cos1, y0, z + sin1);
                  }
               }

               GL11.glEnd();
               GL11.glEnable(2848);
               GL11.glBegin(2);

               for (int var43 = 0; var43 <= 360; var43++) {
                  Color color = this.getModule(Interface.class).getMainColor();
                  GL11.glColor4f(color.getRed() / 255.0F, color.getGreen() / 255.0F, color.getBlue() / 255.0F, 0.8F);
                  GL11.glVertex3d(
                     x + Math.cos(Math.toRadians(var43)) * this.target.getBbWidth() * 0.8, nextY, z + Math.sin(Math.toRadians(var43)) * this.target.getBbWidth() * 0.8
                  );
               }

               GL11.glEnd();
               GL11.glDisable(2848);
            } finally {
               GL11.glEnable(3553);
               GL11.glEnable(3008);
               GL11.glEnable(2929);
               GL11.glShadeModel(7424);
               GL11.glDisable(3042);
               GL11.glEnable(2884);
               GlStateManager.popMatrix();
               GlStateManager.resetColor();
            }
         }
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (RemixTargetMarker.is(this.mode.getValue())) {
         // Remix 跟 KillAura 当前目标；没开 KillAura 时用最近攻击的目标
         KillAura aura = this.getModule(KillAura.class);
         LivingEntity t = aura != null && aura.isEnabled() && aura.target != null ? aura.target : this.target;
         RemixTargetMarker.render2D(this.mode.getValue(), t, event.partialTicks(), this.remixColor.getValue(),
            this.remixLength.getValue().intValue(), this.remixFactor.getValue().intValue(), this.remixShaking.getValue(), this.remixAmplitude.getValue());
         return;
      }

      int index = 3;
      if (this.imageMode.canDisplay() && this.target != null) {
         float dst = getSmoothDistanceToEntity(mc.player, this.target);
         this.drawTargetESP2D(
            Objects.requireNonNull(this.targetESPSPos(this.target))[0],
            Objects.requireNonNull(this.targetESPSPos(this.target))[1],
            (1.0F - Mth.clamp(Math.abs(dst - 6.0F) / 60.0F, 0.0F, 0.75F)) * 1.0F,
            index
         );
      }
   }

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (event.getShaderType() == Shader2DEvent.ShaderType.GLOW) {
         int index = 3;
         if (this.imageMode.canDisplay() && this.imageMode.is("Rectangle") && this.target != null) {
            float dst = getSmoothDistanceToEntity(mc.player, this.target);
            this.drawTargetESP2D(
               Objects.requireNonNull(this.targetESPSPos(this.target))[0],
               Objects.requireNonNull(this.targetESPSPos(this.target))[1],
               (1.0F - Mth.clamp(Math.abs(dst - 6.0F) / 60.0F, 0.0F, 0.75F)) * 1.0F,
               index
            );
         }
      }
   }

   private void points() {
      if (this.target != null) {
         double markerX = MathUtil.interporate(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true), this.target.xOld, this.target.getX());
         double markerY = MathUtil.interporate(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true), this.target.yOld, this.target.getY()) + this.target.getBbHeight() / 1.6F;
         double markerZ = MathUtil.interporate(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true), this.target.zOld, this.target.getZ());
         float time = (float)(
            (float)(System.currentTimeMillis() - this.lastTime) / 1500.0F + Math.sin((float)(System.currentTimeMillis() - this.lastTime) / 1500.0F) / 10.0
         );
         float alpha = 0.5F;
         float pl = 0.0F;
         boolean fa = false;
         // 每帧 3×45 张贴图：颜色和混合开关在循环外取一次（原来每张都 new Color、查模块、同步 glIsEnabled）
         int firstColor = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(0)), (float)this.alphaAnim.getOutput()).getRGB();
         int secondColor = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(90)), (float)this.alphaAnim.getOutput()).getRGB();
         // EdMoonlight-TODO: 世界空间不支持贴图和逐顶点渐变，左右两色取中间色
         int pointColor = ColorUtil.interpolateColor(firstColor, secondColor, 0.5F);
         boolean blend = GL11.glIsEnabled(3042);
         RenderUtil.bindTexture(this.glowCircle);

         for (int iteration = 0; iteration < 3; iteration++) {
            for (float i = time * 360.0F; i < time * 360.0F + 90.0F; i += 2.0F) {
               float max = time * 360.0F + 90.0F;
               float dc = MathUtil.normalize(i, time * 360.0F - 45.0F, max);
               float rf = 0.6F;
               double radians = Math.toRadians(i);
               double plY = pl + Math.sin(radians * 1.2F) * 0.1F;
               GlStateManager.pushMatrix();
               setupOrientationMatrix(markerX, markerY, markerZ);
               float[] idk = new float[]{mc.gameRenderer.mainCamera().yRot(), mc.gameRenderer.mainCamera().xRot()};
               GlStateManager.rotate(-idk[0], 0.0F, 1.0F, 0.0F);
               GlStateManager.rotate(idk[1], 1.0F, 0.0F, 0.0F);
               GlStateManager.depthMask(false);
               float q = (!fa ? 0.25F : 0.15F) * (Math.max(fa ? 0.25F : 0.15F, fa ? dc : (1.0F + (0.4F - dc)) / 2.0F) + 0.45F);
               float size = q * (2.0F + (0.5F - alpha) * 2.0F);
               // 1.8 RenderUtil.drawImageBlended(x, y, z, size, size, firstColor, secondColor, secondColor, firstColor)
               float px = (float)(Math.cos(radians) * rf - size / 2.0F);
               float py = (float)(plY - 0.7);
               this.drawGlowSprite(px, py, px + size, py + size, (float)(Math.sin(radians) * rf - size / 2.0F), pointColor);
               GL11.glEnable(2929);
               GlStateManager.depthMask(true);
               GlStateManager.popMatrix();
            }

            time *= -1.025F;
            fa = !fa;
            pl += 0.45F;
         }

         if (!blend) {
            GlStateManager.disableBlend();
         }
      }
   }

   private void drawTargetESP2D(float x, float y, float scale, int index) {
      long millis = System.currentTimeMillis() + index * 400L;
      double angle = Mth.clamp((Math.sin(millis / 150.0) + 1.0) / 2.0 * 30.0, 0.0, 30.0);
      double scaled = Mth.clamp((Math.sin(millis / 500.0) + 1.0) / 2.0, 0.8, 1.0);
      double rotate = Mth.clamp((Math.sin(millis / 1000.0) + 1.0) / 2.0 * 360.0, 0.0, 360.0);
      rotate = (this.imageMode.is("QuadStapple") ? 45 : 0) - (angle - 15.0) + rotate;
      int color = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(0)), (float)this.alphaAnim.getOutput()).getRGB();
      int color2 = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(90)), (float)this.alphaAnim.getOutput()).getRGB();
      int color3 = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(180)), (float)this.alphaAnim.getOutput()).getRGB();
      int color4 = ColorUtil.applyOpacity(new Color(this.getModule(Interface.class).color(270)), (float)this.alphaAnim.getOutput()).getRGB();
      rotate = 45.0 - (angle - 15.0) + rotate;
      float size = 128.0F * scale * (float)scaled;
      float var22;
      float x2 = (var22 = x - size / 2.0F) + size;
      float var23;
      float y2 = (var23 = y - size / 2.0F) + size;
      GlStateManager.pushMatrix();
      RenderUtil.customRotatedObject2D(var22, var23, size, size, (float)rotate);
      GL11.glDisable(3008);
      GlStateManager.depthMask(false);
      GlStateManager.enableBlend();
      GlStateManager.shadeModel(7425);
      GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
      String var20 = this.imageMode.getValue();
      switch (var20) {
         case "Rectangle":
            RenderUtil.drawImage(this.rectangle, var22, var23, x2, y2, color, color2, color3, color4);
            break;
         case "QuadStapple":
            RenderUtil.drawImage(this.quadstapple, var22, var23, x2, y2, color, color2, color3, color4);
            break;
         case "TriangleStapple":
            RenderUtil.drawImage(this.trianglestapple, var22, var23, x2, y2, color, color2, color3, color4);
            break;
         case "TriangleStipple":
            RenderUtil.drawImage(this.trianglestipple, var22, var23, x2, y2, color, color2, color3, color4);
      }

      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.resetColor();
      GlStateManager.shadeModel(7424);
      GlStateManager.depthMask(true);
      GL11.glEnable(3008);
      GlStateManager.popMatrix();
   }

   private float[] targetESPSPos(LivingEntity entity) {
      float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
      double x = MathUtil.interpolate(entity.xo, entity.getX(), partialTicks);
      double y = MathUtil.interpolate(entity.yo, entity.getY(), partialTicks);
      double z = MathUtil.interpolate(entity.zo, entity.getZ(), partialTicks);
      double height = entity.getBbHeight() / (entity.isBaby() ? 1.75F : 1.0F) / 2.0F;
      AABB bb = new AABB(x - 0.0, y, z - 0.0, x + 0.0, y + height, z + 0.0);
      double[][] vectors = new double[][]{
         {bb.minX, bb.minY, bb.minZ},
         {bb.minX, bb.maxY, bb.minZ},
         {bb.minX, bb.maxY, bb.maxZ},
         {bb.minX, bb.minY, bb.maxZ},
         {bb.maxX, bb.minY, bb.minZ},
         {bb.maxX, bb.maxY, bb.minZ},
         {bb.maxX, bb.maxY, bb.maxZ},
         {bb.maxX, bb.minY, bb.maxZ}
      };
      float[] position = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, -1.0F, -1.0F};

      for (double[] vec : vectors) {
         // Projection 使用绝对世界坐标（1.8 gluProject 用的是相对 renderPos 的坐标），只在 Render2D 帧内有效
         float[] projection = Projection.project2D(vec[0], vec[1], vec[2]);
         if (projection != null && projection[2] >= 0.0F && projection[2] < 1.0F) {
            position[0] = Math.min(projection[0], position[0]);
            position[1] = Math.min(projection[1], position[1]);
            position[2] = Math.max(projection[0], position[2]);
            position[3] = Math.max(projection[1], position[3]);
         }
      }

      return new float[]{position[0], position[1]};
   }

   /** 1.8 RenderUtil.setupOrientationMatrix：平移到 (x, y, z) - renderPos（仿真层的世界矩阵是相机相对坐标）。 */
   private static void setupOrientationMatrix(double x, double y, double z) {
      GlStateManager.translate(x - Draw3D.cameraPos().x, y - Draw3D.cameraPos().y, z - Draw3D.cameraPos().z);
   }

   /** 1.8 Entity.getSmoothDistanceToEntity（客户端自定义方法）：两实体按 partialTicks 插值后的距离。 */
   private static float getSmoothDistanceToEntity(Entity self, Entity entityIn) {
      float pTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
      double xposme = self.xOld + (self.getX() - self.xOld) * pTicks;
      double yposme = self.yOld + (self.getY() - self.yOld) * pTicks;
      double zposme = self.zOld + (self.getZ() - self.zOld) * pTicks;
      double xposent = 0.0;
      double yposent = 0.0;
      double zposent = 0.0;
      if (entityIn != null) {
         xposent = entityIn.xOld + (entityIn.getX() - entityIn.xOld) * pTicks;
         yposent = entityIn.yOld + (entityIn.getY() - entityIn.yOld) * pTicks;
         zposent = entityIn.zOld + (entityIn.getZ() - entityIn.zOld) * pTicks;
      }

      float f = (float)(xposme - xposent);
      float f1 = (float)(yposme - yposent);
      float f2 = (float)(zposme - zposent);
      return entityIn != null ? Mth.sqrt(f * f + f1 * f1 + f2 * f2) : 0.0F;
   }

   /**
    * 世界空间里的 glow_circle 贴图（当前矩阵 z 平面上的矩形 x0,y0 - x1,y1）。
    * EdMoonlight-TODO: 仿真层/Draw3D 的世界绘制不支持贴图，用叠加的同心多边形近似柔和光点。
    */
   private void drawGlowSprite(float x0, float y0, float x1, float y1, float z, int color) {
      float cx = (x0 + x1) / 2.0F;
      float cy = (y0 + y1) / 2.0F;
      float rx = Math.abs(x1 - x0) / 2.0F;
      float ry = Math.abs(y1 - y0) / 2.0F;
      int layers = 4;
      int segments = 12;
      float alpha = (color >>> 24) / 255.0F / layers;

      for (int layer = 1; layer <= layers; layer++) {
         float k = (float)layer / layers;
         GL11.glColor4f((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, alpha);
         GL11.glBegin(9);

         for (int i = 0; i < segments; i++) {
            double a = Math.PI * 2.0 * i / segments;
            GL11.glVertex3d(cx + Math.cos(a) * rx * k, cy + Math.sin(a) * ry * k, z);
         }

         GL11.glEnd();
      }

      GlStateManager.resetColor();
   }
}
