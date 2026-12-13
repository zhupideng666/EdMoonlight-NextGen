package wtf.moonlight.module.impl.player.loadout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * One loadout rule. A rule can hold several {@link ItemFilter}s — that is what "merge" does in the panel:
 * the union matches, and the rule's amount / condition apply to the group as a whole.
 *
 * <p>Identity is the filter union only ({@link #id()}), so a rule keeps its identity (and its place in the list)
 * while its amount, condition or enabled state is edited.
 */
public final class LoadoutRule {
   private final String id;
   private final List<ItemFilter> filters;
   private final RuleCondition condition;
   private final int amount;
   private final boolean enabled;

   public LoadoutRule(List<ItemFilter> filters, RuleCondition condition, int amount, boolean enabled) {
      List<ItemFilter> unique = new ArrayList<>();
      for (ItemFilter filter : filters) {
         if (filter != null && !unique.contains(filter)) {
            unique.add(filter);
         }
      }
      Collections.sort(unique, (a, b) -> a.key().compareTo(b.key()));
      this.filters = Collections.unmodifiableList(unique);
      StringBuilder sb = new StringBuilder();
      for (ItemFilter filter : this.filters) {
         if (sb.length() > 0) {
            sb.append('|');
         }
         sb.append(filter.key());
      }
      this.id = sb.toString();
      this.condition = condition == null ? RuleCondition.AUTO : condition;
      this.amount = Math.max(0, amount);
      this.enabled = enabled;
   }

   public static LoadoutRule of(ItemFilter filter) {
      return new LoadoutRule(List.of(filter), RuleCondition.AUTO, 0, true);
   }

   public String id() {
      return this.id;
   }

   public List<ItemFilter> filters() {
      return this.filters;
   }

   public ItemFilter primary() {
      return this.filters.isEmpty() ? null : this.filters.get(0);
   }

   public RuleCondition condition() {
      return this.condition;
   }

   public int amount() {
      return this.amount;
   }

   public boolean enabled() {
      return this.enabled;
   }

   public int size() {
      return this.filters.size();
   }

   public boolean matches(ItemStack stack) {
      for (ItemFilter filter : this.filters) {
         if (filter.matches(stack)) {
            return true;
         }
      }
      return false;
   }

   public boolean contains(ItemFilter filter) {
      return this.filters.contains(filter);
   }

  /** True when this rule can be merged with {@code other} (no filter in common). */
   public boolean canMerge(LoadoutRule other) {
      if (other == null || other == this) {
         return false;
      }
      for (ItemFilter filter : other.filters) {
         if (this.filters.contains(filter)) {
            return false;
         }
      }
      return true;
   }

   public LoadoutRule withAmount(int newAmount) {
      return new LoadoutRule(this.filters, this.condition, newAmount, this.enabled);
   }

   public LoadoutRule withCondition(RuleCondition newCondition) {
      return new LoadoutRule(this.filters, newCondition, this.amount, this.enabled);
   }

   public LoadoutRule withEnabled(boolean on) {
      return new LoadoutRule(this.filters, this.condition, this.amount, on);
   }

   public LoadoutRule merged(LoadoutRule other) {
      List<ItemFilter> all = new ArrayList<>(this.filters);
      all.addAll(other.filters);
      return new LoadoutRule(all, this.condition, this.amount, this.enabled || other.enabled);
   }

   public LoadoutRule plus(ItemFilter filter) {
      List<ItemFilter> all = new ArrayList<>(this.filters);
      all.add(filter);
      return new LoadoutRule(all, this.condition, this.amount, this.enabled);
   }

   public LoadoutRule without(ItemFilter filter) {
      List<ItemFilter> all = new ArrayList<>(this.filters);
      all.remove(filter);
      return new LoadoutRule(all, this.condition, this.amount, this.enabled);
   }

  /** Config text for this rule: {@code [!]filter|filter[~COND][@amount]}. */
   public String serialize() {
      StringBuilder sb = new StringBuilder();
      if (!this.enabled) {
         sb.append('!');
      }
      sb.append(this.id);
      if (this.condition != RuleCondition.AUTO) {
         sb.append('~').append(this.condition.name());
      }
      if (this.amount > 0) {
         sb.append('@').append(this.amount);
      }
      return sb.toString();
   }

  /** Label used by the panel: one item name, or "N items". */
   public String label(boolean chinese) {
      if (this.filters.size() == 1) {
         return this.filters.get(0).displayName(chinese);
      }
      ItemFilter first = this.primary();
      String base = first == null ? "?" : first.shortName();
      return base + " +" + (this.filters.size() - 1);
   }

   @Override
   public boolean equals(Object o) {
      return o instanceof LoadoutRule other && other.id.equals(this.id);
   }

   @Override
   public int hashCode() {
      return this.id.hashCode();
   }

   @Override
   public String toString() {
      return this.serialize();
   }
}
