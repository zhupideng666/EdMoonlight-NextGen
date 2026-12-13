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
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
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

  /** NoFall Water (Edge AutoMLG): rotate + bucket right before vanilla handles this tick's input. */
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void ed$noFallWater(CallbackInfo ci) {
        var modules = wtf.moonlight.Client.INSTANCE.getModuleManager();
        if (modules != null) {
            modules.getModule(wtf.moonlight.module.impl.player.NoFall.class).beforeKeybinds();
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


  /**
  * LiquidBounce MultiActions：原版一旦 isUsingItem() 就吞掉攻击/使用/拾取点击。
  * 这里恒返回 false 让 handleKeybinds 走正常分支，再按选项清掉不该执行的点击：
  * use / pick 始终吞掉；攻击只有在 Attack While Using 关闭时才吞。
  */
    @ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0))
    private boolean ed$multiActionsAttackingWhileUsing(boolean original) {
        Minecraft self = (Minecraft) (Object) this;
        if (original && self.player != null) {
            if (!self.options.keyUse.isDown()) {
                self.gameMode.releaseUsingItem(self.player);
            }
            if (!wtf.moonlight.module.impl.misc.MultiActions.attackWhileUsing()) {
                while (self.options.keyAttack.consumeClick()) {
                }
            }
            while (self.options.keyPickItem.consumeClick()) {
            }
            while (self.options.keyUse.consumeClick()) {
            }
        }
        return false;
    }

  /** Break While Using：使用物品时仍可按住左键挖掘。 */
    @ModifyExpressionValue(method = "continueAttack", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"))
    private boolean ed$multiActionsBreakingWhileUsing(boolean original) {
        return original && !wtf.moonlight.module.impl.misc.MultiActions.breakWhileUsing();
    }

  /** Place While Breaking：挖方块时仍可右键放置。 */
    @ModifyExpressionValue(method = "startUseItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;isDestroying()Z"))
    private boolean ed$multiActionsPlacingWhileBreaking(boolean original) {
        return original && !wtf.moonlight.module.impl.misc.MultiActions.placeWhileBreaking();
    }

  /** WorldEvent (old, new) on world change. */
    @Inject(method = "setLevel", at = @At("HEAD"))
    private void ed$worldChange(ClientLevel level, CallbackInfo ci) {
        Hooks.call(new WorldEvent(this.level, level));
    }

  /**
  * 新等级就位后补上在 Login 之前被挡下的区块缓存中心包。中心包丢失时 ClientChunkCache 停在 (0,0)，
  * 服务端发来的区块会全部以 "not in the view range" 丢弃，加载地形卡在 100%。
  */
    @Inject(method = "setLevel", at = @At("TAIL"))
    private void ed$applyChunkCentre(ClientLevel level, CallbackInfo ci) {
        wtf.moonlight.util.packet.ChunkCenterCache.applyTo(level);
    }

  /** WorldEvent (old, null) when the world is left (disconnect, or cleared for a configuration phase). */
    @Inject(method = {"disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", "clearClientLevel"},
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void ed$worldLeave(CallbackInfo ci) {
        if (this.level != null) {
            Hooks.call(new WorldEvent(this.level, null));
        }
        wtf.moonlight.util.packet.ChunkCenterCache.clear();
    }
}
