package wtf.moonlight.mixin.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.module.impl.visual.MoonShadows;

/** Moonlight shadows: tells the shadow voxel grid which sections changed (no-ops while Moonlight is off). */
@Mixin(ClientLevel.class)
public abstract class ClientLevelShadowMixin {
    @Inject(method = "sendBlockUpdated", at = @At("HEAD"))
    private void ed$shadowBlock(BlockPos pos, BlockState old, BlockState current, int updateFlags, CallbackInfo ci) {
        MoonShadows.markBlock(pos.getX(), pos.getY(), pos.getZ());
    }

    @Inject(method = "setSectionDirtyWithNeighbors", at = @At("HEAD"))
    private void ed$shadowSection(int chunkX, int chunkY, int chunkZ, CallbackInfo ci) {
        MoonShadows.markSection(chunkX, chunkY, chunkZ);
    }

    @Inject(method = "setSectionRangeDirty", at = @At("HEAD"))
    private void ed$shadowRange(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, CallbackInfo ci) {
        // large ranges (whole chunks) are capped: the slow refresh in MoonShadows catches the rest
        if ((long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1) > 512) return;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    MoonShadows.markSection(x, y, z);
                }
            }
        }
    }
}
