package wtf.moonlight.component;

import com.cubk.EventTarget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.util.misc.InstanceAccess;

public final class SelectorDetectionComponent implements InstanceAccess {
   private static boolean selector;

   public static boolean selector() {
      return selector;
   }

   public static boolean selector(ItemStack itemStack) {
      if (itemStack == null || itemStack.isEmpty()) {
         return false;
      } else if (itemStack == mc.player.getMainHandItem()) {
         return selector();
      } else {
         return itemStack.getItem() instanceof PotionItem ? false : !trueName(itemStack).contains(itemStack.getHoverName().getString());
      }
   }

   public static boolean selector(int itemSlot) {
      return selector(mc.player.getInventory().getItem(itemSlot));
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.getItemStack() != null && !this.getItemStack().isEmpty()) {
         ItemStack itemStack = this.getItemStack();
         selector = !trueName(itemStack).contains(itemStack.getHoverName().getString());
      } else {
         selector = false;
      }
   }

   public ItemStack getItemStack() {
      return mc.player != null && mc.player.inventoryMenu != null
         ? mc.player.inventoryMenu.getSlot(this.getItemIndex() + 36).getItem()
         : null;
   }

   public int getItemIndex() {
      // EdMoonlight-TODO: 1.21 没有 1.8 自定义背包的 alternativeSlot/breakNotNative/alternativeCurrentItem 字段；需由背包任务提供等价状态。
      return mc.player.getInventory().getSelectedSlot();
   }

   public static String trueName(ItemStack itemStack) {
      String name = Component.translatable(itemStack.getItem().getDescriptionId()).getString().trim();
      // EdMoonlight-TODO: 1.21 刷怪蛋不再使用旧 EntityList 元数据命名，实体类型由物品组件决定。
      return name;
   }
}
