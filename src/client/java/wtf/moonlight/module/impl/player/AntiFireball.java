package wtf.moonlight.module.impl.player;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;

import com.cubk.EventTarget;
import net.minecraft.world.item.FireChargeItem;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "AntiFireball",
   category = Categor.Player
)
public class AntiFireball extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   private final SliderValue aps = new SliderValue("Aps", 9.0F, 1.0F, 20.0F, this);
   public final SliderValue range = new SliderValue("Range", 6.0F, 2.0F, 6.0F, 0.1F, this);
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this);

  // ---- Rotation ----
   private final LabelValue groupRotation = this.group("Rotation");
   private final ListValue smoothMode = new ListValue(
      "Rotation Smoothing", RotationUtil.smoothModes, RotationUtil.smoothModes[0], this, this.customRotationSetting::get
   );
   public final BoolValue smoothlyResetRotation = new BoolValue("Smoothly Reset Rotation", true, this, this.customRotationSetting::get);
   private final BoolValue moveFix = new BoolValue("Move Fix", false, this);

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

   private final TimerUtil attackTimer = new TimerUtil();

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (!this.isEnabled(LongJump.class) && !this.isEnabled(Scaffold.class) && !(mc.player.getMainHandItem().getItem() instanceof FireChargeItem)) {
         for (Entity entity : mc.level.entitiesForRendering()) {
  // 1.8 EntityFireball (large/small fireball, wither skull)
            if (entity instanceof AbstractHurtingProjectile
               && entity.distanceTo(mc.player) < this.range.getValue()
               && this.isEnabled(LongJump.class)
               && this.attackTimer.hasTimeElapsed((long)(1000.0F / (this.aps.getValue() + 2.0F)))) {
               float[] finalRotation = RotationUtil.getAngles(entity);
               if (this.customRotationSetting.get()) {
                  RotationUtil.setRotation(
                     finalRotation,
                     this.smoothMode.getValue(),
                     this.moveFix.get() ? MovementCorrection.SILENT : MovementCorrection.OFF,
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
                  RotationUtil.setRotation(finalRotation, this.moveFix.get() ? MovementCorrection.SILENT : MovementCorrection.OFF);
               }

  // 1.8 ViaMCP AttackOrder.sendFixedAttack: swing order depends on server version
               PlayerUtil.attack(entity, true);
               this.attackTimer.reset();
            }
         }
      }
   }
}
