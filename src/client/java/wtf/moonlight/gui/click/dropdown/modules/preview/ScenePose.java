package wtf.moonlight.gui.click.dropdown.modules.preview;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import wtf.moonlight.util.render.engine.Offscreen;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.LegacyGL;

/**
 * 在场景里画玩家自己：身体 / 头的朝向与俯仰全部正对镜头，
 * 动作由预览生成——Still = 站定，Live = 原地走路（摆腿摆臂、披风扬起并随步子扑动），幅度随 scene.motion() 渐变。
 * EdMoonlight 1.21：1.8 临时改写实体字段后渲染再恢复；1.21 渲染读的是提取出来的渲染状态，直接改状态，不碰实体。
 */
final class ScenePose {
   private static final float WALK_AMOUNT = 0.9F;
   private static final float CAPE_LIFT = 0.45F;
   private static final float CAPE_BOB = 0.09F;
   /** 渲染期间由 {@link #draw} 置 true：模块的渲染钩子可以据此识别“这是预览”。 */
   static boolean rendering;

   private ScenePose() {
   }

   static void draw(Scene scene, LocalPlayer e) {
      draw(scene, e, null);
   }

   static void draw(Scene scene, LocalPlayer e, java.util.function.UnaryOperator<net.minecraft.client.renderer.rendertype.RenderType> remap) {
      Minecraft mc = Minecraft.getInstance();
      float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
      float m = scene.motion();
      GlStateManager.pushMatrix();
      GlStateManager.translate(scene.cx, scene.feet, 50.0F);
      GlStateManager.scale(-scene.scale, scene.scale, scene.scale);
      GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
      // 视角绕腰部（0.9 格）
      GlStateManager.translate(0.0F, 0.9F, 0.0F);
      GlStateManager.rotate(scene.viewPitch, 1.0F, 0.0F, 0.0F);
      GlStateManager.rotate(scene.viewYaw, 0.0F, 1.0F, 0.0F);
      GlStateManager.translate(0.0F, -0.9F, 0.0F);
      rendering = true;
      try {
         EntityRenderState extracted = Offscreen.extract(e, pt);
         if (extracted instanceof LivingEntityRenderState s) {
            s.bodyRot = 0.0F;
            s.yRot = 0.0F;
            s.xRot = 0.0F;
            float stride = WALK_AMOUNT * m;
            s.walkAnimationPos = scene.walkPhase();
            s.walkAnimationSpeed = stride;
            if (s instanceof net.minecraft.client.renderer.entity.state.ArmedEntityRenderState armed) {
               armed.attackTime = 0.0F;
            }
            s.hasRedOverlay = false;
            s.ageInTicks = scene.age();
            s.nameTag = null;
            s.shadowPieces.clear();
            s.shadowRadius = 0.0F;
            if (s instanceof AvatarRenderState a) {
               // 1.21 AvatarRenderer.extractCapeState with the preview's cloak: lifted CAPE_LIFT * m behind, bob CAPE_BOB * m
               double d2 = -CAPE_LIFT * m;
               double d4 = -1.0;
               a.capeFlap = 0.0F;
               a.capeLean = Mth.clamp((float)(d2 * d4) * 100.0F, 0.0F, 150.0F);
               a.capeLean2 = 0.0F;
               a.capeFlap = a.capeFlap + Mth.sin(scene.walkPhase() * 0.25F * 6.0F) * 32.0F * CAPE_BOB * m;
            }
         }

         PoseStack pose = new PoseStack();
         pose.last().pose().set(LegacyGL.offscreenMatrix());
         pose.last().normal().set(LegacyGL.offscreenMatrix()).invert().transpose();
         Offscreen.renderEntity(extracted, pose, remap);
      } finally {
         rendering = false;
         GlStateManager.popMatrix();
      }
   }
}
