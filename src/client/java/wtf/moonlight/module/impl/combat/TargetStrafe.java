package wtf.moonlight.module.impl.combat;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.input.Keys;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.events.player.JumpEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "TargetStrafe",
   category = Categor.Combat
)
public class TargetStrafe extends Module {
   public final SliderValue range = new SliderValue("Range", 1.0F, 0.1F, 6.0F, 0.1F, this);
   public final BoolValue holdJump = new BoolValue("Hold Jump", false, this);
   public final BoolValue render = new BoolValue("Render", true, this);
   public final BoolValue behind = new BoolValue("Behind", true, this);
   public float yaw;
   private boolean left;
   private boolean colliding;
   public boolean active;
   public LivingEntity target;

   @EventTarget
   @EventPriority(3)
   public void onJump(JumpEvent event) {
      if (this.target != null && this.active) {
         event.setYaw(this.yaw);
      }
   }

   @EventTarget
   @EventPriority(3)
   public void onStrafe(StrafeEvent event) {
      if (this.target != null && this.active) {
         event.setYaw(this.yaw);
      }
   }

   @EventTarget
   @EventPriority(3)
   public void onUpdate(UpdateEvent event) {
      Speed speed = this.getModule(Speed.class);
      if ((!this.holdJump.get() || Keyboard.isKeyDown(Keys.code(mc.options.keyJump)))
         && mc.options.keyUp.isDown()
         && speed != null
         && speed.isEnabled()
         && this.isEnabled(KillAura.class)
         && !this.isEnabled(Scaffold.class)) {
         this.target = this.getModule(KillAura.class).target;
         if (this.target == null) {
            this.active = false;
         } else if (speed.couldStrafe) {
            if (!mc.player.horizontalCollision && PlayerUtil.isBlockUnder(5.0, false)) {
               this.colliding = false;
            } else {
               if (!this.colliding) {
                  MovementUtil.strafe();
                  this.left = !this.left;
               }

               this.colliding = true;
            }

            this.active = true;
            float yaw;
            if (this.behind.get()) {
               yaw = this.target.getYRot() + 180.0F;
            } else {
               yaw = getYaw(mc.player, new Vec3(this.target.getX(), this.target.getY(), this.target.getZ())) + 135 * (this.left ? -1 : 1);
            }

            double range = this.range.getValue().floatValue() + Math.random() / 100.0;
            double posX = -Mth.sin((float)Math.toRadians(yaw)) * range + this.target.getX();
            double posZ = Mth.cos((float)Math.toRadians(yaw)) * range + this.target.getZ();
            yaw = getYaw(mc.player, new Vec3(posX, this.target.getY(), posZ));
            this.yaw = yaw;
         } else {
            this.active = false;
         }
      } else {
         this.active = false;
         this.target = null;
      }
   }

   public static float getYaw(Player from, Vec3 pos) {
      return from.getYRot()
         + Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(pos.z - from.getZ(), pos.x - from.getX())) - 90.0F - from.getYRot());
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (Keyboard.isKeyDown(Keys.code(mc.options.keyJump)) && this.holdJump.get() && this.active) {
         event.setJumping(false);
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (this.render.get()) {
         if (this.target == null) {
            return;
         }

         float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
         double x = Mth.lerp(partialTicks, this.target.xOld, this.target.getX());
         double y = Mth.lerp(partialTicks, this.target.yOld, this.target.getY());
         double z = Mth.lerp(partialTicks, this.target.zOld, this.target.getZ());
         double radius = this.range.getValue().floatValue();
         Draw3D.depthTest(false);
         Draw3D.circle(x, y, z, radius, 10.25F, 0xFF000000, 12);
         Draw3D.circle(x, y, z, radius, 3.0F, this.active ? 0xFF80FF80 : 0xFFFFFFFF, 12);
      }
   }
}
