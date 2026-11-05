package wtf.moonlight.util.player;

import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.misc.InstanceAccess;

public class ScaffoldUtil implements InstanceAccess {
   private static int lastSelectedSlot = -1;
   private static long lastSwitchTime = 0L;
   static final List<Block> blacklistedBlocks = Arrays.asList(
      Blocks.AIR, Blocks.WATER, Blocks.LAVA, Blocks.OAK_SLAB, Blocks.CHEST, Blocks.ENCHANTING_TABLE, Blocks.WHITE_CARPET,
      Blocks.GLASS_PANE, Blocks.SKELETON_SKULL, Blocks.IRON_BARS, Blocks.SNOW, Blocks.ICE, Blocks.PACKED_ICE,
      Blocks.COAL_ORE, Blocks.DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.TRAPPED_CHEST, Blocks.TORCH, Blocks.ANVIL,
      Blocks.NOTE_BLOCK, Blocks.JUKEBOX, Blocks.TNT, Blocks.GOLD_ORE, Blocks.IRON_ORE, Blocks.LAPIS_ORE,
      Blocks.REDSTONE_ORE, Blocks.NETHER_QUARTZ_ORE, Blocks.OAK_PRESSURE_PLATE, Blocks.STONE_PRESSURE_PLATE,
      Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE, Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE, Blocks.STONE_BUTTON, Blocks.OAK_BUTTON,
      Blocks.LEVER, Blocks.SHORT_GRASS, Blocks.TRIPWIRE, Blocks.TRIPWIRE_HOOK, Blocks.RAIL, Blocks.LILY_PAD,
      Blocks.POPPY, Blocks.RED_MUSHROOM, Blocks.BROWN_MUSHROOM, Blocks.VINE, Blocks.OAK_TRAPDOOR, Blocks.DANDELION,
      Blocks.LADDER, Blocks.FURNACE, Blocks.SAND, Blocks.CACTUS, Blocks.DISPENSER, Blocks.DROPPER, Blocks.CRAFTING_TABLE,
      Blocks.PUMPKIN, Blocks.OAK_SAPLING, Blocks.COBBLESTONE_WALL, Blocks.OAK_FENCE, Blocks.ACTIVATOR_RAIL,
      Blocks.DETECTOR_RAIL, Blocks.POWERED_RAIL, Blocks.REDSTONE_TORCH, Blocks.ACACIA_STAIRS, Blocks.BIRCH_STAIRS,
      Blocks.BRICK_STAIRS, Blocks.DARK_OAK_STAIRS, Blocks.JUNGLE_STAIRS, Blocks.NETHER_BRICK_STAIRS, Blocks.OAK_STAIRS,
      Blocks.QUARTZ_STAIRS, Blocks.RED_SANDSTONE_STAIRS, Blocks.SANDSTONE_STAIRS, Blocks.SPRUCE_STAIRS,
      Blocks.STONE_BRICK_STAIRS, Blocks.STONE_STAIRS, Blocks.STONE_SLAB, Blocks.PETRIFIED_OAK_SLAB, Blocks.COBWEB,
      Blocks.GRAVEL, Blocks.DAYLIGHT_DETECTOR, Blocks.SOUL_SAND, Blocks.PISTON, Blocks.MOVING_PISTON, Blocks.PISTON_HEAD,
      Blocks.STICKY_PISTON, Blocks.IRON_TRAPDOOR, Blocks.ENDER_CHEST, Blocks.END_PORTAL, Blocks.END_PORTAL_FRAME,
      Blocks.WHITE_BANNER, Blocks.WHITE_WALL_BANNER, Blocks.DEAD_BUSH, Blocks.SLIME_BLOCK, Blocks.ACACIA_FENCE_GATE,
      Blocks.BIRCH_FENCE_GATE, Blocks.DARK_OAK_FENCE_GATE, Blocks.JUNGLE_FENCE_GATE, Blocks.SPRUCE_FENCE_GATE, Blocks.OAK_FENCE_GATE
   );

   public static boolean canBePlacedOn(BlockPos blockPos) {
      BlockState state = mc.level.getBlockState(blockPos);
      return state.blocksMotion() && state.isSolid() && !state.isAir();
   }

   public static Vec3 getHitVecOptimized(BlockPos blockPos, Direction facing) {
      Vec3 eyes = mc.player.getEyePosition();
      return MathUtil.closestPointOnFace(new AABB(blockPos), facing, eyes);
   }

   public static boolean isBlockValid(ItemStack stack) {
      return stack.getItem() instanceof BlockItem blockItem && !blacklistedBlocks.contains(blockItem.getBlock());
   }

   public static int getBlockCount() {
      int blockCount = 0;
      for (int i = 36; i < 45; i++) {
         ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
         if (!stack.isEmpty() && isBlockValid(stack)) blockCount += stack.getCount();
      }
      return blockCount;
   }

   public static int getAllBlockCount() {
      int blockCount = 0;
      for (int i = 9; i < 45; i++) {
         ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
         if (!stack.isEmpty() && isBlockValid(stack)) blockCount += stack.getCount();
      }
      return blockCount;
   }

   public static int getBlockSlot() {
      int slot = -1;
      int size = 0;
      if (getBlockCount() == 0) return -1;
      if (!Client.INSTANCE.getModuleManager().getModule(Scaffold.class).biggestStack.get()) {
         for (int i = 36; i < 45; i++) {
            Slot s = mc.player.inventoryMenu.getSlot(i);
            if (s.hasItem() && isBlockValid(s.getItem())) return i - 36;
         }
         return -1;
      }
      for (int ix = 36; ix < 45; ix++) {
         Slot s = mc.player.inventoryMenu.getSlot(ix);
         if (s.hasItem() && isBlockValid(s.getItem())) {
            int stackSize = s.getItem().getCount();
            if (ix - 36 == lastSelectedSlot && stackSize > 4) return lastSelectedSlot;
            if (stackSize > size && (size <= 4 || lastSelectedSlot == -1)) {
               size = stackSize;
               slot = ix;
            }
         }
      }
      long currentTime = System.currentTimeMillis();
      if (slot == -1 || currentTime - lastSwitchTime <= 200L && lastSelectedSlot != -1) return lastSelectedSlot != -1 ? lastSelectedSlot : 0;
      lastSelectedSlot = slot - 36;
      lastSwitchTime = currentTime;
      return lastSelectedSlot;
   }

   public static Scaffold.PlaceData grab(BlockPos b) {
      Direction[] invert = new Direction[]{Direction.UP, Direction.DOWN, Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST};
      BlockPos position = b.relative(Direction.DOWN);
      if (!mc.level.getBlockState(position).isAir()) return null;
      for (Direction offsets : Direction.values()) {
         BlockPos offset1 = position.relative(offsets);
         if (!mc.level.getBlockState(offset1).isAir()) return new Scaffold.PlaceData(offset1, invert[offsets.ordinal()]);
      }
      BlockPos[] positions = new BlockPos[]{new BlockPos(-1, 0, 0), new BlockPos(1, 0, 0), new BlockPos(0, 0, -1), new BlockPos(0, 0, 1)};
      for (BlockPos offset : positions) {
         BlockPos offsetPos = position.offset(offset);
         if (mc.level.getBlockState(offsetPos).isAir()) {
            for (Direction facing : Direction.values()) {
               BlockPos offset2 = offsetPos.relative(facing);
               if (!mc.level.getBlockState(offset2).isAir()) return new Scaffold.PlaceData(offset2, invert[facing.ordinal()]);
            }
         }
      }
      return null;
   }

   public static Scaffold.PlaceData getPlaceData(BlockPos pos) {
      Direction[] facings = new Direction[]{Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH, Direction.UP};
      BlockPos[] offsets = new BlockPos[]{new BlockPos(-1, 0, 0), new BlockPos(1, 0, 0), new BlockPos(0, 0, 1), new BlockPos(0, 0, -1), new BlockPos(0, -1, 0)};
      Scaffold module = Client.INSTANCE.getModuleManager().getModule(Scaffold.class);
      if (module.isEnabled() && !module.smoothRotations.get() && module.previousBlock != null && module.previousBlock.getY() > mc.player.getY()) module.previousBlock = null;
      for (int i = 0; i < offsets.length; i++) {
         BlockPos blockPos = pos.offset(offsets[i]);
         if (canBePlacedOn(blockPos)) return new Scaffold.PlaceData(blockPos, facings[i]);
      }
      BlockPos posBelow = pos.below();
      if (canBePlacedOn(posBelow)) return new Scaffold.PlaceData(posBelow, Direction.UP);
      for (BlockPos offset : offsets) {
         BlockPos blockPos = pos.offset(offset);
         for (int ix = 0; ix < offsets.length; ix++) {
            BlockPos blockPos1 = blockPos.offset(offsets[ix]);
            if (canBePlacedOn(blockPos1)) return new Scaffold.PlaceData(blockPos1, facings[ix]);
         }
      }
      for (int lastCheck = 0; lastCheck < 2; lastCheck++) {
         for (int ix = 0; ix < offsets.length; ix++) {
            BlockPos newPos = pos.offset(offsets[ix]);
            BlockState state = mc.level.getBlockState(newPos);
            if (module.isEnabled() && !module.smoothRotations.get() && newPos.equals(module.previousBlock)) return new Scaffold.PlaceData(newPos, facings[ix]);
            if (lastCheck != 0 && !state.canBeReplaced() && isInteractable(state.getBlock())) return new Scaffold.PlaceData(newPos, facings[ix]);
         }
      }
      return null;
   }

   private static boolean isInteractable(Block block) {
      return !(block instanceof FurnaceBlock) && !(block instanceof FenceGateBlock) && !(block instanceof ChestBlock)
         && !(block instanceof EnderChestBlock) && !(block instanceof EnchantingTableBlock) && !(block instanceof BrewingStandBlock)
         && !(block instanceof BedBlock) && !(block instanceof DispenserBlock) && !(block instanceof HopperBlock)
         && !(block instanceof AnvilBlock) && block != Blocks.CRAFTING_TABLE;
   }

   public static boolean isContainer(Block block) {
      return block instanceof FurnaceBlock || block instanceof FenceGateBlock || block == Blocks.CRAFTING_TABLE
         || block instanceof ChestBlock || block instanceof EnderChestBlock || block instanceof EnchantingTableBlock
         || block instanceof BrewingStandBlock || block instanceof BedBlock || block instanceof DispenserBlock
         || block instanceof HopperBlock || block instanceof AnvilBlock;
   }
}
