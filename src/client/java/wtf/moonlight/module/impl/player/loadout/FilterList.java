package wtf.moonlight.module.impl.player.loadout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.impl.StringValue;

/**
 * An ordered list of {@link LoadoutRule}s kept in a hidden {@link StringValue} ({@code ;}-separated), so it is
 * saved, loaded and shared with the module config like every other setting. Parsed again only when the text changes.
 *
 * <p>Entry grammar (all separators are characters item ids can never contain):
 * {@code [!]<filter>|<filter>…[~<CONDITION>][@<amount>]}. A single filter with an amount is exactly the old
 * {@code t:BLOCK@128} form, so configs written before merge groups existed read back unchanged.
 */
public final class FilterList {
   private final StringValue value;
   private String parsedFrom;
   private List<LoadoutRule> rules = List.of();

   public FilterList(String name, Module module) {
      this(name, module, "");
   }

   public FilterList(String name, Module module, String defaults) {
      this.value = new StringValue(name, defaults, module, () -> false);
   }

   public List<LoadoutRule> rules() {
      String text = this.value.getValue();
      if (!text.equals(this.parsedFrom)) {
         List<LoadoutRule> list = new ArrayList<>();
         Map<String, LoadoutRule> seen = new LinkedHashMap<>();
         for (String part : text.split(";")) {
            LoadoutRule rule = parseRule(part);
            if (rule != null && rule.size() > 0 && !seen.containsKey(rule.id())) {
               list.add(rule);
               seen.put(rule.id(), rule);
            }
         }
         this.rules = Collections.unmodifiableList(list);
         this.parsedFrom = text;
      }
      return this.rules;
   }

   private static LoadoutRule parseRule(String part) {
      if (part == null) {
         return null;
      }
      part = part.trim();
      if (part.isEmpty()) {
         return null;
      }
      boolean enabled = true;
      if (part.startsWith("!")) {
         enabled = false;
         part = part.substring(1);
      }
      int amount = 0;
      int at = part.lastIndexOf('@');
      if (at >= 0) {
         try {
            amount = Math.max(0, Integer.parseInt(part.substring(at + 1).trim()));
         } catch (NumberFormatException ignored) {
            amount = 0;
         }
         part = part.substring(0, at);
      }
      RuleCondition condition = RuleCondition.AUTO;
      int tilde = part.lastIndexOf('~');
      if (tilde >= 0) {
         condition = RuleCondition.byName(part.substring(tilde + 1).trim());
         part = part.substring(0, tilde);
      }
      List<ItemFilter> filters = new ArrayList<>();
      for (String key : part.split("\\|")) {
         ItemFilter filter = ItemFilter.parse(key);
         if (filter != null) {
            filters.add(filter);
         }
      }
      if (filters.isEmpty()) {
         return null;
      }
      return new LoadoutRule(filters, condition, amount, enabled);
   }

   /** Flattened filters, in rule order (hotbar layout and older callers use single filters). */
   public List<ItemFilter> get() {
      List<ItemFilter> out = new ArrayList<>();
      for (LoadoutRule rule : this.rules()) {
         out.addAll(rule.filters());
      }
      return out;
   }

   public boolean isEmpty() {
      return this.rules().isEmpty();
   }

   /** Number of rules (a merged group counts once). */
   public int size() {
      return this.rules().size();
   }

   public LoadoutRule ruleById(String id) {
      for (LoadoutRule rule : this.rules()) {
         if (rule.id().equals(id)) {
            return rule;
         }
      }
      return null;
   }

   /** The rule holding this exact filter, null when absent. */
   public LoadoutRule ruleOf(ItemFilter filter) {
      if (filter == null) {
         return null;
      }
      for (LoadoutRule rule : this.rules()) {
         if (rule.contains(filter)) {
            return rule;
         }
      }
      return null;
   }

   public boolean contains(ItemFilter filter) {
      return this.ruleOf(filter) != null;
   }

   public boolean contains(LoadoutRule rule) {
      return rule != null && this.ruleById(rule.id()) != null;
   }

   public boolean matches(ItemStack stack) {
      return this.ruleFor(stack) != null;
   }

  /** First rule matching the stack (list order = priority), null when none. */
   public LoadoutRule ruleFor(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return null;
      }
      for (LoadoutRule rule : this.rules()) {
         if (rule.enabled() && rule.matches(stack)) {
            return rule;
         }
      }
      return null;
   }

   /** Amount of a rule (0 = unlimited). Accepts a filter for older call sites. */
   public int amount(LoadoutRule rule) {
      LoadoutRule fresh = rule == null ? null : this.ruleById(rule.id());
      return fresh == null ? 0 : fresh.amount();
   }

   public int amount(ItemFilter filter) {
      return this.amount(this.ruleOf(filter));
   }

   /** Condition of a rule token (falls back to AUTO). */
   public RuleCondition condition(LoadoutRule rule) {
      LoadoutRule fresh = rule == null ? null : this.ruleById(rule.id());
      return fresh == null ? RuleCondition.AUTO : fresh.condition();
   }

  /** Underlying storage text; paired lists can use it as a "did the content change" cache key. */
   public String raw() {
      return this.value.getValue();
   }

   public boolean add(ItemFilter filter) {
      if (filter == null || this.contains(filter)) {
         return false;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      list.add(LoadoutRule.of(filter));
      this.write(list);
      return true;
   }

   public LoadoutRule addRule(List<ItemFilter> filters) {
      if (filters == null || filters.isEmpty()) {
         return null;
      }
      LoadoutRule rule = new LoadoutRule(filters, RuleCondition.AUTO, 0, true);
      if (rule.size() == 0 || this.ruleById(rule.id()) != null) {
         return null;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      list.add(rule);
      this.write(list);
      return rule;
   }

  /**
  * 加入这条规则，并把它从 {@code other} 里拿掉：黑名单 / 白名单这种成对的名单对同一条规则互斥，
  * 否则两边同时存在时先判的那一边永远赢，另一边等于空写。
  */
   public boolean addExclusive(ItemFilter filter, FilterList other) {
      if (filter == null) {
         return false;
      }
      if (other != null) {
         other.remove(filter);
      }
      return this.add(filter);
   }

   /** Adds a filter as its own rule unless it already lives in any rule. */
   public boolean addUnique(ItemFilter filter) {
      return this.add(filter);
   }

  /** Adds a filter into an existing rule (that rule becomes a merged group). */
   public boolean addToRule(LoadoutRule rule, ItemFilter filter) {
      LoadoutRule target = rule == null ? null : this.ruleById(rule.id());
      if (target == null || filter == null || target.contains(filter)) {
         return false;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      int index = list.indexOf(target);
      if (index < 0) {
         return false;
      }
      list.set(index, target.plus(filter));
      this.write(list);
      return true;
   }

   /** Removes the filter from whichever rule holds it; a rule left with no filters disappears. */
   public boolean remove(ItemFilter filter) {
      LoadoutRule holder = this.ruleOf(filter);
      if (holder == null) {
         return false;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      int index = list.indexOf(holder);
      LoadoutRule reduced = holder.without(filter);
      if (reduced.size() == 0) {
         list.remove(index);
      } else {
         list.set(index, reduced);
      }
      this.write(list);
      return true;
   }

   public boolean removeRule(LoadoutRule rule) {
      LoadoutRule target = rule == null ? null : this.ruleById(rule.id());
      if (target == null) {
         return false;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      list.remove(target);
      this.write(list);
      return true;
   }

   /** Merges {@code from} into {@code into}; the merged rule takes the target's amount and condition. */
   public boolean merge(LoadoutRule from, LoadoutRule into) {
      LoadoutRule source = from == null ? null : this.ruleById(from.id());
      LoadoutRule target = into == null ? null : this.ruleById(into.id());
      if (source == null || target == null || source.equals(target) || !target.canMerge(source)) {
         return false;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      int at = list.indexOf(target);
      int old = list.indexOf(source);
      if (at < 0 || old < 0) {
         return false;
      }
      list.set(at, target.merged(source));
      list.remove(old);
      this.write(list);
      return true;
   }

  /**
  * 把一组拆回单个物品（合并的反操作），位置不变。第一条保留这组的数量，其余的数量归 0，
  * 否则拆完每条都按原数量删一遍，用户看不懂。
  */
   public boolean split(LoadoutRule rule) {
      LoadoutRule target = rule == null ? null : this.ruleById(rule.id());
      if (target == null || target.filters().size() < 2) {
         return false;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      int at = list.indexOf(target);
      if (at < 0) {
         return false;
      }
      List<LoadoutRule> parts = new ArrayList<>();
      for (int i = 0; i < target.filters().size(); i++) {
         parts.add(new LoadoutRule(List.of(target.filters().get(i)), target.condition(), i == 0 ? target.amount() : 0, target.enabled()));
      }
      list.remove(at);
      list.addAll(at, parts);
      this.write(list);
      return true;
   }

   public void setAmount(LoadoutRule rule, int amount) {
      LoadoutRule target = rule == null ? null : this.ruleById(rule.id());
      if (target == null || target.amount() == Math.max(0, amount)) {
         return;
      }
      this.replace(target.withAmount(amount));
   }

   public void setCondition(LoadoutRule rule, RuleCondition condition) {
      LoadoutRule target = rule == null ? null : this.ruleById(rule.id());
      if (target == null || target.condition() == condition || condition == null) {
         return;
      }
      this.replace(target.withCondition(condition));
   }

   public void setEnabled(LoadoutRule rule, boolean enabled) {
      LoadoutRule target = rule == null ? null : this.ruleById(rule.id());
      if (target == null || target.enabled() == enabled) {
         return;
      }
      this.replace(target.withEnabled(enabled));
   }

   private void replace(LoadoutRule rule) {
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      int index = list.indexOf(rule);
      if (index >= 0) {
         list.set(index, rule);
         this.write(list);
      }
   }

  /** Moves an entry by delta places (priority lists). */
   public void move(LoadoutRule rule, int delta) {
      LoadoutRule target = rule == null ? null : this.ruleById(rule.id());
      if (target == null) {
         return;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      int from = list.indexOf(target);
      int to = from + delta;
      if (from < 0 || to < 0 || to >= list.size()) {
         return;
      }
      Collections.swap(list, from, to);
      this.write(list);
   }

  /** 把条目放到第 index 个位置（拖拽排序）。 */
   public void moveTo(LoadoutRule rule, int index) {
      LoadoutRule target = rule == null ? null : this.ruleById(rule.id());
      if (target == null) {
         return;
      }
      List<LoadoutRule> list = new ArrayList<>(this.rules());
      int from = list.indexOf(target);
      if (from < 0) {
         return;
      }
      int to = Math.max(0, Math.min(list.size() - 1, index));
      if (from == to) {
         return;
      }
      list.remove(from);
      list.add(to, target);
      this.write(list);
   }

   public void clear() {
      this.write(List.of());
   }

   private void write(List<LoadoutRule> list) {
      StringBuilder sb = new StringBuilder();
      for (LoadoutRule rule : list) {
         if (sb.length() > 0) {
            sb.append(';');
         }
         sb.append(rule.serialize());
      }
      this.value.setText(sb.toString());
   }
}
