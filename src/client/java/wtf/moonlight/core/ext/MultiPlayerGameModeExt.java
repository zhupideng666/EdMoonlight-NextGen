package wtf.moonlight.core.ext;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** 1.8 PlayerControllerMP API on {@link MultiPlayerGameMode}. */
public interface MultiPlayerGameModeExt {
    /** 1.8 onPlayerRightClick (place/use against a block face); true if it did something. */
    default boolean onPlayerRightClick(LocalPlayer player, ClientLevel level, ItemStack stack, BlockPos pos, Direction side, Vec3 hit) {
        return ((MultiPlayerGameMode) this).useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, side, pos, false)).consumesAction();
    }

    default boolean getIsHittingBlock() {
        return ((MultiPlayerGameMode) this).isDestroying();
    }
}
