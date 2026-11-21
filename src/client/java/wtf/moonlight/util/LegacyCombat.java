package wtf.moonlight.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import wtf.moonlight.util.player.InventoryUtil;

public final class LegacyCombat {
    private LegacyCombat() {
    }

    public static boolean isSwordBlocking(LivingEntity entity, ItemStack stack) {
        if (!isLegacyServer() || !entity.isUsingItem() || !InventoryUtil.isSword(stack)) {
            return false;
        }
        // Direct legacy connections use the sword; server-side Via exposes the same block as offhand shield use.
        return entity.getUsedItemHand() == InteractionHand.MAIN_HAND
            ? InventoryUtil.isSword(entity.getUseItem())
            : entity.getUseItem().is(Items.SHIELD) && InventoryUtil.isSword(entity.getMainHandItem());
    }

    /** The inventory layout survives server-side Via translation even when the entry protocol is modern. */
    public static boolean isLegacyServer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer() || mc.getConnection() == null) {
            return false;
        }
        int slots = mc.getConnection().edPlayerInventorySlots();
        if (slots >= 46) {
            return false;
        }
        return slots == 45 || slots == -1 && ProtocolUtil.isOlderThanOrEqual1_8();
    }

    /** Hide legacy virtual shields only; the rendered stack can lag behind equipment. */
    public static boolean shouldHideOffhandShield(ItemStack renderedOffhand, boolean hideShield) {
        return hideShield
            && renderedOffhand != null
            && renderedOffhand.is(Items.SHIELD)
            && isLegacyServer();
    }
}
