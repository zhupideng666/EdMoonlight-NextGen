package wtf.moonlight.module.impl.combat;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;

import com.cubk.EventTarget;
import java.util.Objects;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePhysics;
import wtf.moonlight.module.impl.combat.projectile.ProjectilePredictor;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "BowAimBot",
   category = Categor.Combat
)
public class BowAimBot extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   private final SliderValue fov = new SliderValue("FOV", 180.0F, 1.0F, 180.0F, this);
   private final SliderValue range = new SliderValue("Range", 30.0F, 3.0F, 200.0F, 1.0F, this);
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this);

  // ---- Rotation ----
   private final LabelValue groupRotation = this.group("Rotation");
   private final ListValue smoothMode = new ListValue(
      "Rotation Smoothing", RotationUtil.smoothModes, RotationUtil.smoothModes[0], this, this.customRotationSetting::get
   );
   public final BoolValue smoothlyResetRotation = new BoolValue("Smoothly Reset Rotation", true, this, this.customRotationSetting::get);
   private final BoolValue moveFix = new BoolValue("Move Fix", true, this);
   public final ListValue moveFixMode = new ListValue("Move Fix Mode", new String[]{"Silent", "Strict"}, "Silent", this);

  // ---- Speeds ----
   private final LabelValue groupSpeeds = this.group("Speeds");
   private final SliderValue minYawRotSpeed = new SliderValue("Min Yaw Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue minPitchRotSpeed = new SliderValue("Min Pitch Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxYawRotSpeed = new SliderValue("Max Yaw Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxPitchRotSpeed = new SliderValue("Max Pitch Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);

  // ---- Bezier ----
   private final LabelValue groupBezier = this.group("Bezier");
   private final SliderValue bezierP0 = new SliderValue(
      "Bezier P0",
      0.0F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP1 = new SliderValue(
      "Bezier P1",
      0.05F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP2 = new SliderValue(
      "Bezier P2",
      0.2F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP3 = new SliderValue(
      "Bezier P3",
      0.4F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP4 = new SliderValue(
      "Bezier P4",
      0.6F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP5 = new SliderValue(
      "Bezier P5",
      0.8F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP6 = new SliderValue(
      "Bezier P6",
      0.95F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP7 = new SliderValue(
      "Bezier P7",
      0.1F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue elasticity = new SliderValue(
      "Elasticity",
      0.3F,
      0.1F,
      1.0F,
      0.01F,
      this,
      () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get() && this.smoothMode.is(RotationUtil.smoothModes[7])
   );
   private final SliderValue dampingFactor = new SliderValue(
      "Damping Factor",
      0.5F,
      0.1F,
      1.0F,
      0.01F,
      this,
      () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get() && this.smoothMode.is(RotationUtil.smoothModes[7])
   );

   private Player target;

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.target = PlayerUtil.getTarget(this.range.getValue().floatValue());
      if (this.target != null) {
         if ((RotationUtil.getRotationDifference(this.target) <= this.fov.getValue() || this.fov.getValue() == 180.0F)
            && mc.player.getMainHandItem() != null
            && mc.player.getMainHandItem().getItem() instanceof BowItem
            && mc.player.isUsingItem()) {
            float charge = mc.player.getTicksUsingItem() / 20.0F;
            float power = Math.min(1.0F, (charge * charge + charge * 2.0F) / 3.0F);
            if (power < 0.1F) return;
            ProjectilePredictor.Prediction prediction = this.getModule(AutoProjectile.class).predictFor(
               this.target, power * ProjectilePhysics.SPEED_ARROW_FULL, ProjectilePhysics.GRAVITY_ARROW);
            if (prediction == null) return;
            float[] finalRotation = new float[]{prediction.yaw, prediction.pitch};
            if (this.customRotationSetting.get()) {
               RotationUtil.setRotation(
                  finalRotation,
                  this.smoothMode.getValue(),
                  this.moveFix.get()
                     ? (Objects.equals(this.moveFixMode.getValue(), "Silent") ? MovementCorrection.SILENT : MovementCorrection.STRICT)
                     : MovementCorrection.OFF,
                  this.minYawRotSpeed.getValue(),
                  this.maxYawRotSpeed.getValue(),
                  this.minPitchRotSpeed.getValue(),
                  this.maxPitchRotSpeed.getValue(),
                  this.bezierP0.getValue(),
                  this.bezierP1.getValue(),
                  this.bezierP2.getValue(),
                  this.bezierP3.getValue(),
                  this.bezierP4.getValue(),
                  this.bezierP5.getValue(),
                  this.bezierP6.getValue(),
                  this.bezierP7.getValue(),
                  this.elasticity.getValue(),
                  this.dampingFactor.getValue(),
                  this.smoothlyResetRotation.get()
               );
            } else {
               RotationUtil.setRotation(
                  finalRotation,
                  this.moveFix.get()
                     ? (Objects.equals(this.moveFixMode.getValue(), "Silent") ? MovementCorrection.SILENT : MovementCorrection.STRICT)
                     : MovementCorrection.OFF
               );
            }
         }
      }
   }
}
