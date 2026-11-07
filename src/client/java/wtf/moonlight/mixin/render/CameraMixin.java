package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.HookHandler;
import wtf.moonlight.hook.Hooks;

/**
 * Camera module (1.8 EntityRenderer.orientCamera / updateFovModifierHand / getFOVModifier / setupCameraTransform):
 * third person and free look animation, distance, View Clip, Motion Camera, NoFov, Zoom and Aspect Ratio.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
   @Shadow @Final private Minecraft minecraft;
   @Shadow private Entity entity;
   @Shadow private Level level;
   @Shadow private Vec3 position;
   @Shadow private float xRot;
   @Shadow private float yRot;
   @Shadow private boolean detached;
   @Shadow private float fovModifier;

   @Shadow protected abstract void setRotation(float yRot, float xRot);

   @Shadow protected abstract void setPosition(Vec3 position);

   @Inject(method = "alignWithEntity", at = @At("HEAD"))
   private void ed$cameraUpdate(float partialTicks, CallbackInfo ci) {
      CameraType type = this.minecraft.options.getCameraType();
      Hooks.handler().cameraUpdate(this.entity, type.isFirstPerson() ? 0 : type.isMirrored() ? 2 : 1, partialTicks);
   }

   /** Free look / snap animation turns the camera, not the player (normal, not riding a lerping minecart). */
   @WrapOperation(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V", ordinal = 1))
   private void ed$cameraRotation(Camera camera, float yaw, float pitch, Operation<Void> original) {
      original.call(camera, Hooks.handler().cameraYaw(yaw), Hooks.handler().cameraPitch(pitch));
   }

   /** {@code detached = !isFirstPerson()}: the third person animation keeps the camera out while it flies back in. */
   @ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z", ordinal = 0))
   private boolean ed$firstPerson(boolean firstPerson) {
      return !Hooks.handler().cameraThirdPerson(!firstPerson);
   }

   /** The detached branch: 1.8 orientCamera third person replaces mirror + distance + clip. */
   @Inject(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isMirrored()Z"), cancellable = true)
   private void ed$thirdPerson(float partialTicks, CallbackInfo ci) {
      if (this.detached && Hooks.handler().cameraCustomThirdPerson()) {
         this.ed$orient(partialTicks);
         ci.cancel();
      }
   }

   private void ed$orient(float partialTicks) {
      HookHandler h = Hooks.handler();
      float baseYaw = this.yRot;
      float basePitch = this.xRot;
      float front = h.cameraFrontView();
      float f2 = basePitch + 180.0F * front;
      float scale = this.entity instanceof LivingEntity living ? living.getScale() : 1.0F;
      double d3 = h.cameraDistance() * scale;
      double d4 = -Mth.sin(baseYaw * Mth.DEG_TO_RAD) * Mth.cos(f2 * Mth.DEG_TO_RAD) * d3;
      double d5 = Mth.cos(baseYaw * Mth.DEG_TO_RAD) * Mth.cos(f2 * Mth.DEG_TO_RAD) * d3;
      double d6 = -Mth.sin(f2 * Mth.DEG_TO_RAD) * d3;
      double arc = h.cameraArc();
      double traceDistance = Math.sqrt(d3 * d3 + arc * arc);
      Vec3 eye = this.position;
      if (!h.cameraViewClip()) {
         for (int i = 0; i < 8; i++) {
            float f3 = ((i & 1) * 2 - 1) * 0.1F;
            float f4 = ((i >> 1 & 1) * 2 - 1) * 0.1F;
            float f5 = ((i >> 2 & 1) * 2 - 1) * 0.1F;
            Vec3 start = eye.add(f3, f4, f5);
            Vec3 end = new Vec3(eye.x - d4 + f3 + f5, eye.y - d6 + arc + f4, eye.z - d5 + f5);
            HitResult hit = this.level.clip(new ClipContext(start, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, this.entity));
            if (hit.getType() != HitResult.Type.MISS) {
               double d7 = hit.getLocation().distanceTo(eye);
               if (d7 < traceDistance) {
                  double k = traceDistance > 0.0 ? d7 / traceDistance : 0.0;
                  d4 *= k;
                  d5 *= k;
                  d6 *= k;
                  arc *= k;
                  traceDistance = d7;
               }
            }
         }
      }

      this.setPosition(new Vec3(eye.x - d4, eye.y - d6 + arc, eye.z - d5).add(h.cameraMotionOffset(this.entity, partialTicks)));
      // looking back at the player: yaw turns by 180 * frontView, pitch mirrors with it
      this.setRotation(baseYaw + 180.0F * front, basePitch * (1.0F - 2.0F * front));
   }

   /** 1.8 updateFovModifierHand: NoFov replaces the smoothed modifier. */
   @Inject(method = "tickFov", at = @At("TAIL"))
   private void ed$fovModifier(CallbackInfo ci) {
      this.fovModifier = Hooks.handler().fovModifierHand(this.fovModifier);
   }

   /** 1.8 getFOVModifier: Zoom scales the option FOV before the death / fluid change. */
   @ModifyArg(method = "calculateFov", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;modifyFovBasedOnDeathOrFluid(FF)F"), index = 1)
   private float ed$zoomFov(float fov) {
      return Hooks.handler().zoomFov(fov);
   }

   /** Aspect Ratio: the projection width is height * aspect. */
   @WrapOperation(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setupPerspective(FFFFF)V"))
   private void ed$aspect(Camera camera, float zNear, float zFar, float fov, float width, float height, Operation<Void> original) {
      float aspect = height > 0.0F ? Hooks.handler().aspectRatio(width / height) : 1.0F;
      original.call(camera, zNear, zFar, fov, height > 0.0F ? height * aspect : width, height);
   }

   /** Culling uses the same aspect, so nothing at the sides is culled while it is still on screen. */
   @ModifyArg(method = "createProjectionMatrixForCulling", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;perspective(FFFFZ)Lorg/joml/Matrix4f;"), index = 1)
   private float ed$cullAspect(float aspect) {
      return Hooks.handler().aspectRatio(aspect);
   }
}
