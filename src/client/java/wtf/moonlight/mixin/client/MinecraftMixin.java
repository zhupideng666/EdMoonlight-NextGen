package wtf.moonlight.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Inventory;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow public @Nullable ClientLevel level;

    /** While spoofing, hotbar keys only change the slot restored when spoofing ends. */
    @Redirect(method = "handleKeybinds", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V"))
    private void ed$spoofedHotbarSelect(Inventory inventory, int slot) {
        if (!wtf.moonlight.component.SpoofSlotComponent.handleUserSelect(slot)) {
            inventory.setSelectedSlot(slot);
        }
    }

    /** RightClickEvent: cancel = no use/place this click. */
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ed$rightClick(CallbackInfo ci) {
        if (Boolean.getBoolean("edmoonlight.debugUse")) {
            Minecraft mc = (Minecraft) (Object) this;
            String hit = mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b
                ? b.getBlockPos().toShortString() + "/" + b.getDirection() + " inside=" + b.isInside() + " loc=" + b.getLocation()
                : String.valueOf(mc.hitResult);
            org.apache.logging.log4j.LogManager.getLogger("EdDebug").info("[use] startUseItem t={} hit={} pos={} yaw/pitch={}/{} destroying={} busy={}",
                mc.player.tickCount, hit, mc.player.position(), mc.player.getYRot(), mc.player.getXRot(), mc.gameMode.isDestroying(), mc.player.isHandsBusy());
        }
        if (Hooks.call(new RightClickEvent()).isCancelled()) {
            ci.cancel();
        }
    }

    /** WorldEvent (old, new) on world change. */
    @Inject(method = "setLevel", at = @At("HEAD"))
    private void ed$worldChange(ClientLevel level, CallbackInfo ci) {
        Hooks.call(new WorldEvent(this.level, level));
    }

    /** WorldEvent (old, null) when the world is left (disconnect, or cleared for a configuration phase). */
    @Inject(method = {"disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", "clearClientLevel"},
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void ed$worldLeave(CallbackInfo ci) {
        if (this.level != null) {
            Hooks.call(new WorldEvent(this.level, null));
        }
    }
}
