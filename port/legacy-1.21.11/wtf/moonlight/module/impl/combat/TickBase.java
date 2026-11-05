package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import java.awt.Color;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.TimerManipulationEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.SimulatedPlayer;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "TickBase",
   category = Categor.Combat
)
public class TickBase extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Future", "Past"}, "Future", this);
   public final SliderValue delay = new SliderValue("Delay", 50.0F, 0.0F, 1000.0F, 50.0F, this);
   public final SliderValue minActiveRange = new SliderValue("Min Active Range", 3.0F, 0.1F, 7.0F, 0.1F, this);
   public final SliderValue maxActiveRange = new SliderValue("Max Active Range", 7.0F, 0.1F, 7.0F, 0.1F, this);
   public final SliderValue maxTick = new SliderValue("Max Ticks", 4.0F, 1.0F, 20.0F, this);
   public final BoolValue displayPredictPos = new BoolValue("Dislay Predict Pos", false, this);
   public final BoolValue check = new BoolValue("Check", false, this);
   public TimerUtil timer = new TimerUtil();
   public int skippedTick = 0;
   private long shifted;
   private long previousTime;
   public boolean working;
   private boolean firstAnimation = true;
   private final List<TickBase.PredictProcess> predictProcesses = new ArrayList<>();
   public Player target;
   private KillAura killAura;
   private static Method runTick;

   @Override
   public void onEnable() {
      this.shifted = 0L;
      this.previousTime = 0L;
      this.killAura = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
   }

   public Player getEffectiveTarget() {
      if (this.killAura != null && this.killAura.isEnabled() && this.killAura.target != null && !this.killAura.target.isRemoved()) {
         return this.killAura.target instanceof Player ? (Player)this.killAura.target : null;
      } else {
         return PlayerUtil.getTarget(this.maxActiveRange.getValue() * 3.0F);
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.target = this.getEffectiveTarget();
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue());
      if (this.mode.is("Future")) {
         if (event.getState() == MotionEvent.State.PRE) {
            return;
         }

         if (this.target == null || this.predictProcesses.isEmpty() || this.shouldStop()) {
            return;
         }

         if (this.timer.hasTimeElapsed((double)this.delay.getValue().floatValue()) && this.shouldStart()) {
            this.firstAnimation = false;

            while (this.skippedTick <= this.maxTick.getValue() && !this.shouldStop()) {
               this.skippedTick++;
               this.runExtraTick();
            }

            this.timer.reset();
         }

         this.working = false;
      }
   }

   private void runExtraTick() {
      try {
         if (runTick == null) {
            runTick = Minecraft.class.getDeclaredMethod("runTick", boolean.class);
            runTick.setAccessible(true);
         }

         runTick.invoke(mc, false);
      } catch (ReflectiveOperationException e) {
         throw new RuntimeException(e);
      }
   }

   @EventTarget
   public void onTimerManipulation(TimerManipulationEvent event) {
      if (this.mode.is("Past")) {
         LivingEntity currentTarget = this.killAura != null && this.killAura.isEnabled() ? this.killAura.target : null;
         if (!(currentTarget instanceof Player) || this.predictProcesses.isEmpty() || this.shouldStop()) {
            this.target = null;
            return;
         }

         this.target = (Player)currentTarget;
         if (this.shouldStart() && this.timer.hasTimeElapsed((double)this.delay.getValue().floatValue())) {
            this.shifted = this.shifted + (event.getTime() - this.previousTime);
         }

         if ((float)this.shifted >= this.maxTick.getValue() * 50.0F) {
            this.shifted = 0L;
            this.timer.reset();
         }

         this.previousTime = event.getTime();
         event.setTime(event.getTime() - this.shifted);
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      this.predictProcesses.clear();
      SimulatedPlayer simulatedPlayer = SimulatedPlayer.fromClientPlayer(mc.player.input);
      simulatedPlayer.rotationYaw = RotationUtil.currentRotation != null ? RotationUtil.currentRotation[0] : mc.player.getYRot();

      for (int i = 0; i < (this.skippedTick != 0 ? this.skippedTick : this.maxTick.getValue()); i++) {
         simulatedPlayer.tick();
         this.predictProcesses.add(new TickBase.PredictProcess(simulatedPlayer.getPos(), simulatedPlayer.isCollidedHorizontally));
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (this.displayPredictPos.get() && !this.predictProcesses.isEmpty()) {
         Vec3 position = this.predictProcesses.get(this.predictProcesses.size() - 1).position;
         AABB box = mc.player.getBoundingBox().inflate(0.1, 0.1, 0.1);
         AABB axis = new AABB(
            box.minX - mc.player.getX() + position.x,
            box.minY - mc.player.getY() + position.y,
            box.minZ - mc.player.getZ() + position.z,
            box.maxX - mc.player.getX() + position.x,
            box.maxY - mc.player.getY() + position.y,
            box.maxZ - mc.player.getZ() + position.z
         );
         RenderUtil.drawAxisAlignedBB(axis, false, true, new Color(50, 255, 255, 150).getRGB());
      }
   }

   public boolean shouldStart() {
      return this.killAura != null && this.killAura.isEnabled() && this.killAura.target != null
         ? this.predictProcesses.get((int)(this.maxTick.getValue() - 1.0F)).position.distanceTo(this.target.position())
               < mc.player.position().distanceTo(this.target.position())
            && MathUtil.inBetween(
               this.minActiveRange.getValue().floatValue(),
               this.maxActiveRange.getValue().floatValue(),
               this.predictProcesses.get((int)(this.maxTick.getValue() - 1.0F)).position.distanceTo(this.target.position())
            )
            && mc.player.hasLineOfSight(this.target)
            && this.target.hasLineOfSight(mc.player)
            && (RotationUtil.getRotationDifference(mc.player, this.target) <= 90.0F && this.check.get() || !this.check.get())
            && !this.predictProcesses.get((int)(this.maxTick.getValue() - 1.0F)).isCollidedHorizontally
         : false;
   }

   public boolean shouldStop() {
      return mc.player.hurtTime != 0;
   }

   public boolean handleTick() {
      if (this.mode.is("Future")) {
         if (this.working || this.skippedTick < 0) {
            return true;
         }

         if (this.isEnabled() && this.skippedTick > 0) {
            this.skippedTick--;
            return true;
         }
      }

      return false;
   }

   public boolean freezeAnim() {
      if (this.skippedTick != 0) {
         if (!this.firstAnimation) {
            this.firstAnimation = true;
            return false;
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   public static class PredictProcess {
      private final Vec3 position;
      private final boolean isCollidedHorizontally;

      public PredictProcess(Vec3 position, boolean isCollidedHorizontally) {
         this.position = position;
         this.isCollidedHorizontally = isCollidedHorizontally;
      }
   }
}
