package wtf.moonlight.mixin.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.events.misc.MouseOverEvent;
import wtf.moonlight.hook.Hooks;

/**
 * MouseOverEvent (1.8 EntityRenderer.getMouseOver reach): the entity reach of this crosshair pick. The range goes through
 * LocalPlayerExt.pickRange so the vanilla raycastHitResult signature (a ViaFabricPlus mixin target) stays unchanged.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftPickMixin {
    @Shadow public @Nullable LocalPlayer player;

    @Inject(method = "pick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;raycastHitResult(FLnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/HitResult;"))
    private void ed$mouseOver(float partialTicks, CallbackInfo ci) {
        MouseOverEvent event = Hooks.call(new MouseOverEvent(this.player.entityInteractionRange()));
        this.player.edPlayer().pickRange = event.getRange();
    }

    @Inject(method = "pick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;raycastHitResult(FLnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/HitResult;", shift = At.Shift.AFTER))
    private void ed$mouseOverEnd(float partialTicks, CallbackInfo ci) {
        this.player.edPlayer().pickRange = -1.0;
    }
}
