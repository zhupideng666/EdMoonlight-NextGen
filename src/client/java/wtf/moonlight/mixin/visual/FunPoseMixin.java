package wtf.moonlight.mixin.visual;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.module.impl.fun.FunPose;

/** Fun > Balloon / Bonk: inflate, float, squash and tint the living-entity model (render only). */
@Mixin(LivingEntityRenderer.class)
public abstract class FunPoseMixin {
   @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
   private void ed$funExtract(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
      FunPose pose = null;
      try {
         pose = FunPose.of(entity, partialTicks);
      } catch (Throwable ignored) {
  // a broken toy must never cost a frame
      }

      state.setData(FunPose.KEY, pose);
   }

   @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
      at = @At("HEAD"), cancellable = true)
   private void ed$funHide(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
      FunPose pose = state.getData(FunPose.KEY);
      if (pose != null && pose.hidden()) {
         ci.cancel();
      }
   }

  /** Runs after the renderer's own scale(): the pose is at the feet with +Y pointing down. */
   @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;scale(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V", shift = At.Shift.AFTER))
   private void ed$funTransform(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
      FunPose pose = state.getData(FunPose.KEY);
      if (pose == null) {
         return;
      }

      float unit = state.scale > 0.01F ? state.scale : 1.0F;
      if (pose.lift() != 0.0F) {
         poseStack.translate(0.0F, -pose.lift() / unit, 0.0F);
      }

      if (pose.squashXZ() != 1.0F || pose.squashY() != 1.0F) {
         poseStack.scale(pose.squashXZ(), pose.squashY(), pose.squashXZ());
      }

      if (pose.roll() != 0.0F || pose.inflateXZ() != 1.0F || pose.inflateY() != 1.0F) {
         float centre = -state.boundingBoxHeight * 0.5F / unit;
         poseStack.translate(0.0F, centre, 0.0F);
         if (pose.roll() != 0.0F) {
            poseStack.mulPose(Axis.ZP.rotationDegrees(pose.roll()));
         }

         poseStack.scale(pose.inflateXZ(), pose.inflateY(), pose.inflateXZ());
         poseStack.translate(0.0F, -centre, 0.0F);
      }
   }

   @ModifyExpressionValue(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getModelTint(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)I"))
   private int ed$funTint(int tint, @Local(argsOnly = true) LivingEntityRenderState state) {
      FunPose pose = state.getData(FunPose.KEY);
      return pose == null || pose.tint() == -1 ? tint : ARGB.multiply(tint, pose.tint());
   }
}
