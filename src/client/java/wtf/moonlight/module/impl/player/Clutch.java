package wtf.moonlight.module.impl.player;
import net.minecraft.world.InteractionHand;
import wtf.moonlight.util.packet.PacketUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import org.joml.Vector2f;
import wtf.moonlight.component.BadPacketsComponent;
import wtf.moonlight.component.FallDistanceComponent;
import wtf.moonlight.component.StuckComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.Workers;
import wtf.moonlight.util.player.EnumFacingOffset;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.ProjectileUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.vector.Vector3d;

/**
 * 统一自救模块（原 Clutch + AutoPearl 合并）：
 * <ul>
 *  <li>方块自救（Clutch）：坠落中向最近的支撑面静默转头并放置方块。
 *  整合了「本世纪最强无敌自救」的思路：落点预测（Predict Ticks）、每次坠落的放置上限、放置后停止移动输入、自动触发模式。</li>
 *  <li>珍珠自救（原 AutoPearl）：虚空上空坠落、方块自救无可用落点时，冻结（Stuck）后用模拟退火算出投掷角，
 *  静默旋转 + 静默切槽投出珍珠；客户端视角与手持槽位都不变。</li>
 * </ul>
 * 选择顺序：方块自救有可放置目标时优先方块（不消耗珍珠）；方块不可用（没方块 / 够不着支撑面 / 超出放置上限）
 * 且满足虚空条件时才降级到珍珠；两者由同一状态机互斥，不会同 tick 抢旋转/槽位。
 */
@ModuleInfo(
   name = "Clutch",
   category = Categor.Player
)
public class Clutch extends Module {
  // ---- 方块自救 ----
   private final BoolValue block = new BoolValue("Block", true, this);
   private final ListValue trigger = new ListValue("Trigger", new String[]{"Sneak", "Auto"}, "Sneak", this, this.block::get);
   private final RangeValue rotationSpeed = new RangeValue("Rotation Speed", 5.0F, 10.0F, 0.0F, 10.0F, 1.0F, this, this.block::get);
   private final RangeValue placeDelay = new RangeValue("Place Delay", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, this, this.block::get);
   private final SliderValue predictTicks = new SliderValue("Predict Ticks", 0.0F, 0.0F, 5.0F, 1.0F, this, this.block::get);
   private final SliderValue maxPlaces = new SliderValue("Max Places", 8.0F, 1.0F, 20.0F, 1.0F, this, this.block::get);
   private final BoolValue stopMove = new BoolValue("Stop Move", true, this, this.block::get);
  // ---- 珍珠自救（原 AutoPearl）----
   private final BoolValue pearl = new BoolValue("Pearl", true, this);
   private final SliderValue pearlFallDistance = new SliderValue("Pearl Fall Distance", 10.0F, 3.0F, 30.0F, 1.0F, this, this.pearl::get);

  /** 模拟退火最低可接受的落点评分：低于此值说明所有采样方向都落不到实体方块上，不浪费珍珠。 */
   private static final double MIN_PEARL_ENERGY = 0.1;
  /** 计算超过该 tick 数先通知 job 收敛，再超过 PEARL_CALC_ABORT_TICKS 直接放弃。 */
   private static final int PEARL_CALC_STOP_TICKS = 25;
   private static final int PEARL_CALC_ABORT_TICKS = 40;
  /** 珍珠投出后等待 S08 传送的最长 tick 数（珍珠打空 / 被吞时解除冻结，避免永久卡住）。 */
   private static final int PEARL_LAND_TIMEOUT_TICKS = 100;
  /** 方块自救一直有目标但连续这么多 tick 没放上（贴墙下落、转不到面等），允许珍珠接管。 */
   private static final int BLOCK_STALL_TICKS = 10;

   private enum PearlState {
      IDLE,
  /** 已决定扔珍珠，等本 tick 位置包发出后（MotionEvent POST）再冻结，保证冻结位置 = 服务器位置。 */
      PENDING_FREEZE,
      CALCULATING,
      THROWN
   }

   private Vec3 targetBlock;
   private EnumFacingOffset enumFacing;
   private BlockPos blockFace;
   private float targetYaw;
   private float targetPitch;
   private int ticksOnAir;
   private int toggle;
   private int slot = -1;
  /** 服务器当前被我们静默切到的槽位；-1 表示服务器手持 = 客户端 currentItem（没有在欺骗）。 */
   private int spoofedSlot = -1;
  /** 本次坠落已成功放置的方块数（落地清零）。 */
   private int placedThisFall;
  /** 方块自救有目标却没放成功的连续 tick 数。 */
   private int stallTicks;
   private PearlState pearlState = PearlState.IDLE;
   private boolean pearlAttempted;
   private int pearlSlot = -1;
   private int pearlTicks;
   private PearlJob pearlJob;
   private Future<PearlSolution> pearlFuture;
   private static boolean working = false;
   private static boolean clutching = false;

   @Override
   public void onEnable() {
      this.targetYaw = mc.player.getYRot() - 180.0F;
      this.targetPitch = 90.0F;
      this.targetBlock = null;
      this.enumFacing = null;
      this.blockFace = null;
      this.ticksOnAir = 0;
      this.toggle = 0;
      this.slot = -1;
      this.spoofedSlot = -1;
      this.placedThisFall = 0;
      this.resetPearl();
      this.pearlAttempted = false;
      working = false;
      clutching = false;
   }

   @Override
   public void onDisable() {
      if (this.pearlState != PearlState.IDLE && this.isEnabled(Stuck.class)) {
         this.getModule(Stuck.class).setEnabled(false);
      }

      this.resetPearl();
      this.stopWorking();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
  // 换世界：Stuck 会自己关闭；新的 MultiPlayerGameMode 槽位重新同步，旧欺骗状态作废
      this.resetPearl();
      this.pearlAttempted = false;
      this.spoofedSlot = -1;
      this.placedThisFall = 0;
      working = false;
      clutching = false;
      this.targetBlock = null;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
  // 走事件管线的 C09（玩家滚轮 / MultiPlayerGameMode.syncCurrentPlayItem / 其他模块）会覆盖服务器手持，
  // 据此更新欺骗状态，下一次 spoofSlot 才会重新发包，而不是以为服务器还拿着方块/珍珠。
      if (event.getState() == PacketEvent.State.OUTGOING && event.getPacket() instanceof ServerboundSetCarriedItemPacket packet) {
         this.spoofedSlot = packet.getSlot() == mc.player.getInventory().getSelectedSlot() ? -1 : packet.getSlot();
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player.onGround()) {
         this.placedThisFall = 0;
         if (this.pearlState == PearlState.IDLE) {
            this.pearlAttempted = false;
         }
      }

  // 珍珠流程进行中：方块自救让位（释放方块槽、不转头不放置），但对外仍报告 working，
  // 让 KillAura / Scaffold / AutoProjectile / InvManager / ChestStealer / AutoGapple 不去抢旋转和手持槽位。
      if (this.pearlState != PearlState.IDLE) {
         working = true;
         clutching = false;
         this.targetBlock = null;
         this.updatePearl();
         return;
      }

      if (mc.player.ed().ticksSinceTeleport <= 15 || mc.player.tickCount <= 50 || BadPacketsComponent.bad()) {
         this.stopWorking();
         return;
      }

      if (this.block.get() && !this.isEnabled(Scaffold.class)) {
         this.updateBlockClutch();
      } else {
         this.stopWorking();
      }

  // 方块自救本 tick 找到了可放置目标就不扔珍珠；否则（没方块 / 够不着 / 超出上限 / 未按潜行）满足虚空条件时降级到珍珠
      if ((!clutching || this.stallTicks > BLOCK_STALL_TICKS) && this.shouldPearl()) {
         this.startPearl();
      }
   }

   private void updateBlockClutch() {
      boolean triggerHeld = this.trigger.is("Sneak") ? mc.options.keyShift.isDown() : true;
      if (!triggerHeld) {
         this.stopWorking();
         return;
      }

      boolean falling = mc.player.ed().offGroundTicks > 3 && !PlayerUtil.isBlockUnder(10);
  // Auto：只在真正下落时触发（被击退上抛的上升段不提前转头）；Sneak 保持原  行为
      if (falling && (this.trigger.is("Sneak") || mc.player.getDeltaMovement().y < 0.0)) {
         this.toggle = 10;
      }

      if (this.toggle-- < 0 || this.placedThisFall >= this.maxPlaces.getValue().intValue()) {
         this.stopWorking();
         return;
      }

      this.slot = InventoryUtil.pickHotarBlock(false);
      if (this.slot == -1) {
         this.stopWorking();
         return;
      }

  // 脚下是空气才累计 ticksOnAir，用于 Place Delay 判断
      if (mc.level.getBlockState(wtf.moonlight.core.ext.BlockPosExt.of(mc.player).below()).canBeReplaced()) {
         this.ticksOnAir++;
      } else {
         this.ticksOnAir = 0;
      }

  // 落点预测：按当前速度外推 N tick，优先选择预测落脚点附近的放置格（距离过滤仍以当前位置为准，保证可达）
      int predict = this.predictTicks.getValue().intValue();
      double offsetX = mc.player.getDeltaMovement().x * predict;
      double offsetZ = mc.player.getDeltaMovement().z * predict;
      double offsetY = predict > 0 ? MovementUtil.predictedSumMotion(mc.player.getDeltaMovement().y, predict - 1) : 0.0;
      this.targetBlock = PlayerUtil.getPlacePossibility(offsetX, offsetY, offsetZ);
      if (this.targetBlock == null) {
         this.stopWorking();
         return;
      }

      this.enumFacing = PlayerUtil.getEnumFacing(this.targetBlock);
      if (this.enumFacing == null) {
         this.stopWorking();
         return;
      }

  // 有目标才进入工作状态：此前（没方块 / 无落点）不占用旋转，也给珍珠自救让路
      working = true;
      clutching = true;
  // 等价于  Slot.setSlot(SlotUtil.findBlock()) 的静默切槽：服务器手持切到方块槽，客户端视觉槽位不变。
  // 只在槽位变化时发 C09（之前每 tick 重复发同一槽位，会触发 BadPackets 重复切槽检测）。
      this.spoofSlot(this.slot);
      this.stallTicks++;
      BlockPos position = BlockPos.containing(this.targetBlock.x, this.targetBlock.y, this.targetBlock.z);
      Vec3 offset = this.enumFacing.getOffset();
      this.blockFace = position.add(offset.x, offset.y, offset.z);
      this.calculateRotations();
      if (!BadPacketsComponent.bad(false, true, false, false, true)
         && this.ticksOnAir > MathUtil.getRandom((int)this.placeDelay.getLow(), (int)this.placeDelay.getHigh())
         && this.overBlock(this.currentRotation(), this.enumFacing.getEnumFacing(), this.blockFace, true)) {
         float[] rotation = this.currentRotation();
         HitResult ray = mc.player.rayTraceCustom(mc.player.blockInteractionRange(), rotation[0], rotation[1]);
         ItemStack stack = mc.player.getInventory().getItem(this.slot);
         if (ray != null && this.rightClickWithStack(stack, this.blockFace, this.enumFacing.getEnumFacing(), ray.getLocation())) {
            this.sendPacket(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
            this.placedThisFall++;
            this.stallTicks = 0;
            this.debug("block placed (" + this.placedThisFall + "/" + this.maxPlaces.getValue().intValue() + ") at " + this.blockFace + " " + this.enumFacing.getEnumFacing());
         }

         mc.rightClickDelay = 0;
         this.ticksOnAir = 0;
         if (stack != null && stack.getCount() == 0) {
            mc.player.getInventory().setItem(this.slot, ItemStack.EMPTY);
         }
      } else if (Math.random() > 0.92 && mc.rightClickDelay <= 0) {
         this.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
         mc.rightClickDelay = 0;
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
  // 本次坠落已经垫上方块：停掉水平输入，避免惯性/按键把自己带出刚放的方块边缘
      if (this.stopMove.get() && this.placedThisFall > 0 && !mc.player.onGround()) {
         event.setForward(0.0F);
         event.setStrafe(0.0F);
      }
   }

  // ================= 珍珠自救 =================

   private boolean shouldPearl() {
      return this.pearl.get()
         && !this.pearlAttempted
         && !this.isFlying()
         && !mc.player.onGround()
         && mc.player.getDeltaMovement().y < 0.0
         && FallDistanceComponent.distance > this.pearlFallDistance.getValue()
         && !PlayerUtil.isBlockUnder(30.0, true)
         && PlayerUtil.isOverVoid()
         && PlayerUtil.isOverVoid(
            mc.player.getX() + mc.player.getDeltaMovement().x * 7.0,
            mc.player.getY() + MovementUtil.predictedSumMotion(mc.player.getDeltaMovement().y, 7),
            mc.player.getZ() + mc.player.getDeltaMovement().z * 7.0
         );
   }

  /**
  * Fly 开着且真的在飞时不扔珍珠。Grim 3 只在空中发 1.9+ START_FALL_FLYING，本地照常下落，不算在飞；
  * 之前直接判 Fly 开关，常驻开 Grim 3 Fly 时珍珠自救永远不触发。
  */
   private boolean isFlying() {
      Fly fly = this.getModule(Fly.class);
      return fly != null && fly.isEnabled() && !fly.mode.is("Grim 3");
   }

   private void startPearl() {
  // 每次坠落只尝试一次（落地才重置），无论成功与否，避免重复扔珍珠
      this.pearlAttempted = true;
      FallDistanceComponent.distance = 0.0F;
      this.pearlSlot = this.findPearl();
      if (this.pearlSlot == -1) {
         this.debug("pearl: no ender pearl in hotbar, skipped");
         return;
      }

      this.stopWorking();
      working = true;
      this.pearlState = PearlState.PENDING_FREEZE;
      this.debug("pearl: triggered, slot " + this.pearlSlot + ", freezing after this tick's position packet");
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
  // POST：本 tick 的 C03 已经发出，此时冻结的位置正好是服务器认为的位置，也是珍珠的出手点
      if (event.isPost() && this.pearlState == PearlState.PENDING_FREEZE) {
         this.getModule(Stuck.class).setEnabled(true);
         this.pearlJob = new PearlJob(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getEyeHeight());
         this.pearlFuture = Workers.Default.submit(this.pearlJob);
         this.pearlTicks = 0;
         this.pearlState = PearlState.CALCULATING;
      }
   }

   private void updatePearl() {
      this.pearlTicks++;
      switch (this.pearlState) {
         case PENDING_FREEZE:
  // MotionEvent PRE 被别的模块取消时不会有 POST，别一直卡在这里占着 working
            if (this.pearlTicks > 2) {
               this.debug("pearl: no post-motion to freeze on, aborted");
               this.finishPearl();
            }
            break;
         case CALCULATING:
            if (!this.isEnabled(Stuck.class)) {
               this.debug("pearl: freeze released externally during calculation, aborted");
               this.finishPearl();
               return;
            }

            if (this.pearlFuture.isDone()) {
               PearlSolution solution = null;

               try {
                  solution = this.pearlFuture.get();
               } catch (InterruptedException | ExecutionException e) {
                  this.debug("pearl: calculation failed: " + e.getCause());
               }

               if (solution == null || solution.energy < MIN_PEARL_ENERGY) {
                  this.debug("pearl: no landing found" + (solution != null ? " (energy " + String.format("%.3f", solution.energy) + ")" : "") + ", unfreezing");
                  this.getModule(Stuck.class).setEnabled(false);
                  this.finishPearl();
                  return;
               }

               this.debug(
                  String.format(
                     "pearl: solved yaw %.1f pitch %.1f energy %.3f, %d iterations in %dms",
                     solution.yaw,
                     solution.pitch,
                     solution.energy,
                     solution.iterations,
                     solution.timeMs
                  )
               );
               if (!this.throwPearl(solution)) {
                  this.getModule(Stuck.class).setEnabled(false);
                  this.finishPearl();
                  return;
               }

               this.pearlTicks = 0;
               this.pearlState = PearlState.THROWN;
            } else if (this.pearlTicks > PEARL_CALC_ABORT_TICKS) {
               this.debug("pearl: calculation timed out, unfreezing");
               this.pearlFuture.cancel(true);
               this.getModule(Stuck.class).setEnabled(false);
               this.finishPearl();
            } else if (this.pearlTicks > PEARL_CALC_STOP_TICKS) {
               this.pearlJob.stop = true;
            }
            break;
         case THROWN:
  // 投掷后的下一 tick 才把服务器手持切回来，避免同 tick C09-C08-C09
            this.releaseSlot();
            if (!this.isEnabled(Stuck.class)) {
  // Stuck 收到 S08（珍珠传送）后自行关闭
               this.debug("pearl: teleported");
               this.finishPearl();
            } else if (this.pearlTicks > PEARL_LAND_TIMEOUT_TICKS) {
               this.debug("pearl: no teleport after " + PEARL_LAND_TIMEOUT_TICKS + " ticks, unfreezing");
               this.getModule(Stuck.class).setEnabled(false);
               this.finishPearl();
            }
            break;
         default:
            this.finishPearl();
      }
   }

  /**
  * 静默投掷：只向服务器发送旋转（C05）+ 静默切槽（C09）+ 使用（C08），不改 rotationYaw/rotationPitch 和 currentItem。
  * 冻结期间 StuckComponent 会取消常规 C03，所以旋转必须自己发；发出后同步 RotationUtil.serverRotation
  * 与 StuckComponent.rotation，保证后续 GCD 计算基准一致、Stuck 不会补发重复的 C05。
  */
   private boolean throwPearl(PearlSolution solution) {
      ItemStack stack = mc.player.getInventory().getItem(this.pearlSlot);
      if (stack == null || !(stack.getItem() instanceof EnderpearlItem)) {
         this.pearlSlot = this.findPearl();
         if (this.pearlSlot == -1) {
            this.debug("pearl: pearl disappeared from hotbar before throw");
            return false;
         }

         stack = mc.player.getInventory().getItem(this.pearlSlot);
      }

      float[] base = RotationUtil.serverRotation.length == 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      float[] rotation = RotationUtil.applyGCDFix(base, new float[]{solution.yaw, Math.max(-90.0F, Math.min(90.0F, solution.pitch))});
      this.sendPacketNoEvent(new ServerboundMovePlayerPacket.Rot(rotation[0], rotation[1], mc.player.onGround(), mc.player.horizontalCollision));
      StuckComponent.rotation = new org.joml.Vector2f(rotation[0], rotation[1]);
      this.spoofSlot(this.pearlSlot);
      this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
      this.debug(String.format("pearl: thrown silently at %.1f / %.1f", rotation[0], rotation[1]));
      return true;
   }

   private int findPearl() {
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack != null && stack.getItem() instanceof EnderpearlItem) {
            return i;
         }
      }

      return -1;
   }

   private void finishPearl() {
      this.resetPearl();
      this.releaseSlot();
      working = false;
   }

   private void resetPearl() {
      if (this.pearlJob != null) {
         this.pearlJob.stop = true;
      }

      if (this.pearlFuture != null && !this.pearlFuture.isDone()) {
         this.pearlFuture.cancel(true);
      }

      this.pearlJob = null;
      this.pearlFuture = null;
      this.pearlState = PearlState.IDLE;
      this.pearlSlot = -1;
      this.pearlTicks = 0;
   }

  // ================= 旋转 / 槽位工具 =================

   public void calculateRotations() {
      if (this.ticksOnAir > 0 && !this.overBlock(this.currentRotation(), this.enumFacing.getEnumFacing(), this.blockFace, true)) {
         this.getRotations();
      }

  //  内部把 0~10 的速度换算成 0~360°/tick 的限幅直线转动；
  // 这里改用 Moonlight RotationUtil 自带的 Slerp 平滑（speed/180 为每 tick 比例，不会过冲），
  // 把 0~10 映射到 0~180°/tick 的等效域。旋转走 RotationUtil 统一管线（静默：只改发包，不改本地视角）。
      float minSpeed = this.rotationSpeed.getLow() * 18.0F;
      float maxSpeed = this.rotationSpeed.getHigh() * 18.0F;
      if (maxSpeed > 0.0F) {
         RotationUtil.setRotation(
            new float[]{this.targetYaw, this.targetPitch},
            "Slerp",
            MovementCorrection.SILENT,
            minSpeed,
            maxSpeed,
            minSpeed,
            maxSpeed,
            0.0F,
            0.0F,
            0.0F,
            0.0F,
            0.0F,
            0.0F,
            0.0F,
            0.0F,
            0.0F,
            0.0F,
            false
         );
      }
   }

   public void getRotations() {
      double difference = mc.player.getY() + mc.player.getEyeHeight() - this.targetBlock.y - 0.1 - Math.random() * 0.8;

      for (int offset = -180; offset <= 180; offset += 45) {
         mc.player.setPos(mc.player.getX(), mc.player.getY() - difference, mc.player.getZ());
         HitResult movingObjectPosition = mc.player.rayTraceCustom(4.5, mc.player.getYRot() + offset, 0.0F);
         mc.player.setPos(mc.player.getX(), mc.player.getY() + difference, mc.player.getZ());
         if (movingObjectPosition != null
            && this.blockFace.equals(movingObjectPosition.getBlockPos())
            && this.enumFacing.getEnumFacing() == movingObjectPosition.getDirection()) {
            Vector2f rotations = RotationUtil.calculate(movingObjectPosition.getLocation());
            this.targetYaw = rotations.x;
            this.targetPitch = rotations.y;
            return;
         }
      }

  // 兜底旋转：直接朝向 blockFace 中心 + 放置面方向
      Vector2f rotations = RotationUtil.calculate(
         new Vector3d(this.blockFace.getX(), this.blockFace.getY(), this.blockFace.getZ()), this.enumFacing.getEnumFacing()
      );
      this.targetYaw = rotations.x;
      this.targetPitch = rotations.y;
   }

   private float[] currentRotation() {
      return RotationUtil.currentRotation != null
         ? RotationUtil.currentRotation
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
   }

  /** 等价于  RayCastUtil.overBlock：当前（静默）旋转的视线是否落在 pos 的 facing 面上。 */
   private boolean overBlock(float[] rotation, Direction facing, BlockPos pos, boolean strict) {
      HitResult movingObjectPosition = mc.player.rayTraceCustom(4.5, rotation[0], rotation[1]);
      return movingObjectPosition != null
         && pos.equals(movingObjectPosition.getBlockPos())
         && (!strict || movingObjectPosition.getDirection() == facing);
   }

  /**
  * 1.8 PlayerControllerMP.onPlayerRightClick(player, world, stack, ...) predicted the placement with the given stack.
  * 1.21 MultiPlayerGameMode.useItemOn predicts with the main-hand item (the real selected slot, not the spoofed one),
  * so the spoofed stack is put into the selected slot for the duration of the call (client side only, no packets:
  * ensureHasSentCarriedItem compares slot indices, which are unchanged) and swapped back afterwards.
  */
   private boolean rightClickWithStack(ItemStack stack, BlockPos pos, Direction side, Vec3 hitVec) {
      Inventory inventory = mc.player.getInventory();
      int selected = inventory.getSelectedSlot();
      if (this.slot == selected || this.slot < 0 || this.slot > 8) {
         return mc.gameMode.onPlayerRightClick(mc.player, mc.level, stack, pos, side, hitVec);
      }

      ItemStack held = inventory.getItem(selected);
      inventory.setItem(selected, stack);
      inventory.setItem(this.slot, held);
      try {
         return mc.gameMode.onPlayerRightClick(mc.player, mc.level, stack, pos, side, hitVec);
      } finally {
         inventory.setItem(this.slot, stack);
         inventory.setItem(selected, held);
      }
   }

  /** 静默切槽：只在服务器手持与目标不同时发一次无事件 C09，客户端 currentItem（视觉/本地）不变。 */
   private void spoofSlot(int slot) {
      int serverSlot = this.spoofedSlot != -1 ? this.spoofedSlot : mc.player.getInventory().getSelectedSlot();
      if (slot != serverSlot) {
         this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(slot));
      }

      this.spoofedSlot = slot == mc.player.getInventory().getSelectedSlot() ? -1 : slot;
   }

   private void releaseSlot() {
      if (this.spoofedSlot != -1) {
         this.spoofedSlot = -1;
         this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
      }
   }

   private void stopWorking() {
      this.stallTicks = 0;
      working = false;
      clutching = false;
      this.targetBlock = null;
      this.releaseSlot();
   }

   private void debug(String message) {
      if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.CLUTCH)) {
         DebugUtil.sendMessage("[Clutch] " + message);
      }
   }

   public static boolean isWorking() {
      return working;
   }

   public static boolean isClutching() {
      return clutching;
   }

   private record PearlSolution(float yaw, float pitch, double energy, int iterations, long timeMs) {
   }

  /** 原 AutoPearl 的模拟退火投掷角搜索（后台线程）；起点固定为冻结位置，结果回到主线程再发包/输出日志。 */
   private static class PearlJob implements Callable<PearlSolution> {
      private static final long MAX_TIME_MS = 1000L;
      private final ProjectileUtil.EnderPearlPredictor predictor;
      public volatile boolean stop;

      private PearlJob(double x, double y, double z, float eyeHeight) {
         this.predictor = new ProjectileUtil.EnderPearlPredictor(x, y, z, 0.0, 0.0, eyeHeight);
      }

      @Override
      public PearlSolution call() {
         long start = System.currentTimeMillis();
         double temperature = 10.0;
         int iteration = 0;
         org.joml.Vector2f current = new org.joml.Vector2f((float)MathUtil.randomizeDouble(-180.0, 180.0), (float)MathUtil.randomizeDouble(-90.0, 90.0));
         org.joml.Vector2f solution = current;
         double energy = this.predictor.assessRotation(current);
         double solutionE = energy;

         for (; temperature >= 1.0E-4 && !this.stop && !Thread.currentThread().isInterrupted(); iteration++) {
            if (System.currentTimeMillis() - start > MAX_TIME_MS) {
               break;
            }

            org.joml.Vector2f rotation = new org.joml.Vector2f(
               (float)(current.x + MathUtil.randomizeDouble(-temperature * 18.0, temperature * 18.0)),
               (float)(current.y + MathUtil.randomizeDouble(-temperature * 9.0, temperature * 9.0))
            );
            rotation.y = Math.max(-90.0F, Math.min(90.0F, rotation.y));
            double assessment = this.predictor.assessRotation(rotation);
            double deltaE = assessment - energy;
  // Metropolis 准则：变差（deltaE < 0）时以 exp(deltaE * 10 / T) 的概率接受。
  // 原 AutoPearl 写成 exp(-deltaE / T * 100)，对变差的解恒 > 1，退化成纯随机游走。
            if (deltaE >= 0.0 || MathUtil.randomizeDouble(0.0, 1.0) < Math.exp(deltaE * 10.0 / temperature)) {
               energy = assessment;
               current = rotation;
               if (assessment > solutionE) {
                  solutionE = assessment;
                  solution = new org.joml.Vector2f(rotation.x, rotation.y);
               }
            }

            temperature *= 0.997;
         }

         return new PearlSolution(solution.x, solution.y, solutionE, iteration, System.currentTimeMillis() - start);
      }
   }
}
