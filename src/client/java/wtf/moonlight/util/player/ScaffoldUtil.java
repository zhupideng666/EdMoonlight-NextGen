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
  /**
  * 1.8 blacklist. 1.8 blocks with metadata variants (carpet, stained glass pane, skull, banner, wooden/stone slab,
  * flowers, sapling, tall grass, trapdoors, stairs, fence gates, buttons, pressure plates, rails, walls) are one block
  * there and a family of blocks on 26.2: those are matched by class in {@link #isBlacklisted}.
  */
   static final List<Block> blacklistedBlocks = Arrays.asList(
      Blocks.AIR,
      Blocks.CAVE_AIR,
      Blocks.VOID_AIR,
      Blocks.WATER,
      Blocks.LAVA,
      Blocks.CHEST,
      Blocks.ENCHANTING_TABLE,
      Blocks.SNOW,
      Blocks.ICE,
      Blocks.PACKED_ICE,
      Blocks.COAL_ORE,
      Blocks.DIAMOND_ORE,
      Blocks.EMERALD_ORE,
      Blocks.TRAPPED_CHEST,
      Blocks.TORCH,
      Blocks.WALL_TORCH,
      Blocks.NOTE_BLOCK,
      Blocks.JUKEBOX,
      Blocks.TNT,
      Blocks.GOLD_ORE,
      Blocks.IRON_ORE,
      Blocks.LAPIS_ORE,
      Blocks.NETHER_QUARTZ_ORE,
      Blocks.REDSTONE_ORE,
      Blocks.LEVER,
      Blocks.TRIPWIRE,
      Blocks.TRIPWIRE_HOOK,
      Blocks.LILY_PAD,
      Blocks.RED_MUSHROOM,
      Blocks.BROWN_MUSHROOM,
      Blocks.VINE,
      Blocks.LADDER,
      Blocks.FURNACE,
      Blocks.SAND,
      Blocks.CACTUS,
      Blocks.DISPENSER,
      Blocks.DROPPER,
      Blocks.CRAFTING_TABLE,
      Blocks.PUMPKIN,
      Blocks.OAK_FENCE,
      Blocks.REDSTONE_TORCH,
      Blocks.REDSTONE_WALL_TORCH,
      Blocks.COBWEB,
      Blocks.GRAVEL,
      Blocks.DAYLIGHT_DETECTOR,
      Blocks.SOUL_SAND,
      Blocks.PISTON,
      Blocks.MOVING_PISTON,
      Blocks.PISTON_HEAD,
      Blocks.STICKY_PISTON,
      Blocks.ENDER_CHEST,
      Blocks.END_PORTAL,
      Blocks.END_PORTAL_FRAME,
      Blocks.DEAD_BUSH,
      Blocks.SLIME_BLOCK
   );

  /** 1.8 blacklist incl. the 26.2 families of 1.8 metadata blocks. */
   public static boolean isBlacklisted(Block block) {
      return blacklistedBlocks.contains(block)
         || block instanceof net.minecraft.world.level.block.AnvilBlock
         || block instanceof net.minecraft.world.level.block.CarpetBlock
         || block instanceof net.minecraft.world.level.block.IronBarsBlock // glass pane, stained glass pane, iron bars
         || block instanceof net.minecraft.world.level.block.AbstractSkullBlock
         || block instanceof net.minecraft.world.level.block.AbstractBannerBlock
         || block instanceof net.minecraft.world.level.block.SlabBlock // wooden_slab, stone_slab, stone_slab2 (+double)
         || block instanceof net.minecraft.world.level.block.StairBlock
         || block instanceof net.minecraft.world.level.block.FenceGateBlock
         || block instanceof net.minecraft.world.level.block.TrapDoorBlock
         || block instanceof net.minecraft.world.level.block.ButtonBlock
         || block instanceof net.minecraft.world.level.block.PressurePlateBlock
         || block instanceof net.minecraft.world.level.block.WeightedPressurePlateBlock
         || block instanceof net.minecraft.world.level.block.BaseRailBlock
         || block instanceof net.minecraft.world.level.block.FlowerBlock // red_flower, yellow_flower
         || block instanceof net.minecraft.world.level.block.SaplingBlock
         || block instanceof net.minecraft.world.level.block.TallGrassBlock // tallgrass (grass, fern)
         || block instanceof net.minecraft.world.level.block.WallBlock;
   }

   public static boolean canBePlacedOn(BlockPos blockPos) {
      BlockState state = mc.level.getBlockState(blockPos);
      return state.blocksMotion() && state.isSolid() && !state.isAir();
   }

   public static Vec3 getHitVecOptimized(BlockPos blockPos, Direction facing) {
      Vec3 eyes = mc.player.getEyePosition();
      return MathUtil.closestPointOnFace(new AABB(blockPos), facing, eyes);
   }

   public static boolean isBlockValid(ItemStack stack) {
      return stack.getItem() instanceof BlockItem blockItem && !isBlacklisted(blockItem.getBlock());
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
      if (!Client.INSTANCE.getModuleManager().getModule(Scaffold.class).mostBlocks()) {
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
      if (module.isEnabled() && module.previousBlock != null && module.previousBlock.getY() > mc.player.getY()) module.previousBlock = null;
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
            if (module.isEnabled() && newPos.equals(module.previousBlock)) return new Scaffold.PlaceData(newPos, facings[ix]);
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
