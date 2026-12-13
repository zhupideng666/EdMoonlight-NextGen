package wtf.moonlight.module.impl.combat;

import net.minecraft.world.entity.LivingEntity;

import com.cubk.EventTarget;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.MoveMathEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.MovementUtil;

@ModuleInfo(
   name = "Critical",
   category = Categor.Combat
)
public class Critical extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Jump", "Auto Freeze", "Auto Speed", "Grim", "Packet", "NCP", "Strict", "Sentinel", "No Ground", "NCP New (Legacy)", "NCP Packet (Legacy)", "Hurt Hop (Retro)"}, "Jump", this);
   private final BoolValue predictReceive = new BoolValue("Predict Receive", false, this, () -> this.mode.is("Grim"));
   private final SliderValue stuckTick = new SliderValue("Stuck Tick", 2.0F, 0.0F, 10.0F, this, () -> this.mode.is("Grim"));
  // Legacy Client Criticals 设置
   private final SliderValue nxDelay = new SliderValue("Crit Delay", 0.0F, 0.0F, 500.0F, 10.0F, this, this::isLegacy);
   private final SliderValue nxHurtTime = new SliderValue("Hurt Time", 10.0F, 0.0F, 10.0F, 1.0F, this, this::isLegacy);
   private final wtf.moonlight.util.TimerUtil nxTimer = new wtf.moonlight.util.TimerUtil();
   private int nxAttacked;
   private boolean attacking;
   public static boolean isAttacking;
   private boolean skipTick;
   public boolean stuckEnabled;
   public static boolean stuckWorking = false;
   private static java.lang.reflect.Field positionReminder;

   private static int positionUpdateTicks() {
      try {
         if (positionReminder == null) {
            positionReminder = net.minecraft.client.player.LocalPlayer.class.getDeclaredField("positionReminder");
            positionReminder.setAccessible(true);
         }

         return positionReminder.getInt(mc.player);
      } catch (ReflectiveOperationException e) {
         return 0;
      }
   }

   @Override
   public void onEnable() {
      this.stuckEnabled = false;
      isAttacking = false;
      this.skipTick = false;
   }

   @Override
   public void onDisable() {
      isAttacking = false;
      stuckWorking = false;
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (mc.player.onGround() && event.getTargetEntity() instanceof LivingEntity entity) {
         if (entity.hurtTime == 9) {
            mc.player.crit(entity);
         }

         this.attacking = true;
      }

      isAttacking = true;
      this.sendModernCrit();
      this.sendLegacyCrit(event);
   }

   private boolean isLegacy() {
      return ModeNames.hasTag(this.mode.getValue(), ModeNames.TAG_LEGACY);
   }

  /** Legacy Client Criticals：NewNCP 每 5 次攻击补发 3 个极小偏移包；NCPPacket 每次攻击发 0.11 / 0.1100013579 / 0.0000013579。 */
   private void sendLegacyCrit(AttackEvent event) {
      if (!this.isLegacy() || !(event.getTargetEntity() instanceof LivingEntity entity)) {
         return;
      }

      if (!mc.player.onGround() || mc.player.onClimbable() || mc.player.isInWeb() || mc.player.isInWater() || mc.player.isInLava()
         || mc.player.isPassenger() || entity.hurtTime > this.nxHurtTime.getValue() || this.isEnabled(wtf.moonlight.module.impl.movement.Fly.class)
         || !this.nxTimer.hasTimeElapsed((long) this.nxDelay.getValue().floatValue())) {
         return;
      }

      if (this.mode.is("NCP New (Legacy)")) {
         if (++this.nxAttacked >= 5) {
            this.critPacket(0.00001058293536, false);
            this.critPacket(0.00000916580235, false);
            this.critPacket(0.00000010371854, false);
            this.nxAttacked = 0;
         }
      } else {
         this.critPacket(0.11, false);
         this.critPacket(0.1100013579, false);
         this.critPacket(0.0000013579, false);
      }

      this.nxTimer.reset();
   }

  /** Modern (1.21.11) Criticals 的发包模式：攻击时补发偏移位置包；Sentinel 只在空中发一个 -0.000001 的完整包。 */
   private void sendModernCrit() {
      switch (this.mode.getValue()) {
         case "NCP":
            this.critPacket(0.000000271875, false);
            this.critPacket(0.0, false);
            break;
         case "Packet":
            this.critPacket(0.0625, false);
            this.critPacket(0.0, false);
            break;
         case "Strict":
            this.critPacket(0.062600301692775, false);
            this.critPacket(0.07260029960661, false);
            this.critPacket(0.0, false);
            this.critPacket(0.0, false);
            break;
         case "Sentinel":
            if (!mc.player.onGround()) {
               this.critPacket(-0.000001, true);
            }
      }
   }

   private boolean isModernMode() {
      return this.mode.is("Packet") || this.mode.is("NCP") || this.mode.is("Strict") || this.mode.is("Sentinel") || this.mode.is("No Ground");
   }

   private void critPacket(double offset, boolean full) {
      double x = mc.player.getX();
      double y = mc.player.getY() + offset;
      double z = mc.player.getZ();
      boolean h = mc.player.horizontalCollision;
      if (!full) {
         wtf.moonlight.util.packet.PacketUtils.sendPacket(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos(x, y, z, false, h));
      } else {
         float[] rot = wtf.moonlight.util.player.RotationUtil.serverRotation;
         float yaw = rot != null && rot.length >= 2 ? rot[0] : mc.player.getYRot();
         float pitch = rot != null && rot.length >= 2 ? rot[1] : mc.player.getXRot();
         wtf.moonlight.util.packet.PacketUtils.sendPacket(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot(x, y, z, yaw, pitch, false, h));
      }
   }

  /** Modern Criticals 每个移动包都报不在地面（原版对所有模式生效，这里只对对齐来的模式生效）。 */
  // Retro 2.7 Criticals：挨打后 10 tick 内，站在整格高度时每 tick 小跳 0.027
   private int retroTick;

   @EventTarget
   public void onRetroMotion(wtf.moonlight.events.player.MotionEvent event) {
      if (!event.isPre() || mc.player == null || !this.mode.is("Hurt Hop (Retro)")) {
         return;
      }

      if (mc.player.hurtTime > 0) {
         this.retroTick = 10;
      }

      if (this.retroTick > 0 && mc.player.onGround() && mc.player.getY() % 1.0 == 0.0) {
         wtf.moonlight.util.player.RetroMove.setMotionY(0.027);
      }

      this.retroTick--;
   }

   @EventTarget
   public void onMotion(wtf.moonlight.events.player.MotionEvent event) {
      if (event.isPre() && this.isModernMode()) {
         event.setOnGround(false);
      }
   }

   @EventTarget
   public void onMoveMath(MoveMathEvent event) {
      if (this.mode.is("Grim") && isAttacking && !this.skipTick && !this.getModule(AutoGapple.class).burstsMovePackets()) {
         if (positionUpdateTicks() < this.stuckTick.getValue() && mc.player.getDeltaMovement().y < 0.0 && !mc.player.onGround() && mc.player.hurtTime < 9) {
            isAttacking = false;
            stuckWorking = true;
            mc.player.setSprinting(false);
            event.setCancelled(true);
         }
      } else {
         stuckWorking = false;
         this.skipTick = false;
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      String var2 = this.mode.getValue();
      switch (var2) {
         case "Auto Freeze":
            if (this.getModule(KillAura.class).target != null && mc.player.onGround()) {
               mc.player.jumpFromGround();
            }

            if (mc.player.fallDistance > 0.0F) {
               this.getModule(Stuck.class).setEnabled(true);
               this.stuckEnabled = true;
            }

            if (this.getModule(KillAura.class).target == null && this.stuckEnabled) {
               this.getModule(Stuck.class).setEnabled(false);
               this.stuckEnabled = false;
            }
            break;
         case "Auto Speed":
            if (this.getModule(KillAura.class).target != null) {
               if (this.isDisabled(Speed.class)) {
                  this.getModule(Speed.class).setEnabled(true);
               } else if (!MovementUtil.isMoving() && mc.player.onGround()) {
                  mc.player.jumpFromGround();
               }
            } else if (this.isEnabled(Speed.class)) {
               this.getModule(Speed.class).setEnabled(false);
            }
      }
   }

   @EventTarget
   public void onVelocity(VelocityEvent event) {
      this.skipTick = true;
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (this.mode.is("Jump") && this.attacking && mc.player.onGround()) {
         mc.player.jumpFromGround();
         this.attacking = false;
      }
   }
}
