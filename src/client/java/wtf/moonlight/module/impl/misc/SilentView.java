// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import wtf.moonlight.events.player.LookEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "SilentView",
   category = Categor.Misc
)
public class SilentView extends Module {
   public final BoolValue body = new BoolValue("Render Body", true, this);
   public final BoolValue realistic = new BoolValue("Realistic", true, this, this.body::get);
  /** 本地模型每 tick 最多转多少度：头/身的跟随与回位都按这个速度缓动，不再瞬间拍过去。 */
   public final SliderValue turnSpeed = new SliderValue("Turn Speed", 30.0F, 5.0F, 90.0F, 5.0F, this, this.realistic::get);
   public final BoolValue fixAim = new BoolValue("Fix Aim", true, this);
   private final BoolValue aimPoint = new BoolValue("Aim Point", false, this, this.fixAim::get);
   private final SliderValue dotSize = new SliderValue("Size", 0.1F, 0.05F, 0.2F, 0.05F, this, () -> this.aimPoint.canDisplay() && this.aimPoint.get());
   public double x;
   public double y;
   public double z = 0.0;
   public double prevX;
   public double prevY;
   public double prevZ = 0.0;

   @EventTarget
   @EventPriority(-1)
   public void onLook(LookEvent event) {
      if (this.fixAim.get()) {
         float[] current = wtf.moonlight.util.player.RotationUtil.currentRotation;
         if (current != null && current.length >= 2) {
  // 静默转头本身的朝向：模型头不再承载它（Scaffold/自救的转头不再画在本地模型上）
            float[] previous = wtf.moonlight.util.player.RotationUtil.previousRotation;
            float[] from = previous != null && previous.length >= 2 ? previous : current;
            event.prevYaw = from[0];
            event.prevPitch = from[1];
            event.yaw = current[0];
            event.pitch = current[1];
            return;
         }
         event.prevPitch = mc.player.ed().prevRotationPitchHead;
         event.prevYaw = mc.player.yHeadRotO;
         event.yaw = mc.player.yHeadRot;
         event.pitch = mc.player.ed().rotationPitchHead;
      }
   }

   @EventTarget
   @EventPriority(0)
   public void onRender3D(Render3DEvent event) {
      if (this.aimPoint.canDisplay() && this.aimPoint.get()) {
         double distance = mc.hitResult.getLocation().distanceTo(mc.player.getEyePosition());
         Vec3 vec31 = mc.player.getViewVector(event.partialTicks());
         Vec3 vec32 = mc.player.getEyePosition(event.partialTicks()).add(vec31.x * distance, vec31.y * distance, vec31.z * distance);
         this.prevX = this.x;
         this.prevY = this.y;
         this.prevZ = this.z;
         this.x = vec32.x;
         this.y = vec32.y;
         this.z = vec32.z;
         Vec3 vec = new Vec3(
            MathUtil.interpolate(this.prevX, this.x, event.partialTicks()),
            MathUtil.interpolate(this.prevY, this.y, event.partialTicks()),
            MathUtil.interpolate(this.prevZ, this.z, event.partialTicks())
         );
         double x = mc.player.xo + (mc.player.getX() - mc.player.xo) * event.partialTicks();
         double y = mc.player.yo + (mc.player.getY() - mc.player.yo) * event.partialTicks();
         double z = mc.player.zo + (mc.player.getZ() - mc.player.zo) * event.partialTicks();
         double d = this.dotSize.getValue() / 2.0F;
         AABB target = new AABB(vec.x - d, vec.y - d, vec.z - d, vec.x + d, vec.y + d, vec.z + d);
         AABB axis = new AABB(target.minX - x, target.minY - y, target.minZ - z, target.maxX - x, target.maxY - y, target.maxZ - z);
         RenderUtil.drawAxisAlignedBB(axis, true, this.getModule(Interface.class).color());
      }
   }
}
