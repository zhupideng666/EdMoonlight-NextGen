package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.engine.Projection;
import wtf.moonlight.util.render.engine.RenderContext;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import com.cubk.EventTarget;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.RenderHelper;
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
   private final Set<BlockPos> retardedList = new HashSet<>();
   private final TimerUtil timer = new TimerUtil();
   private final BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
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
      this.retardedList.clear();
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.timer.hasTimeElapsed((double)this.updateRate.getValue().floatValue())) {
         this.clearBeds();
         if (mc.player != null && mc.level != null) {
            int radius = this.distance.getValue().intValue();
            int ind = 0;
            BlockPos center = mc.player.blockPosition();

            for (int y = radius; y >= -radius; y--) {
               for (int x = -radius; x <= radius; x++) {
                  for (int z = -radius; z <= radius; z++) {
                     this.mutable.set(center);
                     BlockPos pos = this.mutable.move(x, y, z);
                     Block bl = mc.level.getBlockState(pos).getBlock();
                     if (!this.retardedList.contains(pos) && ind < 8 && bl instanceof BedBlock) {
                        boolean found = this.find(pos.getX(), pos.getY(), pos.getZ(), ind);
                        if (found) {
                           this.retardedList.add(pos.north());
                           this.retardedList.add(pos.south());
                           this.retardedList.add(pos.east());
                           this.retardedList.add(pos.west());
                           ind++;
                        }
                     }
                  }
               }
            }

            this.timer.reset();
         }
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      int index = 0;

      for (BlockPos blockPos : this.beds) {
         if (blockPos != null && this.beds[index] != null) {
            // Projection 用绝对世界坐标（1.8 是相对 viewerPos），不需要 setupCameraTransform
            double x = blockPos.getX();
            double y = blockPos.getY();
            double z = blockPos.getZ();
            AABB bb = new AABB(x, y - 1.0, z, x, y + 1.0, z);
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

            this.drawPlate(position[0], position[1], (int)getDistance(blockPos) + "m", this.bedBlocks[index]);
            index++;
         }
      }
   }

   /**
    * 一张床的防御层标签：距离文字 + 每种防御方块一个物品图标（每个 20 宽）。x = 投影框左边（标签以它为中心），y = 投影框顶部。
    * HUD 坐标；ClickGUI 预览也调用它。
    */
   public void drawPlate(float x, float y, String distance, Iterable<Block> blocks) {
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
         GlStateManager.pushMatrix();
         RenderHelper.enableGUIStandardItemLighting();
         GlStateManager.disableAlpha();
         GlStateManager.clear(256);
         GlStateManager.disableLighting();
         GlStateManager.disableDepth();
         GlStateManager.disableBlend();
         GlStateManager.enableLighting();
         GlStateManager.enableDepth();
         GlStateManager.disableLighting();
         GlStateManager.disableDepth();
         GlStateManager.disableTexture2D();
         GlStateManager.disableAlpha();
         GlStateManager.disableBlend();
         GlStateManager.enableBlend();
         GlStateManager.enableAlpha();
         GlStateManager.enableTexture2D();
         GlStateManager.enableLighting();
         GlStateManager.enableDepth();
         RenderContext.graphics().item(stack, (int)curX, (int)(posY + Fonts.interMedium.get(15.0F).getHeight() + 8.0F));
         RenderContext.graphics().itemDecorations(mc.font, stack, (int)curX, (int)(posY + Fonts.interMedium.get(15.0F).getHeight() + 8.0F), null);
         GlStateManager.enableAlpha();
         RenderHelper.disableStandardItemLighting();
         GlStateManager.popMatrix();
         curX += 20.0F;
      }
   }

   private boolean find(double x, double y, double z, int index) {
      BlockPos bedPos = BlockPos.containing(x, y, z);
      Block bed = mc.level.getBlockState(bedPos).getBlock();
      this.bedBlocks[index].clear();
      this.beds[index] = null;
      if (Arrays.asList(this.beds).contains(bedPos)) {
         return false;
      } else {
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
