package wtf.moonlight.mixin.client;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.player.PacketBreak;
import wtf.moonlight.core.ext.PacketBreakGameModeExt;

@Mixin(MultiPlayerGameMode.class)
public abstract class PacketBreakGameModeMixin implements PacketBreakGameModeExt {
    @Shadow private boolean isDestroying;
    @Shadow private BlockPos destroyBlockPos;
    @Shadow private float destroyProgress;
    @Shadow private float destroyTicks;

    @Override
    public void ed$finishPacketBreak(BlockPos pos) {
        if (pos.equals(this.destroyBlockPos)) {
            this.isDestroying = false;
            this.destroyProgress = this.destroyTicks = 0;
        }
    }

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void ed$packetBreakProgress(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        var modules = Client.INSTANCE.getModuleManager();
        PacketBreak module = modules == null ? null : modules.getModule(PacketBreak.class);
        if (module != null && module.controls(pos)) cir.setReturnValue(false);
    }
}
