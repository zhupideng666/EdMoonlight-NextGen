package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.engine.Projection;
import wtf.moonlight.util.render.engine.RenderContext;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;

@ModuleInfo(
   name = "BedPlates",
   category = Categor.Visual
)
public class BedPlates extends Module {
   private static final int MAX_SIZE = 8;
   public final SliderValue distance = new SliderValue("Distance", 50.0F, 10.0F, 75.0F, 1.0F, this);
   public final SliderValue updateRate = new SliderValue("Update Rate", 1000.0F, 250.0F, 5000.0F, 250.0F, this);
   public final SliderValue layers = new SliderValue("Layers", 5.0F, 1.0F, 10.0F, 1.0F, this);
   private final BlockPos[] beds = new BlockPos[8];
   private final Set<Block>[] bedBlocks = new Set[8];
   private final TimerUtil timer = new TimerUtil();
   private ClientLevel scanLevel;
  // 1.8 的 wool / stained_hardened_clay / stained_glass / planks / log / log2 是带 meta 的单个方块；
  // 1.21 拆成了按颜色/木种的多个方块，见 normalize()：统一映射回 1.8 meta 0 时显示的那个方块
   private static final Set<Block> targetBlocks = Set.of(
      Blocks.WOOL.white(),
      Blocks.DYED_TERRACOTTA.white(),
      Blocks.STAINED_GLASS.white(),
      Blocks.OAK_PLANKS,
      Blocks.OAK_LOG,
      Blocks.ACACIA_LOG,
      Blocks.END_STONE,
      Blocks.OBSIDIAN,
      Blocks.BEDROCK
   );

  /** 把 1.21 的变体方块映射成 1.8 的对应方块（targetBlocks 里的条目），其它方块原样返回。 */
   private static Block normalize(BlockState state) {
      Block block = state.getBlock();
      if (state.is(BlockTags.WOOL)) {
         return Blocks.WOOL.white();
      } else if (state.is(BlockTags.TERRACOTTA) && block != Blocks.TERRACOTTA) {
         return Blocks.DYED_TERRACOTTA.white();
      } else if (block instanceof StainedGlassBlock) {
         return Blocks.STAINED_GLASS.white();
      } else if (state.is(BlockTags.PLANKS)) {
         return Blocks.OAK_PLANKS;
      } else if (block == Blocks.ACACIA_LOG || block == Blocks.DARK_OAK_LOG) {
  // 1.8 log2 = acacia / dark oak
         return Blocks.ACACIA_LOG;
      } else if (block == Blocks.OAK_LOG || block == Blocks.SPRUCE_LOG || block == Blocks.BIRCH_LOG || block == Blocks.JUNGLE_LOG) {
         return Blocks.OAK_LOG;
      } else {
         return block;
      }
   }

   private void clearBeds() {
      for (int i = 0; i < 8; i++) {
         this.beds[i] = null;
         this.bedBlocks[i] = new HashSet<>();
      }
   }

   @Override
   public void onEnable() {
      this.clearBeds();
      this.scanLevel = null;
   }

   @Override
   public void onDisable() {
      this.clearBeds();
      this.scanLevel = null;
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null || mc.level == null) {
         this.clearBeds();
         this.scanLevel = null;
         return;
      }

      if (this.scanLevel != mc.level) {
         this.scanLevel = mc.level;
         this.scanBeds();
         this.timer.reset();
         return;
      }

      if (this.timer.hasTimeElapsed((double)this.updateRate.getValue().floatValue())) {
         this.scanBeds();
         this.timer.reset();
      }
   }

   private void scanBeds() {
      BlockPos center = mc.player.blockPosition();
      int radius = this.distance.getValue().intValue();
      int minX = center.getX() - radius, maxX = center.getX() + radius;
      int minY = center.getY() - radius, maxY = center.getY() + radius;
      int minZ = center.getZ() - radius, maxZ = center.getZ() + radius;
      Set<BlockPos> candidates = new HashSet<>();
  // Beds no longer have block entities in 26.2. Section palettes let us skip
  // all sections without beds instead of querying millions of world positions.
      for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
         for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
            var chunk = mc.level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            var sections = chunk.getSections();
            for (int index = 0; index < sections.length; index++) {
               int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
               if (baseY > maxY || baseY + 15 < minY) continue;
               var section = sections[index];
               if (section.hasOnlyAir() || !section.maybeHas(state -> state.getBlock() instanceof BedBlock)) continue;
               for (int y = Math.max(0, minY - baseY); y <= Math.min(15, maxY - baseY); y++) {
                  for (int x = Math.max(0, minX - (chunkX << 4)); x <= Math.min(15, maxX - (chunkX << 4)); x++) {
                     for (int z = Math.max(0, minZ - (chunkZ << 4)); z <= Math.min(15, maxZ - (chunkZ << 4)); z++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (!(state.getBlock() instanceof BedBlock)) continue;
                        BlockPos pos = new BlockPos((chunkX << 4) + x, baseY + y, (chunkZ << 4) + z);
  // Normalize both halves to the foot, preserving distinct adjacent beds.
                        if (state.getValue(BedBlock.PART) == BedPart.HEAD) {
                           pos = pos.relative(state.getValue(BedBlock.FACING).getOpposite());
                        }
                        candidates.add(pos);
                     }
                  }
               }
            }
         }
      }
      List<BlockPos> nearest = new ArrayList<>(candidates);
      nearest.sort(Comparator.comparingDouble(pos -> mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5)));
      this.clearBeds();
      for (int i = 0; i < Math.min(MAX_SIZE, nearest.size()); i++) {
         BlockPos pos = nearest.get(i);
         this.find(pos.getX(), pos.getY(), pos.getZ(), i);
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      for (int index = 0; index < MAX_SIZE; index++) {
         BlockPos blockPos = this.beds[index];
         if (blockPos != null) {
  // Projection 用绝对世界坐标（1.8 是相对 viewerPos），不需要 setupCameraTransform
            double x = blockPos.getX();
            double y = blockPos.getY();
            double z = blockPos.getZ();
            AABB bb = new AABB(x, y, z, x + 1.0, y + 1.0, z + 1.0);
            double[][] vectors = new double[][]{
               {bb.minX, bb.minY, bb.minZ},
               {bb.minX, bb.maxY, bb.minZ},
               {bb.minX, bb.maxY, bb.maxZ},
               {bb.minX, bb.minY, bb.maxZ},
               {bb.maxX, bb.minY, bb.minZ},
               {bb.maxX, bb.maxY, bb.minZ},
               {bb.maxX, bb.maxY, bb.maxZ},
               {bb.maxX, bb.minY, bb.maxZ}
            };
            float[] position = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, -1.0F, -1.0F};

            for (double[] vec : vectors) {
               float[] projection = Projection.project2D(vec[0], vec[1], vec[2]);
               if (projection != null && projection[2] >= 0.0F && projection[2] < 1.0F) {
                  float pX = projection[0];
                  float pY = projection[1];
                  position[0] = Math.min(position[0], pX);
                  position[1] = Math.min(position[1], pY);
                  position[2] = Math.max(position[2], pX);
                  position[3] = Math.max(position[3], pY);
               }
            }

            if (position[2] >= position[0] && position[3] >= position[1]) {
               this.drawPlate(event.graphics(), position[0], position[1], (int)getDistance(blockPos) + "m", this.bedBlocks[index]);
            }
         }
      }
   }

  /**
  * 一张床的防御层标签：距离文字 + 每种防御方块一个物品图标（每个 20 宽）。x = 投影框左边（标签以它为中心），y = 投影框顶部。
  * HUD 坐标；ClickGUI 预览也调用它。
  */
   public void drawPlate(float x, float y, String distance, Iterable<Block> blocks) {
      GuiGraphicsExtractor graphics = RenderContext.graphics();
      if (graphics != null) {
         this.drawPlate(graphics, x, y, distance, blocks);
      }
   }

   private void drawPlate(GuiGraphicsExtractor graphics, float x, float y, String distance, Iterable<Block> blocks) {
      int count = 0;
      for (Block ignored : blocks) {
         count++;
      }

      float width = count * 20 + 4;
      float posX = x - width / 2.0F;
      float posY = y;
      Fonts.interMedium.get(15.0F).drawCenteredString(distance, posX + width / 2.0F, posY + 4.0F, -1);
      float curX = posX + 4.0F;

      for (Block block : blocks) {
         ItemStack stack = new ItemStack(block);
         int itemY = (int)(posY + Fonts.interMedium.get(15.0F).getHeight() + 8.0F);
  // GuiGraphicsExtractor owns the 26.2 GUI pipeline and its lighting/depth state.
  // Do not change the legacy GL emulation state here: it is shared by later HUD
  // elements and can otherwise leak into the next world frame on Vulkan.
         graphics.item(stack, (int)curX, itemY);
         graphics.itemDecorations(mc.font, stack, (int)curX, itemY, null);
         curX += 20.0F;
      }
   }

   private boolean find(double x, double y, double z, int index) {
      BlockPos bedPos = BlockPos.containing(x, y, z);
      Block bed = mc.level.getBlockState(bedPos).getBlock();
      this.bedBlocks[index].clear();
      this.beds[index] = null;
      {
         BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
         int layer = this.layers.getValue().intValue();

         for (int yOffset = 0; yOffset <= layer; yOffset++) {
            for (int xOffset = -layer; xOffset <= layer; xOffset++) {
               for (int zOffset = -layer; zOffset <= layer; zOffset++) {
                  pos.set(bedPos);
                  pos.move(xOffset, yOffset, zOffset);
                  Block blockAtOffset = normalize(mc.level.getBlockState(pos));
                  if (targetBlocks.contains(blockAtOffset)) {
                     this.bedBlocks[index].add(blockAtOffset);
                  }
               }
            }
         }

         if (bed instanceof BedBlock) {
            this.beds[index] = bedPos;
            return true;
         } else {
            return false;
         }
      }
   }

  /** 1.8 Entity.getDistance(BlockPos)（玩家脚下位置到方块角的距离）。 */
   private static double getDistance(BlockPos pos) {
      double x = mc.player.getX() - pos.getX();
      double y = mc.player.getY() - pos.getY();
      double z = mc.player.getZ() - pos.getZ();
      return Mth.sqrt((float)(x * x + y * y + z * z));
   }
}
