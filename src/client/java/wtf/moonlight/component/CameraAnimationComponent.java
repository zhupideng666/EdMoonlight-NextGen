package wtf.moonlight.component;

import net.minecraft.client.Minecraft;

public class CameraAnimationComponent {
  /** 1.8: the instance lived in EntityRenderer (getCameraAnimation()); the camera hook reads this one. */
   public static final CameraAnimationComponent INSTANCE = new CameraAnimationComponent();

   private static final float ARRIVAL_EPSILON = 0.5F;
   private final Transition distance = new Transition();
   private float frontView;
   private boolean wasFreelooking;
   private boolean renderingFreeLook;
   private boolean flyingIn;
   private boolean snapping;
   private boolean snapOnActivation;
   private float snapValue;
   private float freeLookYaw;
   private float freeLookPitch;
   private float snapFromYaw;
   private float snapFromPitch;
   private float snapMouseStartYaw;
   private float snapMouseStartPitch;
   private float snapYawOffset;
   private boolean snapPitchInvert;
   private long snapStart;
   private long snapDuration;
   private int prevView;
   private int frontDivePhase;

   public void update(
      int thirdPersonView,
      boolean freelooking,
      float targetDistance,
      long duration,
      float flyInSpeed,
      boolean animateThirdPerson,
      boolean animateFreeLook,
      boolean cinematic
   ) {
      long now = System.currentTimeMillis();
      long inDuration = (long)(duration / Math.max(0.1F, flyInSpeed));
      boolean releasedFreelook = false;
      if (freelooking && !this.wasFreelooking) {
         this.renderingFreeLook = true;
         this.flyingIn = false;
         this.freeLookYaw = FreeLookComponent.cameraYaw;
         this.freeLookPitch = FreeLookComponent.cameraPitch;
         if (FreeLookComponent.swingOnActivation && animateFreeLook && duration > 0L) {
            this.snapping = true;
            this.snapOnActivation = true;
            this.snapFromYaw = this.freeLookYaw;
            this.snapFromPitch = this.freeLookPitch;
            this.snapMouseStartYaw = this.freeLookYaw;
            this.snapMouseStartPitch = this.freeLookPitch;
            this.snapYawOffset = 0.0F;
            this.snapPitchInvert = false;
            this.snapStart = now;
            this.snapDuration = duration;
         } else {
            this.snapping = false;
            this.snapOnActivation = false;
         }

         FreeLookComponent.swingOnActivation = false;
      } else if (!freelooking && this.wasFreelooking) {
         releasedFreelook = true;
         this.snapOnActivation = false;
         if (thirdPersonView == 0) {
            this.snapping = false;
            this.flyingIn = animateFreeLook && duration > 0L;
            if (!this.flyingIn) {
               this.renderingFreeLook = false;
            }
         } else {
            this.flyingIn = false;
            if (animateFreeLook && duration > 0L) {
               this.snapping = true;
               this.snapFromYaw = this.freeLookYaw;
               this.snapFromPitch = this.freeLookPitch;
               this.snapYawOffset = thirdPersonView == 2 ? 180.0F : 0.0F;
               this.snapPitchInvert = thirdPersonView == 2;
               this.snapStart = now;
               this.snapDuration = duration;
            } else {
               this.snapping = false;
               this.renderingFreeLook = false;
            }
         }
      }

      this.wasFreelooking = freelooking;
      if (thirdPersonView != this.prevView) {
         if (thirdPersonView == 2 && !releasedFreelook && animateThirdPerson && duration > 0L) {
            this.frontDivePhase = 1;
         } else {
            this.frontDivePhase = 0;
         }

         this.prevView = thirdPersonView;
      }

      if (freelooking || this.flyingIn) {
         this.freeLookYaw = FreeLookComponent.cameraYaw;
         this.freeLookPitch = FreeLookComponent.cameraPitch;
      }

      if (this.snapping) {
         float t = Math.max(0.0F, Math.min(1.0F, (float)(now - this.snapStart) / (float)this.snapDuration));
         this.snapValue = easeInOutCubic(t);
         if (t >= 1.0F) {
            if (this.snapOnActivation && this.wasFreelooking && Minecraft.getInstance().player != null) {
               float playerYaw = Minecraft.getInstance().player.getYRot();
               float playerPitch = Minecraft.getInstance().player.getXRot();
               FreeLookComponent.cameraYaw = wrapDegrees(playerYaw + wrapDegrees(FreeLookComponent.cameraYaw - this.snapMouseStartYaw));
               FreeLookComponent.cameraPitch = Math.max(-90.0F, Math.min(90.0F, playerPitch + (FreeLookComponent.cameraPitch - this.snapMouseStartPitch)));
               this.freeLookYaw = FreeLookComponent.cameraYaw;
               this.freeLookPitch = FreeLookComponent.cameraPitch;
            }

            this.snapping = false;
            if (!this.snapOnActivation) {
               this.renderingFreeLook = false;
            }

            this.snapOnActivation = false;
         }
      }

      float distTarget = thirdPersonView > 0 ? targetDistance : 0.0F;
      if (this.frontDivePhase == 1) {
         distTarget = 0.0F;
      }

      boolean animateDistance = freelooking || this.flyingIn ? animateFreeLook : animateThirdPerson;
      long baseDuration = distTarget <= 0.0F ? inDuration : duration;
      long distDuration = this.frontDivePhase != 0 ? Math.max(1L, baseDuration / 2L) : baseDuration;
      this.distance.update(distTarget, animateDistance ? distDuration : 0L, now, cinematic);
      if (this.frontDivePhase == 1 && this.distance.getValue() <= ARRIVAL_EPSILON) {
         this.frontDivePhase = 2;
         this.distance.snap(0.0F);
         this.distance.update(targetDistance, animateDistance ? distDuration : 0L, now, cinematic);
      }

      if (this.frontDivePhase == 0 && distTarget <= 0.0F && this.distance.getValue() > 0.0F && this.distance.getValue() <= ARRIVAL_EPSILON) {
         this.distance.snap(0.0F);
      }

      if (this.flyingIn && this.distance.getValue() <= 0.0F) {
         this.flyingIn = false;
         this.renderingFreeLook = false;
      }

      if (this.snapping) {
         this.frontView = 0.0F;
      } else if (thirdPersonView == 2) {
         this.frontView = this.frontDivePhase == 1 ? 0.0F : 1.0F;
      } else if (thirdPersonView == 1) {
         this.frontView = 0.0F;
      } else if (this.distance.getValue() <= 0.0F) {
         this.frontView = 0.0F;
      }
   }

   public float getDistance() {
      return this.distance.getValue();
   }

   public float getFrontView() {
      return this.frontView;
   }

   public float getArc() {
      return 0.0F;
   }

   public float getYaw(float playerYaw) {
      if (this.snapping) {
         float base = this.snapFromYaw + wrapDegrees(playerYaw + this.snapYawOffset - this.snapFromYaw) * this.snapValue;
         if (this.snapOnActivation) {
            base += wrapDegrees(this.freeLookYaw - this.snapMouseStartYaw);
         }

         return base;
      }

      return this.renderingFreeLook ? this.freeLookYaw : playerYaw;
   }

   public float getPitch(float playerPitch) {
      if (this.snapping) {
         float target = this.snapPitchInvert ? -playerPitch : playerPitch;
         float base = this.snapFromPitch + (target - this.snapFromPitch) * this.snapValue;
         if (this.snapOnActivation) {
            base += this.freeLookPitch - this.snapMouseStartPitch;
         }

         return base;
      }

      return this.renderingFreeLook ? this.freeLookPitch : playerPitch;
   }

   public boolean isThirdPerson() {
      return this.distance.getValue() > 0.001F;
   }

   public boolean isFreeLookMouse() {
      return this.renderingFreeLook && (!this.snapping || this.snapOnActivation);
   }

   public boolean isFreeLookTransitioning() {
      return this.flyingIn || this.snapping;
   }

   private static float wrapDegrees(float value) {
      value %= 360.0F;
      if (value >= 180.0F) {
         value -= 360.0F;
      }
      if (value < -180.0F) {
         value += 360.0F;
      }
      return value;
   }

   private static float easeInOutCubic(float t) {
      return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 3.0) / 2.0F;
   }

   private static float easeInOutQuad(float t) {
      return t < 0.5F ? 2.0F * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 2.0) / 2.0F;
   }

   private static class Transition {
      private float from;
      private float target;
      private float value;
      private long start;
      private long duration;

      public void update(float target, long duration, long now, boolean cinematic) {
         if (target != this.target) {
            this.from = this.value;
            this.target = target;
            this.start = now;
         }

         this.duration = Math.max(0L, duration);
         if (this.duration == 0L) {
            this.from = target;
            this.value = target;
            return;
         }

         float progress = Math.max(0.0F, Math.min(1.0F, (float)(now - this.start) / (float)this.duration));
         float eased = cinematic ? easeInOutCubic(progress) : easeInOutQuad(progress);
         this.value = this.from + (this.target - this.from) * eased;
      }

      public void snap(float value) {
         this.from = value;
         this.target = value;
         this.value = value;
         this.duration = 0L;
      }

      public float getValue() {
         return this.value;
      }

      public float getTarget() {
         return this.target;
      }
   }
}
