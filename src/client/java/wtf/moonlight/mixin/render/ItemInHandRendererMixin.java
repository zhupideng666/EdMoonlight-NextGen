package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;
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

    @Shadow private float mainHandHeight;
    @Shadow private float oMainHandHeight;
    @Shadow private net.minecraft.world.item.ItemStack mainHandItem;

  /**
  * 静默切槽结束后切回原物品：原版会把这个变化当成换物品，把手压下去再抬起来播一遍切换动画，关掉模块那一下看到的
  * “手臂动一下”就是它。这里直接把人放到满高度、把显示物品换成新的，省掉这次动画。
  */
    @Inject(method = "tick", at = @At("TAIL"))
    private void ed$instantSwap(CallbackInfo ci) {
        if (!SpoofSlotComponent.consumeInstantSwap()) {
            return;
        }
        net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null) {
            this.mainHandItem = player.getMainHandItem();
            this.mainHandHeight = 1.0F;
            this.oMainHandHeight = 1.0F;
        }
    }

  /**
  * Animations / KillAura blocking display (1.8 ItemRenderer.renderItemInFirstPerson): the right main hand with an item
  * is drawn by the client with the 1.8 transforms; maps and the bare arm stay vanilla.
  */
    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void ed$firstPerson(AbstractClientPlayer player, float frameInterp, float xRot, InteractionHand hand, float attack, ItemStack stack,
                                float inverseArmHeight, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (hand == InteractionHand.OFF_HAND && Hooks.handler().hideSwordBlockShield(player, stack)) {
            ci.cancel();
            return;
        }
        if (player.isScoping() || hand != InteractionHand.MAIN_HAND || player.getMainArm() != HumanoidArm.RIGHT
            || stack.isEmpty() || stack.has(DataComponents.MAP_ID)) {
            return;
        }
        pose.pushPose();
        boolean drawn = Hooks.handler().renderFirstPersonItem(player, stack, frameInterp, inverseArmHeight, this.mainHandHeight, attack, pose, collector, light);
        pose.popPose();
        if (drawn) {
            ci.cancel();
        }
    }
}
