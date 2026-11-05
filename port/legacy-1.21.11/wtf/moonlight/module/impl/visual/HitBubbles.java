package wtf.moonlight.module.impl.visual;
import wtf.moonlight.Client;

import net.minecraft.client.CameraType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.ArrayList;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Tessellator;
import wtf.moonlight.util.render.legacy.Tessellator.WorldRenderer;
import wtf.moonlight.util.render.legacy.DefaultVertexFormats;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "HitBubbles",
   category = Categor.Visual
)
public class HitBubbles extends Module {
   /** 1.8 RenderUtil.customRotatedObject2D on the GL matrix (the 1.21 RenderUtil version only rotates the GUI pose). */
   private static void customRotatedObject2D(float oXpos, float oYpos, float oWidth, float oHeight, double rotate) {
      GlStateManager.translate(oXpos + oWidth / 2.0F, oYpos + oHeight / 2.0F, 0.0F);
      GlStateManager.rotate((float)rotate, 0.0F, 0.0F, 1.0F);
      GlStateManager.translate(-oXpos - oWidth / 2.0F, -oYpos - oHeight / 2.0F, 0.0F);
   }

   /** 1.8 client {@code WorldRenderer.color(int argb)} overload (the legacy buffer only has the 4-component versions). */
   private static Tessellator.WorldRenderer argb(Tessellator.WorldRenderer buffer, int color) {
      return buffer.color(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, color >>> 24 & 0xFF);
   }

   private static final ArrayList<HitBubbles.Bubble> bubbles = new ArrayList<>();
   private final Tessellator tessellator = Tessellator.getInstance();
   private final WorldRenderer buffer = this.tessellator.getWorldRenderer();
   private final Identifier BUBBLE_TEXTURE = Client.id("texture/hitbubble/bubble.png");

   private float getAlphaPC() {
      return 1.0F;
   }

   private static float getMaxTime() {
      return 1000.0F;
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (event.getTargetEntity() instanceof LivingEntity base && this.getModule(KillAura.class).target == null) {
         if (!base.isAlive()) {
            return;
         }

         Vec3 to = base.position().add(0.0, base.getBbHeight() / 1.6F, 0.0);
         addBubble(to);
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.getModule(KillAura.class).target != null && this.getModule(KillAura.class).target.hurtTime == 9) {
         Vec3 to = this.getModule(KillAura.class).target.position().add(0.0, this.getModule(KillAura.class).target.getBbHeight() / 1.6F, 0.0);
         addBubble(to);
      }
   }

   private static void addBubble(Vec3 addToCoord) {
      // 1.8: Bubble(manager.playerViewX, -manager.playerViewY, ...)
      bubbles.add(new HitBubbles.Bubble(playerViewX(), -mc.gameRenderer.getMainCamera().yRot(), addToCoord));
   }

   /** 1.8 RenderManager.playerViewX: the pitch, not mirrored in front view (the 1.21 camera negates it there). */
   private static float playerViewX() {
      float pitch = mc.gameRenderer.getMainCamera().xRot();
      return mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT ? -pitch : pitch;
   }

   private void setupDrawsBubbles3D(Runnable render) {
      Vec3 conpense = Draw3D.cameraPos();
      boolean light = GL11.glIsEnabled(2896);
      GlStateManager.pushMatrix();
      GlStateManager.pushMatrix();
      GlStateManager.enableBlend();
      GlStateManager.disableAlpha();
      GlStateManager.depthMask(false);
      GlStateManager.disableCull();
      if (light) {
         GlStateManager.disableLighting();
      }

      GL11.glShadeModel(7425);
      GlStateManager.tryBlendFuncSeparate(770, 32772, 1, 0);
      GlStateManager.translate(-conpense.x, -conpense.y, -conpense.z);
      RenderUtil.bindTexture(this.BUBBLE_TEXTURE);
      render.run();
      GlStateManager.translate(conpense.x, conpense.y, conpense.z);
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.resetColor();
      GL11.glShadeModel(7424);
      if (light) {
         GlStateManager.enableLighting();
      }

      GlStateManager.enableCull();
      GlStateManager.depthMask(true);
      GlStateManager.enableAlpha();
      GlStateManager.popMatrix();
      GlStateManager.popMatrix();
   }

   private void drawBubble(HitBubbles.Bubble bubble, float alphaPC) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(bubble.pos.x, bubble.pos.y, bubble.pos.z);
      float extS = bubble.getDeltaTime();
      GlStateManager.translate(
         -Math.sin(Math.toRadians(bubble.viewPitch)) * extS / 3.0,
         Math.sin(Math.toRadians(bubble.viewYaw)) * extS / 2.0,
         -Math.cos(Math.toRadians(bubble.viewPitch)) * extS / 3.0
      );
      GL11.glNormal3d(1.0, 1.0, 1.0);
      GlStateManager.rotate(bubble.viewPitch, 0.0F, 1.0F, 0.0F);
      GlStateManager.rotate(bubble.viewYaw, mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT ? -1.0F : 1.0F, 0.0F, 0.0F);
      GlStateManager.scale(-0.1, -0.1, 0.1);
      this.drawBeginsNullCoord(bubble, alphaPC);
      GlStateManager.popMatrix();
   }

   private void drawBeginsNullCoord(HitBubbles.Bubble bubble, float alphaPC) {
      float r = 50.0F * bubble.getDeltaTime() * (1.0F - bubble.getDeltaTime());
      int speedRotate = 3;
      float III = (float)(System.currentTimeMillis() % (3600 / speedRotate)) / 10.0F * speedRotate;
      customRotatedObject2D(-1.0F, -1.0F, 2.0F, 2.0F, -III);
      // EdMoonlight-TODO: the legacy GL world path draws quads untextured (Draw3D has no textured pipeline), so the bubble texture is lost
      this.buffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
      argb(this.buffer.pos(0.0, 0.0, 0.0).tex(0.0, 0.0), ColorUtil.applyOpacity(this.getModule(Interface.class).color(0), alphaPC)).endVertex();
      argb(this.buffer.pos(0.0, r, 0.0).tex(0.0, 1.0), ColorUtil.applyOpacity(this.getModule(Interface.class).color(90), alphaPC)).endVertex();
      argb(this.buffer.pos(r, r, 0.0).tex(1.0, 1.0), ColorUtil.applyOpacity(this.getModule(Interface.class).color(180), alphaPC)).endVertex();
      argb(this.buffer.pos(r, 0.0, 0.0).tex(1.0, 0.0), ColorUtil.applyOpacity(this.getModule(Interface.class).color(270), alphaPC)).endVertex();
      GlStateManager.blendFunc(770, 772);
      GlStateManager.translate(-r / 2.0F, -r / 2.0F, 0.0F);
      GlStateManager.shadeModel(7425);
      GlStateManager.tryBlendFuncSeparate(770, 1, 1, 0);
      this.tessellator.draw();
      GlStateManager.shadeModel(7424);
      GlStateManager.translate(r / 2.0F, r / 2.0F, 0.0F);
      GlStateManager.blendFunc(770, 771);
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      float aPC = this.getAlphaPC();
      if (!(aPC < 0.05)) {
         if (!bubbles.isEmpty()) {
            this.removeAuto();
            this.setupDrawsBubbles3D(() -> bubbles.forEach(bubble -> {
               if (bubble != null && bubble.getDeltaTime() <= 1.0F) {
                  this.drawBubble(bubble, aPC);
               }
            }));
         }
      }
   }

   private void removeAuto() {
      bubbles.removeIf(bubble -> bubble.getDeltaTime() >= 1.0F);
   }

   private static final class Bubble {
      Vec3 pos;
      long time = System.currentTimeMillis();
      float maxTime = HitBubbles.getMaxTime();
      float viewYaw;
      float viewPitch;

      public Bubble(float viewYaw, float viewPitch, Vec3 pos) {
         this.viewYaw = viewYaw;
         this.viewPitch = viewPitch;
         this.pos = pos;
      }

      private float getDeltaTime() {
         return (float)(System.currentTimeMillis() - this.time) / this.maxTime;
      }
   }
}
