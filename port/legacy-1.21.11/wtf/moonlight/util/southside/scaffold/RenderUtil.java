package wtf.moonlight.util.southside.scaffold;

import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.engine.Draw3D;

/**
 * Southside RenderUtil.boundingESPBoxFilled / drawOutlinedBoundingBox，1.12 BufferBuilder → 1.8.9 WorldRenderer。
 * 原版用裸 GL11 开关混合/深度/纹理，这里改走 GlStateManager，免得状态缓存与实际 GL 状态不一致。
 */
public class RenderUtil implements InstanceAccess {
   public static AABB getSelectedBoundingBox(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      var shape = state.getShape(mc.level, pos);
      return shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
   }

   public static void boundingESPBoxFilled(AABB box, Color c) {
      Draw3D.filledBox(box, c.getRGB());
   }

   public static void drawOutlinedBoundingBox(AABB axisAlignedBB, float lineWidth, Color color) {
      Draw3D.outlineBox(axisAlignedBB, lineWidth, color.getRGB());
   }

   public static void drawOutlinedBoundingBox(BlockPos blockPos, float lineWidth, Color color) {
      if (mc.level.getBlockState(blockPos) != null) drawOutlinedBoundingBox(getSelectedBoundingBox(blockPos), lineWidth, color);
   }
}
