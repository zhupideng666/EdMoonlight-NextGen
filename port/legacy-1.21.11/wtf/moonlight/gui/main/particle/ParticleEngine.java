// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.particle;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import wtf.moonlight.util.render.ScaledResolution;

import com.google.common.collect.Lists;
import java.awt.Color;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.render.GLUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.AnimationUtil;

public class ParticleEngine {
   public Color cc = new Color(255, 255, 255);
   public CopyOnWriteArrayList<Particle> particles = Lists.newCopyOnWriteArrayList();
   public float lastMouseX;
   public float lastMouseY;

   public ParticleEngine(Color c) {
      this.cc = c;
   }

   public ParticleEngine() {
   }

   public void render(float mouseX, float mouseY) {
      GlStateManager.enableBlend();
      GlStateManager.disableAlpha();
      RenderUtil.resetColor();
      ScaledResolution sr = new ScaledResolution(Minecraft.getInstance());
      float xOffset = sr.getScaledWidth() / 2.0F - mouseX;
      float yOffset = sr.getScaledHeight() / 2.0F - mouseY;
      this.particles.size();

      while (this.particles.size() < (int)(sr.getScaledWidth() / 19.2F)) {
         this.particles.add(new Particle(sr, new Random().nextFloat() * 2.0F + 2.0F, new Random().nextFloat() * 5.0F + 5.0F));
      }

      List<Particle> toremove = Lists.newArrayList();

      for (Particle p : this.particles) {
         p.opacity = AnimationUtil.moveUD(p.opacity, 32.0F, 10.0F / Math.max(1, net.minecraft.client.Minecraft.getInstance().getFps()), 3.0F / Math.max(1, net.minecraft.client.Minecraft.getInstance().getFps()));
         Color c = new Color(this.cc.getRed(), this.cc.getGreen(), this.cc.getBlue(), (int)p.opacity);
         GL11.glEnable(2848);
         GL11.glEnable(2881);
         GL11.glEnable(2832);
         GL11.glEnable(3042);
         GL11.glBlendFunc(770, 771);
         GL11.glHint(3154, 4354);
         GL11.glHint(3155, 4354);
         GL11.glHint(3153, 4354);
         drawBorderedCircle(
            p.x + Mth.sin(p.ticks / 2.0F) * 50.0F + -xOffset / 5.0F,
            sr.getScaledHeight() - (p.ticks * p.speed * p.ticks / 10.0F + yOffset / 5.0F),
            p.radius * (p.opacity / 32.0F),
            c.getRGB(),
            c.getRGB()
         );
         GL11.glDisable(2848);
         GL11.glDisable(2881);
         GL11.glEnable(2832);
         p.ticks = p.ticks + 0.9F / Math.max(1, net.minecraft.client.Minecraft.getInstance().getFps());
         if (p.ticks * p.speed * p.ticks / 10.0F + yOffset / 5.0F > sr.getScaledHeight()
            || p.ticks * p.speed * p.ticks / 10.0F + yOffset / 5.0F < 0.0F
            || p.x + Mth.sin(p.ticks / 2.0F) * 50.0F + -xOffset / 5.0F > sr.getScaledWidth()
            || p.x + Mth.sin(p.ticks / 2.0F) * 50.0F + -xOffset / 5.0F < 0.0F) {
            toremove.add(p);
         }
      }

      this.particles.removeAll(toremove);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.enableBlend();
      GlStateManager.disableAlpha();
      this.lastMouseX = GLUtil.getMouseX();
      this.lastMouseY = GLUtil.getMouseY();
   }

   public static void drawBorderedCircle(double x, double y, float radius, int outsideC, int insideC) {
      GL11.glDisable(3553);
      GL11.glBlendFunc(770, 771);
      GL11.glEnable(2848);
      GlStateManager.pushMatrix();
      float scale = 0.1F;
      GlStateManager.scale(0.1F, 0.1F, 0.1F);
      double var8;
      double var9;
      float var10;
      drawCircle(var8 = x * 10.0, var9 = y * 10.0, var10 = radius * 10.0F, insideC);
      GlStateManager.scale(10.0F, 10.0F, 10.0F);
      GlStateManager.popMatrix();
      GL11.glEnable(3553);
      GL11.glDisable(2848);
   }

   public static void drawCircle(double x, double y, float radius, int color) {
      float alpha = (color >> 24 & 0xFF) / 255.0F;
      float red = (color >> 16 & 0xFF) / 255.0F;
      float green = (color >> 8 & 0xFF) / 255.0F;
      float blue = (color & 0xFF) / 255.0F;
      GL11.glColor4f(red, green, blue, alpha);
      GL11.glBegin(9);

      for (int i = 0; i <= 360; i++) {
         GL11.glVertex2d(x + Math.sin(i * 3.141526 / 180.0) * radius, y + Math.cos(i * 3.141526 / 180.0) * radius);
      }

      GL11.glEnd();
   }
}
