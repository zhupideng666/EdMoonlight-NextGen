package wtf.moonlight.module.impl.player.loadout;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.util.player.InventoryUtil;

/**
 * Ordering used when a rule has an amount: which items of the group are worth keeping.
 * Higher score = kept first. Ties fall back to the earlier inventory slot, which keeps the choice stable
 * between ticks (an unstable order would make the module drop a different piece every tick).
 */
public final class LoadoutScore {
   private LoadoutScore() {
   }

   /** Descending "keep me first" order for two stacks of the same rule. */
   public static int compare(RuleCondition condition, ItemStack a, int slotA, ItemStack b, int slotB) {
      int byScore = Double.compare(score(condition, b, slotB), score(condition, a, slotA));
      return byScore != 0 ? byScore : Integer.compare(slotA, slotB);
   }

   public static double score(RuleCondition condition, ItemStack stack, int slot) {
      if (stack == null || stack.isEmpty()) {
         return Double.NEGATIVE_INFINITY;
      }
      return switch (condition) {
         case SLOT -> -slot;
         case COUNT -> stack.getCount();
         case DURABILITY -> durability(stack);
         case BEST -> quality(stack);
         case TIER -> tier(stack) * 1.0E9 + quality(stack) * 100.0;
         default -> tier(stack) * 1.0E9 + quality(stack) * 100.0 + Math.min(99, stack.getCount());
      };
   }

  /**
  * Material rank — netherite 7 … wooden 2, everything else 1. Modded ids that spell the material in the path
  * get the same rank; an unknown modded sword still compares by {@link #quality} inside its tier.
  */
   public static int tier(ItemStack stack) {
      String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
      if (path.contains("netherite")) {
         return 7;
      }
      if (path.contains("diamond") || path.equals("turtle_helmet")) {
         return 6;
      }
      if (path.contains("iron") || path.contains("chainmail")) {
         return 5;
      }
      if (path.contains("golden") || path.contains("gold_")) {
         return 4;
      }
      if (path.contains("stone") || path.contains("copper")) {
         return 3;
      }
      if (path.contains("wooden") || path.contains("wood_") || path.contains("leather")) {
         return 2;
      }
      return 1;
   }

  /** Armor score / attack damage / tool efficiency; stackables score by nothing (count is the fallback). */
   public static double quality(ItemStack stack) {
      if (InventoryUtil.isArmor(stack)) {
         return InventoryUtil.getArmorScore(stack);
      }
      if (InventoryUtil.isSword(stack)) {
         return InventoryUtil.getItemDamage(stack);
      }
      if (InventoryUtil.isTool(stack)) {
         return InventoryUtil.getToolScore(stack);
      }
      return 0.0;
   }

   public static double durability(ItemStack stack) {
      int max = stack.getMaxDamage();
      return max <= 0 ? stack.getCount() * 1000.0 : max - stack.getDamageValue();
   }
}
