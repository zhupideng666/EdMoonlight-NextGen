package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.component.SpoofSlotComponent;

/**
 * 1.8 ItemRenderer.updateEquippedItem: the first-person hand shows SpoofSlotComponent.getSpoofedStack() (the item from
 * before a silent switch, or a visual override such as ArmorBreaker Spoof) instead of the slot that is really selected.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack ed$spoofedHand(ItemStack real) {
        if (!SpoofSlotComponent.isSpoofing() && !SpoofSlotComponent.hasVisualOverride()) {
            return real;
        }
        ItemStack spoofed = SpoofSlotComponent.getSpoofedStack();
        return spoofed == null ? ItemStack.EMPTY : spoofed;
    }
}
