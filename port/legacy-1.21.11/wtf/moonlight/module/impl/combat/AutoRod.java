package wtf.moonlight.module.impl.combat;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;

import com.cubk.EventTarget;
import java.util.Objects;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "AutoRod",
   category = Categor.Combat
)
public class AutoRod extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Silent", "Always"}, "Silent", this);
   private final SliderValue fov = new SliderValue("FOV", 180.0F, 1.0F, 180.0F, this);
   private final SliderValue range = new SliderValue("Range", 8.0F, 1.0F, 20.0F, 1.0F, this);
   private final SliderValue delay = new SliderValue("Delay", 100.0F, 0.0F, 2000.0F, 25.0F, this);
   private final SliderValue predictSize = new SliderValue("Predict Size", 2.0F, 0.1F, 5.0F, 0.1F, this);
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this);
   private final ListValue smoothMode = new ListValue(
      "Rotations Smooth", RotationUtil.smoothModes, RotationUtil.smoothModes[0], this, this.customRotationSetting::get
   );
   private final SliderValue minYawRotSpeed = new SliderValue("Min Yaw Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue minPitchRotSpeed = new SliderValue("Min Pitch Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxYawRotSpeed = new SliderValue("Max Yaw Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxPitchRotSpeed = new SliderValue("Max Pitch Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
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
   public final BoolValue smoothlyResetRotation = new BoolValue("Smoothly Reset Rotation", true, this, this.customRotationSetting::get);
   private final BoolValue moveFix = new BoolValue("Move Fix", true, this);
   public final ListValue moveFixMode = new ListValue("Move Fix Mode", new String[]{"Silent", "Strict"}, "Silent", this);
   private final TimerUtil delayTimer = new TimerUtil();
   private boolean projectileInUse;
   private int switchBack;
   private Player target;
   private boolean wasThrowing;

   @Override
   public void onDisable() {
      SpoofSlotComponent.stopSpoofing(this);
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      boolean usingProjectile = mc.player.isUsingItem()
            && !mc.player.getMainHandItem().isEmpty()
            && mc.player.getMainHandItem().getItem() instanceof FishingRodItem
         || this.projectileInUse;
      this.target = PlayerUtil.getTarget(this.range.getValue().floatValue());
      if (this.target != null && !this.getModule(Scaffold.class).isEnabled()
         && this.getModule(KillAura.class).target == null
         && !this.isEnabled(Stuck.class)
         && mc.player.hasLineOfSight(this.target)
         && !mc.player.isUsingItem()
         && RenderUtil.isBBInFrustum(this.target.getBoundingBox())) {
         if (RotationUtil.getRotationDifference(this.target) <= this.fov.getValue() || this.fov.getValue() == 180.0F) {
            if (this.mode.is("Always") && this.findRod() != -1) {
               this.rotate();
            }

            if (usingProjectile) {
               if (mc.player.fishing != null) {
                  this.restoreSlotOrStopUsing();
                  this.projectileInUse = false;
               }
            } else {
               if (!(mc.player.getMainHandItem().getItem() instanceof FishingRodItem)) {
                  int projectile = this.findRod();
                  if (projectile == -1) {
                     return;
                  }

                  this.switchBack = mc.player.getInventory().getSelectedSlot();
                  SpoofSlotComponent.startSpoofing(this, projectile - 36);
               }

               this.useRod();
               this.wasThrowing = true;
            }
         }

         if (mc.player.fishing != null && this.wasThrowing) {
            this.restoreSlotOrStopUsing();
            this.projectileInUse = false;
            this.wasThrowing = false;
         }
      }
   }

   private void restoreSlotOrStopUsing() {
      if (this.switchBack != -1 && mc.player.getInventory().getSelectedSlot() != this.switchBack) {
         mc.player.getInventory().setSelectedSlot(this.switchBack);
         this.sendPacket(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(this.switchBack));
      } else {
         mc.player.stopUsingItem();
      }

      SpoofSlotComponent.stopSpoofing(this);
      this.switchBack = -1;
   }

   private int findRod() {
      for (int i = 36; i < 45; i++) {
         ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
         if (!stack.isEmpty() && stack.getItem() instanceof FishingRodItem) {
            return i;
         }
      }

      return -1;
   }

   private void useRod() {
      int projectile = this.findRod();
      if (projectile == -1) {
         return;
      }

      if (this.mode.is("Silent")) {
         this.rotate();
      }

      if (this.delayTimer.hasTimeElapsed(this.delay.getValue().longValue())) {
         mc.player.getInventory().setSelectedSlot(projectile - 36);
         mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
         this.projectileInUse = true;
         this.delayTimer.reset();
      }
   }

   private void rotate() {
      float[] finalRotation = RotationUtil.faceTrajectory(this.target, true, this.predictSize.getValue(), 0.03F, 2.0F);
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
