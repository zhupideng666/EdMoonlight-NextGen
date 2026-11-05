package wtf.moonlight.util.southside.scaffold;

import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.DiscardedPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.packet.PacketUtils;

/** Southside InventoryUtil 中 Scaffold 用到的方法（switchBlock / isFullBlock / swap），1.12 → 1.8.9。 */
public class InventoryUtil implements InstanceAccess {
   public static boolean isFullBlock(ItemStack stack) {
      // 1.12 的空 ItemStack 对应 1.8.9 的 null；另外 1.8.9 放完最后一个后手里会残留 stackSize=0 的栈（1.12 会变成 EMPTY），也视为空
      return stack != null && !stack.isEmpty() && stack.getItem() instanceof BlockItem itemBlock && itemBlock.getBlock().defaultBlockState().isSolidRender();
   }

   public static void swap(int slot, int hSlot) {
      // ContainerInput.SWAP = mode 2
      wtf.moonlight.util.player.InventoryUtil.click(mc.player.inventoryMenu.containerId, slot, hSlot, ContainerInput.SWAP);
      PacketUtils.sendPacketNoEvent(new ServerboundCustomPayloadPacket(new DiscardedPayload(Identifier.fromNamespaceAndPath("test", "test"))));
   }

   public static boolean switchBlock() {
      if (isFullBlock(mc.player.getMainHandItem())) return true;
      int bestSlot = -1;
      int count = 0;
      for (int i = 36; i <= 44; i++) {
         ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
         if (isFullBlock(stack) && (bestSlot == -1 || stack.getCount() > count)) {
            bestSlot = i - 36;
            count = stack.getCount();
         }
      }
      if (bestSlot == -1) return false;
      if (bestSlot != mc.player.getInventory().getSelectedSlot()) mc.player.getInventory().setSelectedSlot(bestSlot);
      return true;
   }
}
