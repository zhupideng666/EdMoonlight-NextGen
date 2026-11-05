// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
   private static final ArrayList<RemotePlayer> superAxePlayers = new ArrayList<>();
   private static List<Map<RemotePlayer, Integer>> gapplePlayers = new ArrayList<>();
   private static List<Map<RemotePlayer, Integer>> enchGapplePlayers = new ArrayList<>();

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      for (Entity entity : mc.level.entitiesForRendering()) {
         if (entity instanceof RemotePlayer player && !player.equals(mc.player)) {
            ItemStack heldItem = player.getMainHandItem();
            if (this.superAxe.get() && !superAxePlayers.contains(player) && InventoryUtil.enchantLevel(heldItem, net.minecraft.world.item.enchantment.Enchantments.SHARPNESS) > 500) {
               superAxePlayers.add(player);
               DebugUtil.sendMessage("玩家 " + player.getName() + " 手上有秒人斧，你要是没有秒人斧你就等死吧哈哈！");
            }

            if (this.gapple.get()) {
               gappleState = true;
               if (gapplePlayers.stream().noneMatch(item -> item.containsKey(player))) {
                  Map<RemotePlayer, Integer> itemInit = new HashMap<>();
                  itemInit.put(player, 0);
                  gapplePlayers.add(itemInit);
               }

               if (enchGapplePlayers.stream().noneMatch(item -> item.containsKey(player))) {
                  Map<RemotePlayer, Integer> itemInit = new HashMap<>();
                  itemInit.put(player, 0);
                  enchGapplePlayers.add(itemInit);
               }

               if (InventoryUtil.isGoldenApple(player.getMainHandItem())) {
                  int stackSize = player.getMainHandItem().getCount();
                  if (player.getMainHandItem().getDamageValue() == 0) {
                     for (Map<RemotePlayer, Integer> mapOtherPlayer : gapplePlayers) {
                        if (mapOtherPlayer.containsKey(player)) {
                           mapOtherPlayer.put(player, stackSize);
                        }
                     }
                  } else {
                     for (Map<RemotePlayer, Integer> mapOtherPlayerx : enchGapplePlayers) {
                        if (mapOtherPlayerx.containsKey(player)) {
                           mapOtherPlayerx.put(player, stackSize);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public static int getGappleFromPlayer(RemotePlayer player) {
      for (Map<RemotePlayer, Integer> mapOtherPlayer : gapplePlayers) {
         Integer gappleCount = mapOtherPlayer.get(player);
         if (gappleCount != null) {
            return gappleCount;
         }
      }

      return 0;
   }

   public static int getEnchGappleFromPlayer(RemotePlayer player) {
      for (Map<RemotePlayer, Integer> mapOtherPlayer : enchGapplePlayers) {
         Integer gappleCount = mapOtherPlayer.get(player);
         if (gappleCount != null) {
            return gappleCount;
         }
      }

      return 0;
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
