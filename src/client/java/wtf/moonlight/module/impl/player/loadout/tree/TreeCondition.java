package wtf.moonlight.module.impl.player.loadout.tree;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import wtf.moonlight.Client;
import wtf.moonlight.module.Module;

/**
 * 条件节点的判断。{@code value} 是数值参数，{@code arg} 是文本参数：
 * <ul>
 *   <li>{@link Kind#HEALTH_BELOW}：血量（含吸收）低于 value 点（20 = 满血）。</li>
 *   <li>{@link Kind#FOOD_BELOW}：饥饿值低于 value（0-20）。</li>
 *   <li>{@link Kind#HAS_ITEM}：背包里匹配 arg 的物品合计 ≥ value 个；arg 写物品 ID，{@code #} 开头是标签。</li>
 *   <li>{@link Kind#MODULE_ON}：名为 arg 的模块开着。</li>
 *   <li>{@link Kind#SCRIPT}：脚本条件，arg 写 {@code 名字} 或 {@code 名字:参数}。</li>
 * </ul>
 */
public record TreeCondition(Kind kind, String arg, float value, boolean negate) {
   public enum Kind {
      HEALTH_BELOW("Health <"),
      FOOD_BELOW("Hunger <"),
      HAS_ITEM("Has item"),
      MODULE_ON("Module on"),
      SCRIPT("Script");

      private final String zh;

      Kind(String zh) {
         this.zh = zh;
      }

      public String label() {
         return this.zh;
      }

      public Kind next() {
         Kind[] all = values();
         return all[(this.ordinal() + 1) % all.length];
      }

      public boolean usesValue() {
         return this == HEALTH_BELOW || this == FOOD_BELOW || this == HAS_ITEM;
      }

      public boolean usesArg() {
         return this == HAS_ITEM || this == MODULE_ON || this == SCRIPT;
      }

      public static Kind byName(String name) {
         for (Kind kind : values()) {
            if (kind.name().equalsIgnoreCase(name)) {
               return kind;
            }
         }
         return HEALTH_BELOW;
      }
   }

   public TreeCondition {
      kind = kind == null ? Kind.HEALTH_BELOW : kind;
      arg = arg == null ? "" : arg.trim();
   }

   public static TreeCondition defaults() {
      return new TreeCondition(Kind.HEALTH_BELOW, "", 10.0F, false);
   }

   public TreeCondition withKind(Kind k) {
      return new TreeCondition(k, this.arg, this.value, this.negate);
   }

   public TreeCondition withArg(String a) {
      return new TreeCondition(this.kind, a, this.value, this.negate);
   }

   public TreeCondition withValue(float v) {
      return new TreeCondition(this.kind, this.arg, v, this.negate);
   }

   public TreeCondition withNegate(boolean n) {
      return new TreeCondition(this.kind, this.arg, this.value, n);
   }

   public boolean test() {
      return this.raw() != this.negate;
   }

   private boolean raw() {
      LocalPlayer player = Minecraft.getInstance().player;
      return switch (this.kind) {
         case HEALTH_BELOW -> player != null && player.getHealth() + player.getAbsorptionAmount() < this.value;
         case FOOD_BELOW -> player != null && player.getFoodData().getFoodLevel() < this.value;
         case HAS_ITEM -> {
            if (player == null || this.arg.isEmpty()) {
               yield false;
            }
            Matcher m = this.arg.startsWith("#") ? new Matcher(Matcher.Kind.TAG, this.arg) : new Matcher(Matcher.Kind.ID, this.arg);
            Inventory inv = player.getInventory();
            int total = 0;
            for (int i = 0; i < 36; i++) {
               if (m.matches(inv.getItem(i))) {
                  total += inv.getItem(i).getCount();
               }
            }
            yield total >= Math.max(1.0F, this.value);
         }
         case MODULE_ON -> {
            Module module = Client.INSTANCE == null || Client.INSTANCE.getModuleManager() == null ? null
               : Client.INSTANCE.getModuleManager().getModule(this.arg);
            yield module != null && module.isEnabled();
         }
         case SCRIPT -> {
            String[] parts = Matcher.splitScript(this.arg);
            LoadoutScripts.Condition c = LoadoutScripts.condition(parts[0]);
            yield c != null && c.test(parts[1]);
         }
      };
   }

   public String label() {
      String text = switch (this.kind) {
         case HEALTH_BELOW, FOOD_BELOW -> this.kind.label() + " " + trim(this.value);
         case HAS_ITEM -> this.kind.label() + " " + (this.arg.isEmpty() ? "?" : this.arg) + " ×" + trim(Math.max(1.0F, this.value));
         case MODULE_ON -> this.kind.label() + " " + (this.arg.isEmpty() ? "?" : this.arg);
         case SCRIPT -> this.kind.label() + " " + (this.arg.isEmpty() ? "?" : this.arg);
      };
      return this.negate ? "Not " + text : text;
   }

   private static String trim(float v) {
      return v == (int)v ? String.valueOf((int)v) : String.valueOf(v);
   }
}
