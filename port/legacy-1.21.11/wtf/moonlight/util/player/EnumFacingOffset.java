package wtf.moonlight.util.player;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * 移植自 OpenRise 的 com.alan.clients.util.player.EnumFacingOffset：
 * 一次方块放置的朝向（要右键的面）以及从该放置面指向目标空气格的偏移。
 */
public class EnumFacingOffset {
   private final Direction enumFacing;
   private final Vec3 offset;

   public EnumFacingOffset(Direction enumFacing, Vec3 offset) {
      this.enumFacing = enumFacing;
      this.offset = offset;
   }

   public Direction getEnumFacing() {
      return this.enumFacing;
   }

   public Vec3 getOffset() {
      return this.offset;
   }
}
