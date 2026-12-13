package wtf.moonlight.module.impl.movement.scaffold.swift;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.WeightedPressurePlateBlock;
import net.minecraft.world.level.block.BeaconBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.events.player.SafeWalkEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.player.ScaffoldUtil;

/**
 *  的 Scaffold 等价实现（{@code swift/module/modules/Scaffold.java}）。
 *
 * <p>它和 Brisk 一样是整套引擎：自己找要贴的方块（4×4×9 范围里按到脚下那格的距离排序）、
 * 自己算转头（背身 / 斜向 / 侧身，再在一面的 16×16 采样网格上找射得中的角）、自己放块和 Tower。
 * Rotation Mode = Swift 时由 注册接管，
 * 下面 Edge 的事件全部让开（{@code Scaffold.brisk()} / {@code Scaffold.swift()}）。</p>
 *
 * <p>1.8 → 26.2 的对应：{@code event.setRotation(yaw, pitch, 3)} → {@link RotationUtil#setRotation}
 * （keepLength 1，本刻不再提交下一刻自动释放）；{@code playerController.onPlayerRightClick} →
 * {@code mc.gameMode.useItemOn}；{@code motionY = ...} → {@code setDeltaMovement}。</p>
 */
public class SwiftScaffold extends Mode<Scaffold> {

  /** 原 {@code placeOffsets}：一个面上一共 16×16 个采样点。 */
   private static final double[] PLACE_OFFSETS = new double[]{
      0.03125, 0.09375, 0.15625, 0.21875, 0.28125, 0.34375, 0.40625, 0.46875,
      0.53125, 0.59375, 0.65625, 0.71875, 0.78125, 0.84375, 0.90625, 0.96875
   };

   private static final String[] ROTATION_NAMES = {"None", "Default", "Backwards", "Sideways"};
   private static final String[] MOVE_FIX_NAMES = {"None", "Silent"};
   private static final String[] SPRINT_NAMES = {"None", "Vanilla"};
   private static final String[] TOWER_NAMES = {"None", "Vanilla", "Extra", "Telly"};

   private int rotationTick;
   private int lastSlot = -1;
   private int blockCount = -1;
   private float yaw = -180.0F;
   private float pitch;
   private boolean canRotate;
   private int towerTick;
   private int towerDelay;
   private int stage;
   private int startY = 256;
   private boolean shouldKeepY;
   private boolean towering;
   private Direction targetFacing;
  /** 最近一次放块放下的那一格（Mark 描边用）。 */
   private BlockPos lastPlaced;

  // ===== 设置=====

   private final ListValue rotationMode = this.list("Swift Rotations", ROTATION_NAMES, "Backwards");
   private final ListValue moveFix = this.list("Swift Move Fix", MOVE_FIX_NAMES, "Silent");
  /** 默认 Vanilla。换了键名，第一版存下的 None 不会沿用。 */
   private final ListValue sprintMode = this.list("Swift Sprint Mode", SPRINT_NAMES, "Vanilla");
   private final ListValue tower = this.list("Swift Tower", TOWER_NAMES, "None");
   private final ListValue keepYMode = this.list("Swift Keep Y", TOWER_NAMES, "None");
   private final BoolValue keepYOnPress = this.bool("Swift Keep Y On Press", false, () -> this.keepYIndex() == 0);
   private final BoolValue noKeepYOnJump = this.bool("Swift No Keep Y On Jump Potion", false, () -> this.keepYIndex() == 0);
   private final BoolValue tellyDiagonalSlowed = this.bool("Swift Telly Diagonal Slowed", true, () -> this.towerIndex() != 3);
   private final BoolValue multiPlace = this.bool("Swift Multi Place", true);
   private final BoolValue safeWalk = this.bool("Swift Safe Walk", true);
   private final BoolValue swing = this.bool("Swift Swing", true);
   private final SliderValue groundMotion = this.number("Swift Ground Motion", 100.0, 0.0, 200.0, 1.0);
   private final SliderValue airMotion = this.number("Swift Air Motion", 100.0, 0.0, 200.0, 1.0);
   private final SliderValue speedMotion = this.number("Swift Speed Motion", 100.0, 0.0, 200.0, 1.0);
  /** 共用父模块的 Mark。 */
   private final BoolValue render = this.getParent().mark;

   public SwiftScaffold(String name, Scaffold parent) {
      super(name, parent);
   }

  // ===== 设置读取 =====

   private static int index(ListValue value, String[] names) {
      return Math.max(Arrays.asList(names).indexOf(value.getValue()), 0);
   }

   private int rotationIndex() {
      return index(this.rotationMode, ROTATION_NAMES);
   }

   private int towerIndex() {
      return index(this.tower, TOWER_NAMES);
   }

   private int keepYIndex() {
      return index(this.keepYMode, TOWER_NAMES);
   }

   private boolean moveFixSilent() {
      return index(this.moveFix, MOVE_FIX_NAMES) == 1;
   }

   private boolean sprintVanilla() {
      return index(this.sprintMode, SPRINT_NAMES) == 1;
   }

  // ===== 生命周期 =====

   @Override
   public void onEnable() {
      if (mc.player == null) {
         return;
      }
      this.lastSlot = mc.player.getInventory().getSelectedSlot();
      this.blockCount = -1;
      this.rotationTick = 3;
      this.yaw = -180.0F;
      this.pitch = 0.0F;
      this.canRotate = false;
      this.towerTick = 0;
      this.towerDelay = 0;
      this.towering = false;
      this.stage = 0;
      this.shouldKeepY = false;
      this.targetFacing = null;
   }

  /** 换世界：状态清空（对应  每次 onEnabled 的复位，这里模块一直开着也要清）。 */
   @EventTarget
   public void onWorld(wtf.moonlight.events.misc.WorldEvent event) {
      this.blockCount = -1;
      this.stage = 0;
      this.startY = 256;
      this.shouldKeepY = false;
      this.towering = false;
      this.canRotate = false;
      this.rotationTick = 3;
      this.towerTick = 0;
      this.towerDelay = 0;
      this.targetFacing = null;
      this.lastPlaced = null;
      this.lastSlot = mc.player == null ? -1 : mc.player.getInventory().getSelectedSlot();
   }

   @Override
   public void onDisable() {
      if (mc.player != null && this.lastSlot != -1) {
         mc.player.getInventory().setSelectedSlot(this.lastSlot);
      }
      this.lastSlot = -1;
      this.lastPlaced = null;
   }

  // ===== 主循环（原 onUpdate，UpdateEvent PRE + Priority.HIGH）=====

   @EventTarget
   public void onPlayerTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null || mc.level == null) {
         return;
      }
      this.update();
   }

   private void update() {
      if (this.rotationTick > 0) {
         this.rotationTick--;
      }

  // ---- stage / StartY（Keep Y）----
      if (mc.player.onGround()) {
         if (this.stage > 0) {
            this.stage--;
         }
         if (this.stage < 0) {
            this.stage++;
         }
         if (this.stage == 0 && this.keepYIndex() != 0
            && (!this.keepYOnPress.get() || mc.player.isUsingItem())
            && (!this.noKeepYOnJump.get() || !mc.player.hasEffect(MobEffects.JUMP_BOOST))
            && !mc.options.keyJump.isDown()) {
            this.stage = 1;
         }
         this.startY = this.shouldKeepY ? this.startY : Mth.floor(mc.player.getY());
         this.shouldKeepY = false;
         this.towering = false;
      }

      if (!this.canPlaceNow()) {
         return;
      }

  // ---- 手持方块数量 / 自动换方块 ----
      ItemStack held = mc.player.getMainHandItem();
      int count = isBlock(held) ? held.getCount() : 0;
      this.blockCount = Math.min(this.blockCount, count);
      if (this.blockCount <= 0) {
         int slot = mc.player.getInventory().getSelectedSlot();
         if (this.blockCount == 0) {
            slot--;
         }
         for (int i = slot; i > slot - 9; i--) {
            int hotbar = (i % 9 + 9) % 9;
            ItemStack candidate = mc.player.getInventory().getItem(hotbar);
            if (isBlock(candidate)) {
               mc.player.getInventory().setSelectedSlot(hotbar);
               this.blockCount = candidate.getCount();
               break;
            }
         }
      }

      float currentYaw = this.getCurrentYaw();
      float playerYaw = mc.player.getYRot();
      float yawDiffTo180 = wrapAngleDiff(currentYaw - 180.0F, playerYaw);
      float diagonalYaw = this.isDiagonal(currentYaw)
         ? yawDiffTo180
         : wrapAngleDiff(currentYaw - 135.0F * ((currentYaw + 180.0F) % 90.0F < 45.0F ? 1.0F : -1.0F), playerYaw);

  // ---- 还没瞄到方块时的基础转头 ----
      if (!this.canRotate) {
         switch (this.rotationIndex()) {
            case 1:
            case 3:
               if (this.yaw == -180.0F && this.pitch == 0.0F) {
                  this.yaw = quantizeAngle(diagonalYaw);
                  this.pitch = quantizeAngle(85.0F);
               } else {
                  this.yaw = quantizeAngle(diagonalYaw);
               }
               break;
            case 2:
               if (this.yaw == -180.0F && this.pitch == 0.0F) {
                  this.yaw = quantizeAngle(yawDiffTo180);
                  this.pitch = quantizeAngle(85.0F);
               } else {
                  this.yaw = quantizeAngle(yawDiffTo180);
               }
               break;
            default:
               break;
         }
      }

  // ---- 找要贴的方块，再在一面 16×16 采样里找射得中的角 ----
      BlockData blockData = this.getBlockData();
      Vec3 hitVec = null;
      if (blockData != null) {
         double[] x = PLACE_OFFSETS;
         double[] y = PLACE_OFFSETS;
         double[] z = PLACE_OFFSETS;
         switch (blockData.facing()) {
            case NORTH:
               z = new double[]{0.0};
               break;
            case EAST:
               x = new double[]{1.0};
               break;
            case SOUTH:
               z = new double[]{1.0};
               break;
            case WEST:
               x = new double[]{0.0};
               break;
            case DOWN:
               y = new double[]{0.0};
               break;
            case UP:
            default:
               y = new double[]{1.0};
               break;
         }

         Vec3 eye = mc.player.getEyePosition();
         double reach = mc.player.blockInteractionRange();
         float bestYaw = -180.0F;
         float bestPitch = 0.0F;
         float bestDiff = 0.0F;
         for (double dx : x) {
            for (double dy : y) {
               for (double dz : z) {
                  double relX = (double) blockData.blockPos().getX() + dx - eye.x;
                  double relY = (double) blockData.blockPos().getY() + dy - eye.y;
                  double relZ = (double) blockData.blockPos().getZ() + dz - eye.z;
                  float baseYaw = wrapAngleDiff(this.yaw, playerYaw);
                  float[] rotations = getRotationsTo(relX, relY, relZ, baseYaw, this.pitch);
                  BlockHitResult mop = rayTrace(rotations[0], rotations[1], reach);
                  if (mop != null && mop.getType() == HitResult.Type.BLOCK
                     && mop.getBlockPos().equals(blockData.blockPos())
                     && mop.getDirection() == blockData.facing()) {
                     float totalDiff = Math.abs(rotations[0] - baseYaw) + Math.abs(rotations[1] - this.pitch);
                     if (bestYaw == -180.0F && bestPitch == 0.0F || totalDiff < bestDiff) {
                        bestYaw = rotations[0];
                        bestPitch = rotations[1];
                        bestDiff = totalDiff;
                        hitVec = mop.getLocation();
                     }
                  }
               }
            }
         }
         if (bestYaw != -180.0F || bestPitch != 0.0F) {
            this.yaw = bestYaw;
            this.pitch = bestPitch;
            this.canRotate = true;
         }
      }

  // ---- 已经在走了：DEFAULT / SIDEWAYS 跟着走路方向修 yaw ----
      if (this.canRotate && isForwardPressed() && Math.abs(Mth.wrapDegrees(yawDiffTo180 - this.yaw)) < 90.0F) {
         switch (this.rotationIndex()) {
            case 2:
               this.yaw = quantizeAngle(yawDiffTo180);
               break;
            case 3:
               this.yaw = quantizeAngle(diagonalYaw);
               break;
            default:
               break;
         }
      }

  // ---- 提交本刻托管角 ----
      if (this.rotationIndex() != 0) {
         float targetYaw = this.yaw;
         float targetPitch = this.pitch;
         if (this.towering && (mc.player.getDeltaMovement().y > 0.0 || mc.player.getY() > (double) (this.startY + 1))) {
            float yawDiff = Mth.wrapDegrees(this.yaw - playerYaw);
            float tolerance = this.rotationTick >= 2 ? nextFloat(90.0F, 95.0F) : nextFloat(30.0F, 35.0F);
            if (Math.abs(yawDiff) > tolerance) {
               float clampedYaw = clampAngle(yawDiff, tolerance);
               targetYaw = quantizeAngle(playerYaw + clampedYaw);
               this.rotationTick = Math.max(this.rotationTick, 1);
            }
         }
         if (this.isTowering()) {
            float yawDelta = Mth.wrapDegrees(mc.player.getYRot() - playerYaw);
            targetYaw = quantizeAngle(playerYaw + yawDelta * nextFloat(0.98F, 0.99F));
            targetPitch = quantizeAngle(nextFloat(30.0F, 80.0F));
            this.rotationTick = 3;
            this.towering = true;
         }
         RotationUtil.setRotation(new float[]{targetYaw, Mth.clamp(targetPitch, -90.0F, 90.0F)},
            this.moveFixSilent() ? MovementCorrection.SILENT : MovementCorrection.OFF, 1, false);
      }

  // ---- 放块 ----
      if (blockData != null && hitVec != null && this.rotationTick <= 0) {
         this.place(blockData.blockPos(), blockData.facing(), hitVec);
         if (this.multiPlace.get()) {
            for (int i = 0; i < 3; i++) {
               BlockData next = this.getBlockData();
               if (next == null) {
                  break;
               }
               BlockHitResult mop = rayTrace(this.yaw, this.pitch, mc.player.blockInteractionRange());
               if (mop != null && mop.getType() == HitResult.Type.BLOCK
                  && mop.getBlockPos().equals(next.blockPos()) && mop.getDirection() == next.facing()) {
                  this.place(next.blockPos(), next.facing(), mop.getLocation());
               } else {
                  hitVec = getClickVec(next.blockPos(), next.facing());
                  double dx = hitVec.x - mc.player.getX();
                  double dy = hitVec.y - mc.player.getEyeY();
                  double dz = hitVec.z - mc.player.getZ();
                  float[] rotations = getRotationsTo(dx, dy, dz, playerYaw, mc.player.getXRot());
                  if (Math.abs(rotations[0] - this.yaw) >= 120.0F || Math.abs(rotations[1] - this.pitch) >= 60.0F) {
                     break;
                  }
                  mop = rayTrace(rotations[0], rotations[1], mc.player.blockInteractionRange());
                  if (mop == null || mop.getType() != HitResult.Type.BLOCK
                     || !mop.getBlockPos().equals(next.blockPos()) || mop.getDirection() != next.facing()) {
                     break;
                  }
                  this.place(next.blockPos(), next.facing(), mop.getLocation());
               }
            }
         }
      }

  // ---- Tower 模式下脚下那一格 ----
      if (this.targetFacing != null) {
         if (this.rotationTick <= 0) {
            BlockPos belowPlayer = new BlockPos(Mth.floor(mc.player.getX()), Mth.floor(mc.player.getY()) - 1, Mth.floor(mc.player.getZ()));
            Vec3 vec = getHitVec(belowPlayer, this.targetFacing, this.yaw, this.pitch);
            this.place(belowPlayer, this.targetFacing, vec);
         }
         this.targetFacing = null;
      } else if (this.keepYIndex() == 2 && this.stage > 0 && !mc.player.onGround()) {
         int nextBlockY = Mth.floor(mc.player.getY() + mc.player.getDeltaMovement().y);
         if (nextBlockY <= this.startY && mc.player.getY() > (double) (this.startY + 1)) {
            this.shouldKeepY = true;
            blockData = this.getBlockData();
            if (blockData != null && this.rotationTick <= 0) {
               Vec3 vec = getHitVec(blockData.blockPos(), blockData.facing(), this.yaw, this.pitch);
               this.place(blockData.blockPos(), blockData.facing(), vec);
            }
         }
      }
   }

  // ===== 放块（原 place / getBlockData / getBestFacing）=====

   private void place(BlockPos blockPos, Direction facing, Vec3 vec3) {
      if (!isHoldingBlock() || this.blockCount <= 0) {
         return;
      }
      ItemStack stack = mc.player.getMainHandItem();
      if (stack.isEmpty()) {
         return;
      }
      InteractionResult result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
         new BlockHitResult(vec3, facing, blockPos, false));
      if (result.consumesAction()) {
         if (!mc.player.isCreative()) {
            this.blockCount--;
         }
         if (this.swing.get()) {
            mc.player.swing(InteractionHand.MAIN_HAND);
         } else {
            PacketUtils.sendPacketNoEvent(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
         }
         this.lastPlaced = blockPos.relative(facing);
      }
   }

   private BlockData getBlockData() {
      int startY = Mth.floor(mc.player.getY());
      BlockPos targetPos = new BlockPos(Mth.floor(mc.player.getX()),
         (this.stage != 0 && !this.shouldKeepY ? Math.min(startY, this.startY) : startY) - 1,
         Mth.floor(mc.player.getZ()));
      if (!isReplaceable(targetPos)) {
         return null;
      }
      double reach = mc.player.blockInteractionRange();
      ArrayList<BlockPos> positions = new ArrayList<>();
      for (int x = -4; x <= 4; x++) {
         for (int y = -4; y <= 0; y++) {
            for (int z = -4; z <= 4; z++) {
               BlockPos pos = targetPos.offset(x, y, z);
               if (!isReplaceable(pos) && !isInteractable(pos)
                  && !(distSqToCenter(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > reach * reach)
                  && (this.stage == 0 || this.shouldKeepY || pos.getY() < this.startY)) {
                  for (Direction facing : Direction.values()) {
                     if (facing != Direction.DOWN) {
                        BlockPos offset = pos.relative(facing);
                        if (isReplaceable(offset)) {
                           positions.add(pos);
                        }
                     }
                  }
               }
            }
         }
      }
      if (positions.isEmpty()) {
         return null;
      }
      positions.sort(Comparator.comparingDouble(
         o -> distSqToCenter((double) targetPos.getX() + 0.5, (double) targetPos.getY() + 0.5, (double) targetPos.getZ() + 0.5, o)));
      BlockPos blockPos = positions.get(0);
      Direction facing = this.getBestFacing(blockPos, targetPos);
      return facing == null ? null : new BlockData(blockPos, facing);
   }

   private Direction getBestFacing(BlockPos support, BlockPos target) {
      double best = 0.0;
      Direction bestFacing = null;
      for (Direction facing : Direction.values()) {
         if (facing != Direction.DOWN) {
            BlockPos pos = support.relative(facing);
            if (pos.getY() <= target.getY()) {
               double distance = distSqToCenter((double) target.getX() + 0.5, (double) target.getY() + 0.5, (double) target.getZ() + 0.5, pos);
               if (bestFacing == null || distance < best || distance == best && facing == Direction.UP) {
                  best = distance;
                  bestFacing = facing;
               }
            }
         }
      }
      return bestFacing;
   }

  /** 原 {@code BlockUtil.getHitVec}：射得中就用射中的点，射不中就在那一面上随机取一点。 */
   private static Vec3 getHitVec(BlockPos blockPos, Direction facing, float yaw, float pitch) {
      BlockHitResult hit = rayTrace(yaw, pitch, mc.player.blockInteractionRange());
      if (hit != null && hit.getBlockPos().equals(blockPos) && hit.getDirection() == facing) {
         return hit.getLocation();
      }
      return getClickVec(blockPos, facing);
   }

  /** 原 {@code BlockUtil.getClickVec}：整格方块那一面上的随机点（26.2 都是整格碰撞盒）。 */
   private static Vec3 getClickVec(BlockPos blockPos, Direction facing) {
      double x = (double) blockPos.getX() + Mth.clamp(Math.random(), 0.0, 1.0);
      double y = (double) blockPos.getY() + Mth.clamp(Math.random(), 0.0, 1.0);
      double z = (double) blockPos.getZ() + Mth.clamp(Math.random(), 0.0, 1.0);
      return switch (facing) {
         case UP -> new Vec3(x, (double) blockPos.getY() + 1.0, z);
         case NORTH -> new Vec3(x, y, (double) blockPos.getZ());
         case EAST -> new Vec3((double) blockPos.getX() + 1.0, y, z);
         case SOUTH -> new Vec3(x, y, (double) blockPos.getZ() + 1.0);
         case WEST -> new Vec3((double) blockPos.getX(), y, z);
         default -> new Vec3(x, (double) blockPos.getY(), z);
      };
   }

  // ===== 判定 =====

   private static boolean isReplaceable(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      return state.isAir() || state.canBeReplaced();
   }

  /** 原 {@code BlockUtil.isInteractable}：容器、门、按钮之类不能被当成垫脚面。 */
   private static boolean isInteractable(BlockPos pos) {
      Block block = mc.level.getBlockState(pos).getBlock();
      return block instanceof ChestBlock || block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock
         || block instanceof AbstractFurnaceBlock || block instanceof CraftingTableBlock || block instanceof AnvilBlock
         || block instanceof BedBlock || block instanceof DoorBlock || block instanceof TrapDoorBlock
         || block instanceof FenceGateBlock || block instanceof FenceBlock || block instanceof ButtonBlock
         || block instanceof LeverBlock || block instanceof JukeboxBlock || block instanceof EnchantingTableBlock
         || block instanceof BrewingStandBlock || block instanceof DispenserBlock || block instanceof HopperBlock
         || block instanceof BeaconBlock || block instanceof PressurePlateBlock || block instanceof WeightedPressurePlateBlock;
   }

   private static boolean isBlock(ItemStack stack) {
      if (stack == null || stack.isEmpty() || stack.getCount() < 1) {
         return false;
      }
      return stack.getItem() instanceof BlockItem blockItem && !ScaffoldUtil.isBlacklisted(blockItem.getBlock());
   }

   private static boolean isHoldingBlock() {
      return isBlock(mc.player.getMainHandItem());
   }

  /** 原 canPlace()：BedNuker / LongJump 的互斥在 NextGen 由父模块自己的守卫处理，这里只要求玩家还活着。 */
   private boolean canPlaceNow() {
      return !mc.player.isSpectator();
   }

   private static boolean isAirBelow() {
      AABB box = mc.player.getBoundingBox().move(0.0, -1.0, 0.0);
      return mc.level.getBlockCollisions(mc.player, box).iterator().hasNext();
   }

   private static boolean canMove(double x, double z, double y) {
      AABB box = mc.player.getBoundingBox().move(x, y, z);
      return !mc.level.getBlockCollisions(mc.player, box).iterator().hasNext();
   }

  // ===== 转头（原 getCurrentYaw / isDiagonal / isTowering）=====

   private float getCurrentYaw() {
      return adjustYaw(mc.player.getYRot(), forwardValue(), leftValue());
   }

   private boolean isDiagonal(float yaw) {
      float absYaw = Math.abs(yaw % 90.0F);
      return absYaw > 20.0F && absYaw < 70.0F;
   }

   private boolean isTowering() {
      if (mc.player.onGround() && isForwardPressed() && !isAirAbove()) {
         boolean keepY = this.keepYIndex() == 3;
         boolean tower = this.towerIndex() == 3;
         if (tower && mc.options.keyJump.isDown()) {
            return !this.tellyDiagonalSlowed.get() || !this.isDiagonal(this.getCurrentYaw());
         }
         return keepY && this.stage > 0;
      }
      return false;
   }

   private static boolean isAirAbove() {
      AABB box = mc.player.getBoundingBox().move(0.0, 1.0, 0.0);
      return mc.level.getBlockCollisions(mc.player, box).iterator().hasNext();
   }

  // ===== StrafeEvent：Tower（原 onStrafe）=====

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (mc.player == null) {
         return;
      }
      if (!mc.player.horizontalCollision
         && mc.player.hurtTime <= 5
         && !mc.player.hasEffect(MobEffects.JUMP_BOOST)
         && mc.options.keyJump.isDown()
         && isHoldingBlock()) {
         int yState = (int) (mc.player.getY() % 1.0 * 100.0);
         switch (this.towerIndex()) {
            case 1:
               switch (this.towerTick) {
                  case 0:
                     if (mc.player.onGround()) {
                        this.towerTick = 1;
                        setMotionY(-0.0784000015258789);
                     }
                     return;
                  case 1:
                     if (yState == 0 && isAirBelow()) {
                        this.startY = Mth.floor(mc.player.getY());
                        this.towerTick = 2;
                        setMotionY(0.42F);
                        if (isForwardPressed()) {
                           setSpeed(horizontalSpeed(), getMoveYaw(event));
                        } else {
                           setSpeed(0.0, getMoveYaw(event));
                           event.setForward(0.0F);
                           event.setStrafe(0.0F);
                        }
                        return;
                     }
                     this.towerTick = 0;
                     return;
                  case 2:
                     this.towerTick = 3;
                     setMotionY(0.75 - mc.player.getY() % 1.0);
                     return;
                  case 3:
                     this.towerTick = 1;
                     setMotionY(1.0 - mc.player.getY() % 1.0);
                     return;
                  default:
                     this.towerTick = 0;
                     return;
               }
            case 2:
               switch (this.towerTick) {
                  case 0:
                     if (mc.player.onGround()) {
                        this.towerTick = 1;
                        setMotionY(-0.0784000015258789);
                     }
                     return;
                  case 1:
                     if (yState == 0 && isAirBelow()) {
                        this.startY = Mth.floor(mc.player.getY());
                        if (!isForwardPressed()) {
                           this.towerDelay = 2;
                           setSpeed(0.0, getMoveYaw(event));
                           event.setForward(0.0F);
                           event.setStrafe(0.0F);
                           Direction facing = yawToFacing(Mth.wrapDegrees(this.yaw - 180.0F));
                           double distance = distanceToEdge(facing);
                           if (distance > 0.1) {
                              if (mc.player.onGround()) {
                                 double offset = Math.min(this.getRandomOffset(), distance - 0.05);
                                 double jitter = nextDouble(0.02, 0.03);
                                 AABB nextBox = mc.player.getBoundingBox().move(
                                    facing.getStepX() * (offset - jitter), 0.0, facing.getStepZ() * (offset - jitter));
                                 if (!mc.level.getBlockCollisions(mc.player, nextBox).iterator().hasNext()) {
                                    setMotionY(-0.0784000015258789);
                                    mc.player.setPos(nextBox.minX + (nextBox.maxX - nextBox.minX) / 2.0,
                                       nextBox.minY, nextBox.minZ + (nextBox.maxZ - nextBox.minZ) / 2.0);
                                 }
                                 return;
                              }
                           } else {
                              this.towerTick = 2;
                              this.targetFacing = facing;
                              setMotionY(0.42F);
                           }
                           return;
                        } else {
                           this.towerTick = 2;
                           this.towerDelay++;
                           setMotionY(0.42F);
                           setSpeed(horizontalSpeed(), getMoveYaw(event));
                           return;
                        }
                     }
                     this.towerTick = 0;
                     this.towerDelay = 0;
                     return;
                  case 2:
                     this.towerTick = 3;
                     setMotionY(mc.player.getDeltaMovement().y - nextDouble(0.00101, 0.00109));
                     return;
                  case 3:
                     if (this.towerDelay >= 4) {
                        this.towerTick = 4;
                        this.towerDelay = 0;
                     } else {
                        this.towerTick = 1;
                        setMotionY(1.0 - mc.player.getY() % 1.0);
                     }
                     return;
                  case 4:
                     this.towerTick = 5;
                     return;
                  case 5:
                     if (!isAirBelow()) {
                        this.towerTick = 0;
                     } else {
                        this.towerTick = 1;
                        double motionY = mc.player.getDeltaMovement().y;
                        motionY -= 0.08;
                        motionY *= 0.98F;
                        motionY -= 0.08;
                        motionY *= 0.98F;
                        setMotionY(motionY);
                     }
                     return;
                  default:
                     this.towerTick = 0;
                     this.towerDelay = 0;
                     return;
               }
            case 3:
               if (this.tellyDiagonalSlowed.get() && this.isDiagonal(this.getCurrentYaw())) {
                  this.towerTick = 0;
                  this.towerDelay = 0;
                  return;
               }
               this.towerTick = 0;
               this.towerDelay = 0;
               return;
            default:
               this.towerTick = 0;
               this.towerDelay = 0;
         }
      } else {
         this.towerTick = 0;
         this.towerDelay = 0;
      }
   }

  // ===== MoveInputEvent：移动修正的补跳 + 速度倍率（原 onMoveInput / onLivingUpdate）=====

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (mc.player == null) {
         return;
      }
      if (mc.player.onGround() && this.stage > 0 && isForwardPressed()) {
         event.setJumping(true);
      }
      float speed = this.motionScale();
      if (speed != 1.0F) {
         float forward = event.getForward();
         float strafe = event.getStrafe();
         if (forward != 0.0F && strafe != 0.0F) {
            forward *= (float) (1.0 / Math.sqrt(2.0));
            strafe *= (float) (1.0 / Math.sqrt(2.0));
         }
         event.setForward(forward * speed);
         event.setStrafe(strafe * speed);
      }
   }

  /**
  * 疾跑：原版判定之后（SprintEvent）再定。Backwards / Sideways + Silent 移动修正时修正后的输入是后退/侧移，
  * 26.2 原版不会起疾跑（1.8 Swift 看的是原始 W 键），所以按原始前进键直接设疾跑，和 Brisk 引擎的做法一样。
  */
   @EventTarget
   public void onSprint(wtf.moonlight.events.player.SprintEvent event) {
      if (mc.player == null) {
         return;
      }
      if (this.shouldStopSprint()) {
         if (mc.player.isSprinting()) {
            mc.player.setSprinting(false);
         }
         return;
      }
      if (isForwardPressed() && !mc.player.isSprinting() && !mc.player.isShiftKeyDown() && !mc.player.isUsingItem()
         && !mc.player.horizontalCollision && (mc.player.getFoodData().getFoodLevel() > 6 || mc.player.getAbilities().mayfly)) {
         mc.player.setSprinting(true);
      }
   }

   private boolean shouldStopSprint() {
      if (this.isTowering()) {
         return false;
      }
      boolean stage = this.keepYIndex() == 1 || this.keepYIndex() == 2;
      return (!stage || this.stage <= 0) && !this.sprintVanilla();
   }

   private float motionScale() {
      if (!mc.player.onGround()) {
         return this.airMotion.getValue() / 100.0F;
      }
      return speedLevel() > 0 ? this.speedMotion.getValue() / 100.0F : this.groundMotion.getValue() / 100.0F;
   }

   private static int speedLevel() {
      if (mc.player.hasEffect(MobEffects.SPEED)) {
         return mc.player.getEffect(MobEffects.SPEED).getAmplifier() + 1;
      }
      return 0;
   }

   private double getRandomOffset() {
      return 0.2155 - nextDouble(1.0E-4, 9.0E-4);
   }

  // ===== SafeWalk / 右键 =====

   @EventTarget
   public void onSafeWalk(SafeWalkEvent event) {
      if (mc.player == null || !this.safeWalk.get()) {
         return;
      }
      Vec3 motion = mc.player.getDeltaMovement();
      if (mc.player.onGround() && motion.y <= 0.0 && canMove(motion.x, motion.z, -1.0)) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onRightClick(RightClickEvent event) {
      if (isHoldingBlock()) {
         event.setCancelled(true);
      }
   }

  // ===== 渲染：最近放置的方块描边（父模块 Mark）=====

   @EventTarget
   public void onRender3D(wtf.moonlight.events.render.Render3DEvent event) {
      if (mc.player == null || !this.render.get() || this.lastPlaced == null) {
         return;
      }
      wtf.moonlight.util.render.RenderUtil.drawOutlineBoundingBox(new AABB(this.lastPlaced).inflate(0.002),
         new java.awt.Color(255, 105, 180));
   }

  // ===== 工具（原 MoveUtil / RotationUtil / RandomUtil）=====

   private static boolean isForwardPressed() {
      return mc.options.keyUp.isDown() != mc.options.keyDown.isDown()
         || mc.options.keyLeft.isDown() != mc.options.keyRight.isDown();
   }

   private static int forwardValue() {
      int value = 0;
      if (mc.options.keyUp.isDown()) {
         value++;
      }
      if (mc.options.keyDown.isDown()) {
         value--;
      }
      return value;
   }

   private static int leftValue() {
      int value = 0;
      if (mc.options.keyLeft.isDown()) {
         value++;
      }
      if (mc.options.keyRight.isDown()) {
         value--;
      }
      return value;
   }

   private static float adjustYaw(float yaw, float forward, float strafe) {
      if (forward < 0.0F) {
         yaw += 180.0F;
      }
      if (strafe != 0.0F) {
         float multiplier = forward == 0.0F ? 1.0F : 0.5F * Math.signum(forward);
         yaw += -90.0F * multiplier * Math.signum(strafe);
      }
      return Mth.wrapDegrees(yaw);
   }

  /**
  * 原版 Swift：adjustYaw(转头 yaw, movementInput.moveForward/moveStrafe)——输入是移动修正之后的。
  * 这里必须和 moveRelative 实际用的一致：修正开着（Silent/Strict）用托管 yaw，关着用玩家 yaw；
  * 输入取 StrafeEvent 里（已被 Silent 修正改写过的）forward/strafe。
  * 以前是托管 yaw（背身）+ 原始 WASD → 按 W 时速度被转成向后，Tower 走不动。
  */
   private static float getMoveYaw(StrafeEvent event) {
      float[] current = RotationUtil.currentRotation;
      boolean corrected = RotationUtil.shouldRotate() && current.length >= 2
         && RotationUtil.currentCorrection != MovementCorrection.OFF;
      float yaw = corrected ? current[0] : mc.player.getYRot();
      return adjustYaw(yaw, Math.signum(event.getForward()), Math.signum(event.getStrafe()));
   }

   private static double horizontalSpeed() {
      Vec3 motion = mc.player.getDeltaMovement();
      return Math.hypot(motion.x, motion.z);
   }

   private static void setSpeed(double speed, float yaw) {
      Vec3 motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(-Math.sin(Math.toRadians(yaw)) * speed, motion.y, Math.cos(Math.toRadians(yaw)) * speed);
   }

   private static void setMotionY(double y) {
      Vec3 motion = mc.player.getDeltaMovement();
      mc.player.setDeltaMovement(motion.x, y, motion.z);
   }

   private static Direction yawToFacing(float yaw) {
      if (yaw < -135.0F || yaw > 135.0F) {
         return Direction.NORTH;
      }
      return yaw < -45.0F ? Direction.EAST : (yaw < 45.0F ? Direction.SOUTH : Direction.WEST);
   }

   private static double distanceToEdge(Direction facing) {
      return switch (facing) {
         case NORTH -> mc.player.getZ() - Math.floor(mc.player.getZ());
         case EAST -> Math.ceil(mc.player.getX()) - mc.player.getX();
         case SOUTH -> Math.ceil(mc.player.getZ()) - mc.player.getZ();
         default -> mc.player.getX() - Math.floor(mc.player.getX());
      };
   }

  // ---- 原 swift/util/RotationUtil ----

   private static float wrapAngleDiff(float angle, float target) {
      return target + Mth.wrapDegrees(angle - target);
   }

   private static float clampAngle(float angle, float maxAngle) {
      maxAngle = Math.max(0.0F, Math.min(180.0F, maxAngle));
      if (angle > maxAngle) {
         return maxAngle;
      }
      return angle < -maxAngle ? -maxAngle : angle;
   }

   private static float smoothAngle(float angle, float smoothFactor) {
      return angle * (0.5F + 0.5F * (1.0F - Math.max(0.0F, Math.min(1.0F, smoothFactor + nextFloat(-0.1F, 0.1F)))));
   }

   private static float quantizeAngle(float angle) {
      return (float) ((double) angle - (double) angle % (double) 0.0096F);
   }

   private static float[] getRotationsTo(double targetX, double targetY, double targetZ, float currentYaw, float currentPitch) {
      return getRotations(targetX, targetY, targetZ, currentYaw, currentPitch, 180.0F, 0.0F);
   }

   private static float[] getRotations(double targetX, double targetY, double targetZ, float currentYaw, float currentPitch,
                                       float maxAngle, float smoothFactor) {
      double horizontalDistance = Math.sqrt(targetX * targetX + targetZ * targetZ);
      float yawDelta = Mth.wrapDegrees((float) (Math.atan2(targetZ, targetX) * 180.0 / Math.PI) - 90.0F - currentYaw);
      float pitchDelta = Mth.wrapDegrees((float) (-Math.atan2(targetY, horizontalDistance) * 180.0 / Math.PI) - currentPitch);
      yawDelta = Math.abs(yawDelta) <= 1.0F ? 0.0F : smoothAngle(clampAngle(yawDelta, maxAngle), smoothFactor);
      pitchDelta = Math.abs(pitchDelta) <= 1.0F ? 0.0F : smoothAngle(clampAngle(pitchDelta, maxAngle), smoothFactor);
      return new float[]{quantizeAngle(currentYaw + yawDelta), quantizeAngle(currentPitch + pitchDelta)};
   }

   private static BlockHitResult rayTrace(float yaw, float pitch, double distance) {
      Vec3 eye = mc.player.getEyePosition();
      Vec3 look = Vec3.directionFromRotation(pitch, yaw);
      Vec3 end = eye.add(look.x * distance, look.y * distance, look.z * distance);
      HitResult hit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
      return hit != null && hit.getType() == HitResult.Type.BLOCK ? (BlockHitResult) hit : null;
   }

  // ---- 原 RandomUtil ----

   private static final java.util.Random RANDOM = new java.util.Random();

   private static float nextFloat(float min, float max) {
      return min + (max - min) * RANDOM.nextFloat();
   }

   private static double nextDouble(double min, double max) {
      return min + (max - min) * RANDOM.nextDouble();
   }

  /** 原 BlockPos.distanceSqToCenter。 */
   private static double distSqToCenter(double x, double y, double z) {
      return distSqToCenter(x, y, z, new BlockPos(Mth.floor(mc.player.getX()), Mth.floor(mc.player.getY()), Mth.floor(mc.player.getZ())));
   }

   private static double distSqToCenter(double x, double y, double z, BlockPos pos) {
      double dx = (double) pos.getX() + 0.5 - x;
      double dy = (double) pos.getY() + 0.5 - y;
      double dz = (double) pos.getZ() + 0.5 - z;
      return dx * dx + dy * dy + dz * dz;
   }

   public record BlockData(BlockPos blockPos, Direction facing) {
   }
}
