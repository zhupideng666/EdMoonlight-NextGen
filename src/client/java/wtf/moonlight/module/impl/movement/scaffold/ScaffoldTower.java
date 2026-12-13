package wtf.moonlight.module.impl.movement.scaffold;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.RetroMove;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Tower Mode 里的 2 Tick / 3 Tick / 4 Tick / Hypixel，原样取自 Retro 2.7 Scaffold 的 tower()。
 * 只管按住跳跃时的上升速度；脚下补方块仍由 Scaffold 核心放（按住跳跃时目标层跟着脚走）。
 * 一个塔周期只从地面起步，脚下 1.5 格内没有支撑（放块失败或被推开）就停下，回到原版重力。
 */
public final class ScaffoldTower implements InstanceAccess {
   private boolean active;
   private int airTicks;
   private int towerTick = 1;
   private boolean alternate = true;
  /** 收到 S08 后倒数（Retro setback）：2 Tick 在这期间减速。 */
   private int setback;
  /** S08 在网络线程上到达，只在这里记一下，主线程的 onMotion 里再处理。 */
   private volatile boolean setbackPending;

   public static boolean handles(String mode) {
      return mode.equals("2 Tick") || mode.equals("3 Tick") || mode.equals("4 Tick") || mode.equals("Hypixel");
   }

   public void reset() {
      this.active = false;
      this.airTicks = 0;
      this.alternate = true;
      this.towerTick = 1;
   }

   public void onSetback() {
      this.setbackPending = true;
   }

   public boolean isActive() {
      return this.active;
   }

  /** MotionEvent PRE。hasBlocks = 快捷栏还有可用方块。 */
   public void onMotion(MotionEvent event, String mode, double speedSetting, boolean hasBlocks) {
      if (this.setbackPending) {
         this.setbackPending = false;
         this.setback = 40;
         this.reset();
      }

      this.setback--;
      if (!handles(mode) || !hasBlocks || !mc.options.keyJump.isDown() || mc.player.isInWater() || mc.player.isInLava()
         || mc.player.getAbilities().flying) {
         this.reset();
         return;
      }

      if (mc.player.onGround()) {
         this.active = true;
      } else if (this.active) {
         AABB box = mc.player.getBoundingBox();
         AABB support = new AABB(box.minX, box.minY - 1.5, box.minZ, box.maxX, box.minY, box.maxZ);
         if (!mc.level.getBlockCollisions(mc.player, support).iterator().hasNext()) {
            this.reset();
            return;
         }
      }

      if (!this.active) {
         return;
      }

      this.airTicks = mc.player.onGround() ? 0 : this.airTicks + 1;
      this.tower(mode, speedSetting / 10.0);
      event.setY(mc.player.getY());
   }

   private void strafe(double speed) {
  // Tower Speed 只能加速，不能把已有的水平速度压到更低
      RetroMove.strafe(Math.max(speed, MovementUtil.getSpeed()));
   }

   private static boolean belowEmpty() {
      BlockState state = mc.level.getBlockState(BlockPos.containing(mc.player.getX(), mc.player.getY() - 1.0, mc.player.getZ()));
      return state.isAir() || state.liquid();
   }

   private void tower(String mode, double baseSpeed) {
      double yMod = mc.player.getY() - Math.floor(mc.player.getY());
      switch (mode) {
         case "4 Tick" -> {
            if (mc.player.onGround()) {
               this.strafe(baseSpeed);
               RetroMove.setMotionY(0.42);
            } else if (this.airTicks == 3) {
               if (!belowEmpty()) {
                  RetroMove.setMotionY(yMod);
                  this.towerTick = 0;
               } else {
                  this.towerTick = 1;
               }
            } else if (this.airTicks == 4 && this.towerTick == 1) {
               RetroMove.addMotionY(-0.07);
            }
         }
         case "3 Tick" -> {
            double speed = baseSpeed * (RetroMove.speedPotion() ? 1.25 : 1.0);
            if (Math.round(yMod * 100.0) != 0L) {
               if (yMod < 0.1 && !mc.player.onGround()) {
                  mc.player.setPos(mc.player.getX(), Math.floor(mc.player.getY()), mc.player.getZ());
               }
            } else if (this.alternate ? this.towerTick >= 3 : this.towerTick > 3) {
               mc.player.setPos(mc.player.getX(), Math.floor(mc.player.getY()), mc.player.getZ());
               RetroMove.setMotionY(0.42F);
               this.strafe(speed);
               this.towerTick = 0;
               this.alternate = !this.alternate;
            } else {
               RetroMove.setMotionY(0.05);
               this.strafe(speed);
            }

            if (mc.player.onGround()) {
               this.strafe(speed);
            }

            RetroMove.strafe();
            this.towerTick++;
         }
         case "2 Tick" -> {
            double speed = baseSpeed * (RetroMove.speedPotion() ? 1.332 : 1.0);
            if (this.towerTick > 5 && RetroMove.motionY() > 0.0 && this.setback < 0) {
               speed *= 1.081;
            }
            if (this.setback >= 0) {
               speed *= 0.9;
            }

            if (Math.round(yMod * 100.0) == 0L || yMod < 0.1 && !mc.player.onGround()) {
               mc.player.setPos(mc.player.getX(), Math.floor(mc.player.getY()), mc.player.getZ());
               RetroMove.setMotionY(0.42F);
            }

            if (MovementUtil.isMoving()) {
               this.towerTick++;
               this.strafe(speed);
            } else {
               this.towerTick = 0;
               RetroMove.strafeAlways(0.0);
            }
         }
         case "Hypixel" -> {
            if (!mc.player.onGround()) {
               if (this.towerTick == 1) {
                  RetroMove.setMotionY(0.33F);
               }
               if (this.towerTick == 2) {
                  RetroMove.setMotionY(1.0 - yMod);
               }
               if (this.towerTick == 3) {
                  RetroMove.setMotionY(0.41965);
                  this.strafe(0.195 + Math.random() * 5.0E-5);
                  this.towerTick = 0;
               }
               this.towerTick++;
            } else {
               this.towerTick = 1;
            }
         }
         default -> {
         }
      }
   }
}
