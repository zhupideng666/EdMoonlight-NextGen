package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.InventoryUtil;

/**
 * LiquidBounce DisablerVulcanRiptide：副手拿激流三叉戟时，每 20 tick 发一次副手使用 + RELEASE_USE_ITEM。
 * Vulcan 对激流冲刺放宽移动检测，这样一直处于“刚用过激流”的豁免里。需要 1.13+ 服务端和副手激流三叉戟。
 */
public class VulcanRiptideDisabler extends Mode<Disabler> {
   private int ticks;
   private boolean warned;

   public VulcanRiptideDisabler(String name, Disabler parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.ticks = 0;
      this.warned = false;
   }

   private static boolean hasRiptide() {
      ItemStack offhand = mc.player.getOffhandItem();
      return offhand.getItem() == Items.TRIDENT && InventoryUtil.enchantLevel(offhand, Enchantments.RIPTIDE) > 0;
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      if (!hasRiptide()) {
         if (!this.warned) {
            DebugUtil.sendMessage("Vulcan Riptide: 副手需要激流三叉戟");
            this.warned = true;
         }

         this.ticks = 0;
         return;
      }

      this.warned = false;
      if (++this.ticks >= 20) {
         this.ticks = 0;
         PacketUtils.useItem(InteractionHand.OFF_HAND);
         PacketUtils.sendPacket(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
      }
   }
}
