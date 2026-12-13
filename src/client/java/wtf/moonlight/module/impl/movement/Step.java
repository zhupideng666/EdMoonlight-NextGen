// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;

import com.cubk.EventTarget;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.PostStepEvent;
import wtf.moonlight.events.player.PreStepEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "Step",
   category = Categor.Movement
)
public class Step extends Module {
   public final ListValue mode = new ListValue(
      "Mode",
      new String[]{"NCP", "NCP (Legacy)", "NCP New 1 (Legacy)", "NCP New 2 (Legacy)", "NCP Packet (Legacy)", "NCP Motion (Legacy)", "NCP Old (Legacy)", "Vulcan 2.8.6", "BlocksMC (Retro)"},
      "NCP",
      this
   );
   public final SliderValue timer = new SliderValue("Timer", 1.0F, 0.05F, 1.0F, 0.05F, this, () -> this.mode.is("NCP"));
   public final SliderValue delay = new SliderValue("Delay", 1000.0F, 0.0F, 2500.0F, 100.0F, this, () -> this.mode.is("NCP"));
  // Legacy Client Step 设置
   private final SliderValue nxHeight = new SliderValue("Height", 1.5F, 0.6F, 10.0F, 0.1F, this, this::isLegacy);
   private final SliderValue nxDelay = new SliderValue("Step Delay", 150.0F, 150.0F, 500.0F, 10.0F, this, this::isLegacy);
   private final BoolValue nxUseTimer = new BoolValue("Use Timer", true, this, this::isLegacy);
   private final double[] MOTION = new double[]{0.42, 0.75, 1.0};
   private long lastStep = 0L;
   private boolean stepped = false;
  // Legacy 状态
   private static final double[] NCP1_VALUES = new double[]{0.425, 0.821, 0.699, 0.599, 1.022, 1.372, 1.652, 1.869, 2.019, 1.919};
   private static final double[] NCP2_VALUES = new double[]{0.42, 0.7532, 1.01, 1.093, 1.015};
   private final TimerUtil nxTimer = new TimerUtil();
   private boolean isStep;
   private double stepX;
   private double stepY;
   private double stepZ;
   private int ncpNextStep;
   private boolean usedTimer;
  //  (CCBlueX) Step Vulcan286（InspectorBoat）：前方 1 格可上时起跳；每隔一次在起跳后第 2 tick
  // Y 速度 0.2468 + strafe 0.2、第 3 tick Y 清零；第 4 tick Y 速度 -0.17 压回去。台阶高度保持原版 0.6。
   private int vulcanStepCounter;
   private int vulcanTicks = -1;

   private boolean isLegacy() {
      return ModeNames.hasTag(this.mode.getValue(), ModeNames.TAG_LEGACY);
   }

   @Override
   public void onDisable() {
      mc.player.setStepHeight(0.6F);
      GameTimer.setSpeed(1.0F);
      this.lastStep = 0L;
      this.isStep = false;
      this.ncpNextStep = 0;
      this.usedTimer = false;
      this.vulcanStepCounter = 0;
      this.vulcanTicks = -1;
   }

   @EventTarget
   public void onPostStep(PostStepEvent event) {
      if (this.isLegacy()) {
         this.nightXStepConfirm(event.getHeight());
         return;
      }

      if (this.mode.getValue().equals("NCP")
         && event.getHeight() == 1.0F
         && mc.player.onGround()
         && !PlayerUtil.inLiquid()
         && !this.isEnabled(Speed.class)
         && !this.isEnabled(Scaffold.class)
         && !mc.options.keyJump.isDown()) {
         Block block = PlayerUtil.getBlock(mc.player.getX(), mc.player.getY(), mc.player.getZ());
         if (block instanceof StairBlock || block instanceof SlabBlock) {
            return;
         }

         this.lastStep = System.currentTimeMillis() + 300L;
         GameTimer.setSpeed(this.timer.getValue());

         for (double motion : this.MOTION) {
            GameTimer.setSpeed(this.timer.getValue());
            this.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(mc.player.getX(), mc.player.getY() + motion, mc.player.getZ(), false, mc.player.horizontalCollision));
         }
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (this.mode.getValue().equals("NCP")
         && mc.player.onGround()
         && !PlayerUtil.inLiquid()
         && this.isEnabled(Speed.class)
         && mc.player.horizontalCollision) {
         mc.player.jumpFromGround();
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (!this.mode.is("NCP")) {
         return;
      }

      if (this.stepped) {
         GameTimer.setSpeed(1.0F);
         mc.player.setStepHeight(0.6F);
         this.stepped = false;
      }

      if (System.currentTimeMillis() > this.lastStep && !this.isEnabled(Speed.class) && !this.isEnabled(Scaffold.class)) {
         mc.player.setStepHeight(1.0F);
         this.lastStep = 0L;
         this.stepped = true;
      }
   }

  // ================= Legacy Client Step（NCP 系列 1:1 对齐） =================

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      if (!this.isLegacy() || mc.player == null) {
         return;
      }

      mc.player.setStepHeight(0.6F);
      if (this.isEnabled(Speed.class)) {
         return;
      }

      if (this.usedTimer) {
         GameTimer.setSpeed(1.0F);
         this.usedTimer = false;
      }
   }

  /** 1.8 MoveEvent：MotionNCP 分三 tick 走完 0.42 → 0.7532 → 1.0013 的跳跃轨迹。 */
   @EventTarget
   public void onMove(MoveEvent event) {
      if (!this.mode.is("NCP Motion (Legacy)") || this.isEnabled(Speed.class)) {
         return;
      }

      if (mc.player.horizontalCollision && !mc.options.keyJump.isDown()) {
         if (mc.player.onGround() && this.couldStep()) {
            this.fakeJump();
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
            event.setY(0.41999998688698);
            this.ncpNextStep = 1;
         } else if (this.ncpNextStep == 1) {
            event.setY(0.7531999805212 - 0.41999998688698);
            this.ncpNextStep = 2;
         } else if (this.ncpNextStep == 2) {
            double yaw = MovementUtil.getDirection();
            event.setY(1.001335979112147 - 0.7531999805212);
            event.setX(-Math.sin(yaw) * 0.7);
            event.setZ(Math.cos(yaw) * 0.7);
            this.ncpNextStep = 0;
         }
      }
   }

  /** 1.8 StepEvent：地面且过了延迟才把台阶高度抬到 Height，并记下起步位置。 */
   @EventTarget
   public void onPreStep(PreStepEvent event) {
      if (!this.isLegacy() || mc.player == null) {
         return;
      }

      if (this.isEnabled(Speed.class)) {
         event.setHeight(0.6);
         return;
      }

      if (!mc.player.onGround() || !this.nxTimer.hasTimeElapsed((long) this.nxDelay.getValue().floatValue()) || this.mode.is("NCP Motion (Legacy)")) {
         event.setHeight(0.6);
         return;
      }

      double height = this.nxHeight.getValue();
      event.setHeight(height);
      this.usedTimer = true;
      if (height > 0.6) {
         this.isStep = true;
         this.stepX = mc.player.getX();
         this.stepY = mc.player.getY();
         this.stepZ = mc.player.getZ();
      }
   }

  /** 1.8 StepConfirmEvent：台阶移动已选定，rHeight = 实际抬升高度。 */
   private void nightXStepConfirm(double rHeight) {
      if (mc.player == null || !this.isStep) {
         return;
      }

      if (this.isEnabled(Speed.class)) {
         return;
      }

      if (rHeight > 0.8) {
         if (this.nxUseTimer.get() && mc.player.onGround()) {
            GameTimer.setSpeed(0.7F);
         }

         switch (this.mode.getValue()) {
            case "NCP Packet (Legacy)":
               if (rHeight > 2.019) {
                  for (double v : NCP1_VALUES) {
                     this.stepPacket(v, false);
                  }
               } else if (rHeight > 1.869) {
                  for (int i = 0; i <= 7; i++) {
                     this.stepPacket(NCP1_VALUES[i], false);
                  }
               } else if (rHeight > 1.5) {
                  for (int i = 0; i <= 6; i++) {
                     this.stepPacket(NCP1_VALUES[i], false);
                  }
               } else if (rHeight > 1.015) {
                  for (double v : NCP2_VALUES) {
                     this.stepPacket(v, false);
                  }
               } else if (rHeight > 0.875) {
                  this.stepPacket(0.41999998688698, false);
                  this.stepPacket(0.7531999805212, false);
               } else if (rHeight > 0.6) {
                  this.stepPacket(0.39, false);
                  this.stepPacket(0.6938, false);
               }

               mc.player.setDeltaMovement(0.0, mc.player.getDeltaMovement().y, 0.0);
               break;
            case "NCP New 1 (Legacy)": {
               this.fakeJump();
               BlockPos feet = mc.player.blockPosition();
               BlockPos pos = BlockPos.containing(feet.getX(), feet.getY() - 1.5, feet.getZ());
               PacketUtils.sendPacket(PacketUtils.useItemOnPacket(pos, 1, 0.0F, 0.5F + (float) Math.random() * 0.44F, 0.0F));
               this.stepPacket(0.41999998688698, false);
               this.stepPacket(0.7531999805212, false);
               this.stepPacket(1.0, true);
               this.nxTimer.reset();
               break;
            }
            case "NCP (Legacy)":
               this.fakeJump();
  // 半合法台阶（少发一个包）
               this.stepPacket(0.41999998688698, false);
               this.stepPacket(0.7531999805212, false);
               this.nxTimer.reset();
               break;
            case "NCP New 2 (Legacy)":
               this.fakeJump();
               this.stepPacket(0.41999998688698, false);
               this.stepPacket(0.7531999805212, false);
               this.stepPacket(1.0, true);
         }
      } else {
         GameTimer.setSpeed(1.0F);
      }

      this.isStep = false;
      this.stepX = 0.0;
      this.stepY = 0.0;
      this.stepZ = 0.0;
   }

  /** 1.8 onPacket：OldNCP 在台阶后的下一个 C03 上 +0.07。 */
   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre() && this.isStep && this.mode.is("NCP Old (Legacy)")) {
         event.setY(event.getY() + 0.07);
         this.isStep = false;
      }
   }

   private void stepPacket(double offset, boolean onGround) {
      PacketUtils.sendPacket(new ServerboundMovePlayerPacket.Pos(this.stepX, this.stepY + offset, this.stepZ, onGround, mc.player.horizontalCollision));
   }

  /** 1.8 fakeJump：isAirBorne + 跳跃统计，都只在客户端、不发包；26.2 没有对应物，保留调用位置。 */
   private void fakeJump() {
   }

   private boolean couldStep() {
      double yaw = MovementUtil.getDirection();
      double x = -Math.sin(yaw) * 0.4;
      double z = Math.cos(yaw) * 0.4;
      return mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(x, 1.001335979112147, z));
   }

  // Retro 2.7 Step BlocksMC：撞墙且在地上时 Y 速度 0.42（跳上去），离地第 4 tick 压成 -0.098 快速落下。台阶高度保持原版。
   private boolean retroCollided;

   @EventTarget
   public void onRetroMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null || !this.mode.is("BlocksMC (Retro)")) {
         return;
      }

      wtf.moonlight.util.player.RetroMove.update();
      if (mc.player.onGround()) {
         this.retroCollided = false;
      }

      if (mc.player.horizontalCollision) {
         if (mc.player.onGround()) {
            wtf.moonlight.util.player.RetroMove.setMotionY(0.42F);
         }

         this.retroCollided = true;
      }

      if (wtf.moonlight.util.player.RetroMove.offGroundTicks == 4 && this.retroCollided) {
         wtf.moonlight.util.player.RetroMove.setMotionY(-0.09800000190734863);
      }
   }

   @EventTarget
   public void onVulcanMoveInput(wtf.moonlight.events.player.MoveInputEvent event) {
      if (this.mode.is("Vulcan 2.8.6") && mc.player != null) {
         mc.player.setStepHeight(0.6F);
      }

      if (this.mode.is("Vulcan 2.8.6") && mc.player != null && this.vulcanTicks < 0 && canStepVulcan()) {
         event.setJumping(true);
         this.vulcanStepCounter++;
         this.vulcanTicks = 0;
      }
   }

   @EventTarget
   public void onVulcanTick(wtf.moonlight.events.player.PlayerTickEvent event) {
      if (event.getState() != wtf.moonlight.events.player.PlayerTickEvent.State.PRE || mc.player == null || this.vulcanTicks < 0) {
         return;
      }

      if (!this.mode.is("Vulcan 2.8.6")) {
         this.vulcanTicks = -1;
         return;
      }

      net.minecraft.world.phys.Vec3 m = mc.player.getDeltaMovement();
      boolean even = this.vulcanStepCounter % 2 == 0;
      switch (++this.vulcanTicks) {
         case 2 -> {
            if (even) {
               mc.player.setDeltaMovement(m.x, 0.24680001947880004, m.z);
               MovementUtil.strafe(0.2);
            }
         }
         case 3 -> {
            if (even) {
               mc.player.setDeltaMovement(m.x, 0.0, m.z);
            }
         }
         case 4 -> {
            mc.player.setDeltaMovement(m.x, -0.17, m.z);
            this.vulcanTicks = -1;
         }
         default -> {
         }
      }
   }

  /**  canStep(1.0)：贴墙在地面且不在下降，朝视线 0.1 格处有碰撞、抬高 1 格后没有。 */
   private static boolean canStepVulcan() {
      if (!mc.player.horizontalCollision || !mc.player.onGround() || mc.player.isDescending()) {
         return false;
      }

      double angle = Math.toRadians(mc.player.getYRot());
      net.minecraft.world.phys.AABB offset = mc.player.getBoundingBox().move(-Math.sin(angle) * 0.1, 0.0, Math.cos(angle) * 0.1);
      return !hasCollision(offset.move(0.0, 1.0, 0.0)) && hasCollision(offset);
   }

   private static boolean hasCollision(net.minecraft.world.phys.AABB box) {
      for (net.minecraft.world.phys.shapes.VoxelShape shape : mc.level.getBlockCollisions(mc.player, box)) {
         if (!shape.isEmpty()) {
            return true;
         }
      }

      return false;
   }
}
