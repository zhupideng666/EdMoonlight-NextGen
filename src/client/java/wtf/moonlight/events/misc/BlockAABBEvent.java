package wtf.moonlight.events.misc;

import com.cubk.impl.CancellableEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

public class BlockAABBEvent extends CancellableEvent {
   private final CollisionGetter world;
   private final BlockState blockState;
   private final BlockPos blockPos;
   private VoxelShape shape;

   public CollisionGetter getWorld() {
      return this.world;
   }

   public Block getBlock() {
      return this.blockState.getBlock();
   }

   public BlockState getBlockState() {
      return this.blockState;
   }

   public BlockPos getBlockPos() {
      return this.blockPos;
   }

   public VoxelShape getShape() {
      return this.shape;
   }

   public void setShape(VoxelShape shape) {
      this.shape = shape;
   }

  /** 1.8 API: the collision box in world coordinates, or null when the block has no collision. */
   public net.minecraft.world.phys.AABB getBoundingBox() {
      return this.shape.isEmpty() ? null : this.shape.bounds().move(this.blockPos);
   }

  /** 1.8 API: replace the collision with one world-space box (null = no collision). */
   public void setBoundingBox(net.minecraft.world.phys.AABB worldBox) {
      this.shape = worldBox == null
         ? net.minecraft.world.phys.shapes.Shapes.empty()
         : net.minecraft.world.phys.shapes.Shapes.create(worldBox.move(-this.blockPos.getX(), -this.blockPos.getY(), -this.blockPos.getZ()));
   }

   public BlockAABBEvent(CollisionGetter world, BlockState blockState, BlockPos blockPos, VoxelShape shape) {
      this.world = world;
      this.blockState = blockState;
      this.blockPos = blockPos;
      this.shape = shape;
   }
}
