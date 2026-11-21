// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemAppleGold
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.DebugUtil;

@ModuleInfo(
   name = "ItemDetector",
   category = Categor.Misc
)
public class ItemDetector extends Module {
   private final BoolValue superAxe = new BoolValue("Super Axe", true, this);
   public final BoolValue gapple = new BoolValue("Gapple", true, this);
   private static boolean gappleState = false;
   private static final Set<RemotePlayer> superAxePlayers = new HashSet<>();
   private static final Map<RemotePlayer, Integer> gapplePlayers = new HashMap<>();
   private static final Map<RemotePlayer, Integer> enchGapplePlayers = new HashMap<>();

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.level == null) {
         return;
      }

      for (Entity entity : mc.level.players()) {
         if (entity instanceof RemotePlayer player && entity != mc.player) {
            ItemStack heldItem = player.getMainHandItem();
            if (this.superAxe.get() && !superAxePlayers.contains(player) && InventoryUtil.enchantLevel(heldItem, net.minecraft.world.item.enchantment.Enchantments.SHARPNESS) > 500) {
               superAxePlayers.add(player);
               DebugUtil.sendMessage("玩家 " + player.getName() + " 手上有秒人斧，你要是没有秒人斧你就等死吧哈哈！");
            }

            if (this.gapple.get()) {
               gappleState = true;
               gapplePlayers.putIfAbsent(player, 0);
               enchGapplePlayers.putIfAbsent(player, 0);

               if (InventoryUtil.isGoldenApple(player.getMainHandItem())) {
                  int stackSize = player.getMainHandItem().getCount();
                  // 1.8 附魔金苹果 = golden_apple meta 1；26.2 是单独的 ENCHANTED_GOLDEN_APPLE，耐久值恒为 0，
                  // 按耐久值分会把附魔金苹果算成普通金苹果（附魔数量永远 0，还会覆盖普通金苹果的数量）
                  if (player.getMainHandItem().is(net.minecraft.world.item.Items.GOLDEN_APPLE)) {
                     gapplePlayers.put(player, stackSize);
                  } else {
                     enchGapplePlayers.put(player, stackSize);
                  }
               }
            }
         }
      }
   }

   public static int getGappleFromPlayer(RemotePlayer player) {
      return gapplePlayers.getOrDefault(player, 0);
   }

   public static int getEnchGappleFromPlayer(RemotePlayer player) {
      return enchGapplePlayers.getOrDefault(player, 0);
   }

   public static boolean isSuperAxePlayer(RemotePlayer player) {
      return superAxePlayers.contains(player);
   }

   public static boolean getGappleState() {
      return gappleState;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      superAxePlayers.clear();
      gapplePlayers.clear();
      enchGapplePlayers.clear();
      gappleState = this.gapple.get();
   }

   @Override
   public void onDisable() {
      gappleState = false;
   }
}
