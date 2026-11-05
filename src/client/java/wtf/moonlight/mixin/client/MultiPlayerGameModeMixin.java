package wtf.moonlight.mixin.client;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.core.ext.MultiPlayerGameModeExt;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin implements MultiPlayerGameModeExt {
    /** AttackEvent: cancel = no attack packet and no local attack. */
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void ed$attack(Player player, Entity entity, CallbackInfo ci) {
        if (Hooks.call(new AttackEvent(entity)).isCancelled()) {
            ci.cancel();
        }
    }
}
