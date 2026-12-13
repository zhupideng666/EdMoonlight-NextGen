package wtf.moonlight.component;

import com.cubk.EventTarget;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;

public class SpoofSlotComponent implements InstanceAccess {
   private static int spoofedSlot;
  /**
  * 1.8：spoof 期间玩家"看到"的槽位（手部/快捷栏高亮），同时也是结束后切回的槽位。玩家按数字键/滚轮改的就是它，
  * 所以切换物品立刻能看到，真实手持槽位（发包用）不动。
  */
   private static int prevSlot;
   private static boolean spoofing;
   private static final Map<Object, Integer> owners = new LinkedHashMap<>();
  /** ArmorBreaker Spoof 模式用的持续视觉覆盖：手部第一人称渲染始终显示该物品（背包里最好的剑），
  * 不影响真实槽位与收发包，优先级高于瞬时 spoof。 */
   private static ItemStack visualOverride;
  /**
  * 静默切槽/切回原物品时不要播原版的切物品动画。那一抖是第一人称手把人放下再抬起来，模块关掉时会看到“手臂动一下”。
  */
   private static boolean instantSwap;

   public static void requestInstantSwap() {
      instantSwap = true;
   }

   public static boolean consumeInstantSwap() {
      boolean requested = instantSwap;
      instantSwap = false;
      return requested;
   }

  /**
  * 以 owner 为单位记录 spoof：多个模块同时 spoof 时，只有第一个开始的会记录原槽位，
  * 某个模块结束时只移除自己的 spoof（手里切到仍在 spoof 的最后一个模块的槽位），
  * 全部结束后才切回原物品。未持有 spoof 的模块调用 stop 不做任何事。
  */
   public static void startSpoofing(Object owner, int slot) {
      if (owners.isEmpty()) {
         prevSlot = mc.player.getInventory().getSelectedSlot();
      }

      owners.remove(owner);
      owners.put(owner, slot);
      spoofing = true;
      mc.player.getInventory().setSelectedSlot(slot);
   }

   public static void stopSpoofing(Object owner) {
      if (owners.remove(owner) != null) {
         restore();
      }
   }

  /** 强制结束所有 spoof 并切回原物品（换世界时用）。 */
   public static void stopAll() {
      if (!owners.isEmpty()) {
         owners.clear();
         restore();
      }
      visualOverride = null;
   }

  /**
  * 玩家手动切换物品（数字键）。spoof 期间改视觉物品和结束后切回的槽位（1.8 同一个 prevSlot），
  * 不动真实手持槽位；返回 true 表示已被 spoof 接管。
  */
   public static boolean handleUserSelect(int slot) {
      if (!spoofing) {
         return false;
      }

      prevSlot = Math.floorMod(slot, 9);
      return true;
   }

  /** 玩家滚轮切换物品，规则同 {@link #handleUserSelect(int)}，方向与原版滚轮一致。 */
   public static boolean handleUserScroll(int direction) {
      if (!spoofing) {
         return false;
      }

      prevSlot = Math.floorMod(prevSlot - Integer.signum(direction), 9);
      return true;
   }

   private static void restore() {
      instantSwap = true;
      if (owners.isEmpty()) {
         spoofing = false;
         if (mc.player != null) {
            mc.player.getInventory().setSelectedSlot(prevSlot);
         }
      } else if (mc.player != null) {
         int last = prevSlot;
         for (int slot : owners.values()) {
            last = slot;
         }

         mc.player.getInventory().setSelectedSlot(last);
      }
   }

   public static int getSpoofedSlot() {
      return spoofing ? prevSlot : mc.player.getInventory().getSelectedSlot();
   }

   public static ItemStack getSpoofedStack() {
      return visualOverride != null
         ? visualOverride
         : spoofing ? mc.player.getInventory().getItem(prevSlot) : mc.player.getInventory().getSelectedItem();
   }

   public static void setVisualOverride(ItemStack stack) {
      visualOverride = stack;
   }

   public static void clearVisualOverride() {
      visualOverride = null;
   }

   public static boolean hasVisualOverride() {
      return visualOverride != null;
   }

  /**
  * 真实手持槽位：spoof 期间玩家真正持有/使用的槽位（即 {@code inventory.currentItem}）。
  * 注意与 {@link #getSpoofedSlot()} 的区别：后者返回玩家看到的槽位（prevSlot）。
  */
   public static int getRealSlot() {
      return mc.player.getInventory().getSelectedSlot();
   }

  /**
  * 真实手持物品：spoof 期间玩家真正持有/使用的 ItemStack（{@code inventory.currentItem} 对应的物品）。
  * 注意与 {@link #getSpoofedStack()} 的区别：后者返回第一人称手部实际渲染的视觉物品。
  */
   public static ItemStack getRealHeldItem() {
      return mc.player.getInventory().getSelectedItem();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      stopAll();
   }

  /** 模块被关掉却没调 stop 时，清掉它残留的 spoof，避免一直卡在 spoof 状态。 */
   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.player != null && owners.keySet().removeIf(owner -> owner instanceof Module module && !module.isEnabled())) {
         restore();
      }
   }

   public static boolean isSpoofing() {
      return spoofing;
   }
}
