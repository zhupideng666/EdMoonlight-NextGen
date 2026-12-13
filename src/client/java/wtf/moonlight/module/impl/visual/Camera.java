package wtf.moonlight.module.impl.visual;

import java.util.Arrays;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.component.CameraAnimationComponent;
import wtf.moonlight.component.FreeLookComponent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "Camera",
   category = Categor.Visual
)
public class Camera extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   public final MultiBoolValue setting = new MultiBoolValue(
      "Option",
      Arrays.asList(
         new BoolValue("View Clip", true),
         new BoolValue("No Hurt Cam", true),
         new BoolValue("Third Person Distance", false),
         new BoolValue("Bright Players", false),
         new BoolValue("Motion Camera", false),
         new BoolValue("Better Bobbing", false)
      ),
      this
   );
   public final SliderValue cameraDistance = new SliderValue("Distance", 4.0F, 1.0F, 8.0F, 1.0F, this, () -> this.setting.isEnabled("Third Person Distance"));
   public final SliderValue interpolation = new SliderValue(
      "Motion Interpolation", 0.15F, 0.01F, 0.5F, 0.01F, this, () -> this.setting.isEnabled("Motion Camera")
   );

  // ---- Animation ----
   private final LabelValue groupAnimation = this.group("Animation");
   public final BoolValue thirdPersonAnimation = new BoolValue("Third Person Animation", true, this);
   public final BoolValue freeLookAnimation = new BoolValue("FreeLook Animation", true, this);
   public final ListValue animationMode = new ListValue(
      "Animation Mode",
      new String[]{"Smooth", "Cinematic"},
      "Cinematic",
      this,
      () -> this.thirdPersonAnimation.get() || this.freeLookAnimation.get()
   );
   public final SliderValue animationDuration = new SliderValue(
      "Animation Duration",
      500.0F,
      0.0F,
      1500.0F,
      50.0F,
      this,
      () -> this.thirdPersonAnimation.get() || this.freeLookAnimation.get()
   );
   public final SliderValue flyInSpeed = new SliderValue(
      "Fly In Speed",
      1.5F,
      0.5F,
      3.0F,
      0.1F,
      this,
      () -> this.thirdPersonAnimation.get() || this.freeLookAnimation.get()
   );

  // ---- Screen ----
   private final LabelValue groupScreen = this.group("Screen");
   public final BoolValue noFire = new BoolValue("No Fire", false, this);
   public final SliderValue noFireValue = new SliderValue("No Fire Value", -0.7F, -1.0F, 0.4F, 0.1F, this, this.noFire::get);
   public final BoolValue noFovValue = new BoolValue("NoFov", false, this);
   public final SliderValue fovValue = new SliderValue("Fov", 1.0F, 0.0F, 4.0F, 0.1F, this, this.noFovValue::get);
   public final BoolValue aspectRatio = new BoolValue("Aspect Ratio", false, this);
   public final SliderValue aspectValue = new SliderValue("Aspect Value", 1.0F, 0.1F, 5.0F, 0.1F, this, this.aspectRatio::get);

  // ------------------------------------------------------------------
  // 1.8 kept this logic in EntityRenderer / ItemRenderer / RenderPlayer. In 1.21 the game hooks call these methods
  // (see the port report for the call sites); behaviour is the 1.8 code moved here unchanged.

   private double prevRenderX;
   private double prevRenderY;
   private double prevRenderZ;

  /** 1.8 EntityRenderer.updateFovModifierHand: replaces the hand FOV modifier (1.21 GameRenderer.tickFov). */
   public float getFovModifierHand(float vanilla) {
      return this.isEnabled() && this.noFovValue.get() ? this.fovValue.getValue() : vanilla;
   }

  /** 1.8 EntityRenderer.hurtCameraEffect: true = skip the hurt camera shake (1.21 GameRenderer.bobHurt). */
   public boolean noHurtCam() {
      return this.isEnabled() && this.setting.isEnabled("No Hurt Cam");
   }

  /** 1.8 orientCamera: true = the third person camera is not pulled in front of blocks (1.21 Camera.getMaxZoom). */
   public boolean viewClip() {
      return this.isEnabled() && this.setting.isEnabled("View Clip");
   }

  /** 1.8 EntityRenderer projection aspect (setupCameraTransform, sky, clouds): {@code vanilla} = width / height. */
   public float getAspectRatio(float vanilla) {
      return this.isEnabled() && this.aspectRatio.get() ? this.aspectValue.getValue() : vanilla;
   }

  /** 1.8 ItemRenderer.renderFireInFirstPerson: bottom of the fire overlay quad ({@code vanilla} = 0 - size / 2). */
   public float getFireOffset(float vanilla) {
      return this.isEnabled() && this.noFire.get() ? this.noFireValue.getValue() : vanilla;
   }

  /** 1.8 RenderPlayer.doRender: players are drawn without lighting (1.21: full bright light). */
   public boolean brightPlayers() {
      return this.isEnabled() && this.setting.isEnabled("Bright Players");
   }

  /** 1.8 orientCamera: target third person distance (vanilla 4). */
   public float getTargetDistance() {
      return this.isEnabled() ? this.cameraDistance.getValue().floatValue() : 4.0F;
   }

  /**
  * 1.8 orientCamera, first part: advances the third person / free look animation and the motion camera smoothing.
  * Call once per frame at the start of 1.21 Camera.setup. {@code thirdPersonView}: 0 first person, 1 back, 2 front.
  */
   public void updateCamera(int thirdPersonView, Entity entity, float partialTicks) {
      boolean animateThirdPerson = this.isEnabled() && this.thirdPersonAnimation.get();
      boolean animateFreeLook = this.isEnabled() && this.freeLookAnimation.get();
      CameraAnimationComponent.INSTANCE.update(
         thirdPersonView,
         FreeLookComponent.freelooking,
         this.getTargetDistance(),
         this.animationDuration.getValue().longValue(),
         this.flyInSpeed.getValue().floatValue(),
         animateThirdPerson,
         animateFreeLook,
         this.animationMode.is("Cinematic")
      );
      double d0 = entity.xo + (entity.getX() - entity.xo) * partialTicks;
      double d1 = entity.yo + (entity.getY() - entity.yo) * partialTicks + entity.getEyeHeight();
      double d2 = entity.zo + (entity.getZ() - entity.zo) * partialTicks;
      this.prevRenderX = this.prevRenderX + (d0 - this.prevRenderX) * this.interpolation.getValue().floatValue();
      this.prevRenderY = this.prevRenderY + (d1 - this.prevRenderY) * this.interpolation.getValue().floatValue();
      this.prevRenderZ = this.prevRenderZ + (d2 - this.prevRenderZ) * this.interpolation.getValue().floatValue();
   }

  /** 1.8: {@code thirdPersonView > 0 || cameraAnimation.isThirdPerson()} = the camera is detached this frame. */
   public boolean isThirdPerson(boolean vanillaDetached) {
      return vanillaDetached || CameraAnimationComponent.INSTANCE.isThirdPerson();
   }

  /** Animated camera distance (replaces the vanilla 4 * scale before the block clip). */
   public float getDistance() {
      return CameraAnimationComponent.INSTANCE.getDistance();
   }

  /** 0..1: how far the camera has turned to the front view (1.8 rotated by 180 * frontView). */
   public float getFrontView() {
      return CameraAnimationComponent.INSTANCE.getFrontView();
   }

   public float getArc() {
      return CameraAnimationComponent.INSTANCE.getArc();
   }

  /** Camera yaw / pitch with the free look and snap animation applied (1.8 cameraAnimation.getYaw/getPitch). */
   public float getYaw(float playerYaw) {
      return CameraAnimationComponent.INSTANCE.getYaw(playerYaw);
   }

   public float getPitch(float playerPitch) {
      return CameraAnimationComponent.INSTANCE.getPitch(playerPitch);
   }

  /**
  * 1.8 "Motion Camera": in third person the camera follows the smoothed eye position. Returns the world offset to
  * add to the 1.21 camera position after the distance move (zero when the option is off).
  * EdMoonlight-TODO: 1.8 applied (prevRender - eye) inside its rotated GL camera matrix (y sign flipped); this offset is
  * the camera trailing the smoothed eye position in world space, check the feel in game.
  */
   public Vec3 getMotionCameraOffset(Entity entity, float partialTicks) {
      if (!this.setting.isEnabled("Motion Camera")) {
         return Vec3.ZERO;
      }

      double d0 = entity.xo + (entity.getX() - entity.xo) * partialTicks;
      double d1 = entity.yo + (entity.getY() - entity.yo) * partialTicks + entity.getEyeHeight();
      double d2 = entity.zo + (entity.getZ() - entity.zo) * partialTicks;
      return new Vec3(this.prevRenderX - d0, this.prevRenderY - d1, this.prevRenderZ - d2);
   }
}
