package wtf.moonlight.module.impl.player.loadout;

/**
 * How a rule picks the items it keeps when the rule has an amount.
 *
 * <p>Example: one merged "Armor" rule with amount 2. {@link #TIER} keeps the two highest material tiers
 * (netherite beats diamond beats iron …), {@link #BEST} keeps the pieces with the best armor score,
 * {@link #SLOT} keeps whatever sits earliest in the inventory.
 */
public enum RuleCondition {
   /** Tier first, then quality — right for armor, swords and tools without picking anything. */
   AUTO("Auto", "自动"),
   /** Best armor score / attack damage / tool efficiency, enchantments included. */
   BEST("Best", "最佳"),
   /** Material tier first (netherite > diamond > iron > …), quality breaks ties. */
   TIER("Tier", "等级"),
   /** Largest stacks first. */
   COUNT("Stack", "数量"),
   /** Most remaining durability first. */
   DURABILITY("Durability", "耐久"),
   /** Earliest inventory slot first. */
   SLOT("Slot", "槽位");

   private final String en;
   private final String zh;

   RuleCondition(String en, String zh) {
      this.en = en;
      this.zh = zh;
   }

   public String displayName(boolean chinese) {
      return chinese ? this.zh : this.en;
   }

   public RuleCondition next() {
      RuleCondition[] all = values();
      return all[(this.ordinal() + 1) % all.length];
   }

   public static RuleCondition byName(String name) {
      if (name == null) {
         return AUTO;
      }
      for (RuleCondition condition : values()) {
         if (condition.name().equalsIgnoreCase(name)) {
            return condition;
         }
      }
      return AUTO;
   }
}
