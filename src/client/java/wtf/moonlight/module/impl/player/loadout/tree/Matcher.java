package wtf.moonlight.module.impl.player.loadout.tree;

import java.util.Locale;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * 物品节点里的一条匹配方式。一个物品节点可以有多条，任一条命中即命中。
 *
 * <ul>
 *   <li>{@link Kind#ID}：物品 ID（{@code minecraft:golden_apple}），本客户端不认识的 ID 按字符串比较。</li>
 *   <li>{@link Kind#TAG}：物品标签（{@code minecraft:swords}，可带 {@code #}）。</li>
 *   <li>{@link Kind#NAME}：显示名字包含（不分大小写）。</li>
 *   <li>{@link Kind#EFFECT}：药水效果 ID 路径包含（{@code speed}、{@code instant_health}）。</li>
 *   <li>{@link Kind#ENCHANT}：附魔 ID 路径包含（{@code sharpness}）。</li>
 *   <li>{@link Kind#SCRIPT}：脚本注册的过滤器名字；value 写 {@code 名字} 或 {@code 名字:参数}。</li>
 * </ul>
 */
public record Matcher(Kind kind, String value) {
   public enum Kind {
      ID("ID", "物品"),
      TAG("Tag", "标签"),
      NAME("Name", "名字"),
      EFFECT("Effect", "效果"),
      ENCHANT("Enchant", "附魔"),
      SCRIPT("Script", "脚本");

      private final String en;
      private final String zh;

      Kind(String en, String zh) {
         this.en = en;
         this.zh = zh;
      }

      public String label() {
         return this.zh;
      }

      public String english() {
         return this.en;
      }

      public Kind next() {
         Kind[] all = values();
         return all[(this.ordinal() + 1) % all.length];
      }

      public static Kind byName(String name) {
         for (Kind kind : values()) {
            if (kind.name().equalsIgnoreCase(name)) {
               return kind;
            }
         }
         return null;
      }
   }

   public Matcher {
      kind = kind == null ? Kind.ID : kind;
      value = normalize(kind, value);
   }

   public static Matcher item(Item item) {
      return new Matcher(Kind.ID, BuiltInRegistries.ITEM.getKey(item).toString());
   }

   private static String normalize(Kind kind, String value) {
      String text = value == null ? "" : value.trim();
      return switch (kind) {
         case ID -> {
            text = text.toLowerCase(Locale.ROOT);
            yield text.isEmpty() || text.contains(":") ? text : "minecraft:" + text;
         }
         case TAG -> {
            text = text.toLowerCase(Locale.ROOT);
            if (text.startsWith("#")) {
               text = text.substring(1);
            }
            yield text.isEmpty() || text.contains(":") ? text : "minecraft:" + text;
         }
         case EFFECT, ENCHANT -> text.toLowerCase(Locale.ROOT);
         default -> text;
      };
   }

   public boolean matches(ItemStack stack) {
      if (stack == null || stack.isEmpty() || stack.getCount() <= 0 || this.value.isEmpty()) {
         return false;
      }
      return switch (this.kind) {
         case ID -> this.value.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
         case TAG -> {
            Identifier id = Identifier.tryParse(this.value);
            yield id != null && stack.is(TagKey.create(Registries.ITEM, id));
         }
         case NAME -> stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(this.value.toLowerCase(Locale.ROOT));
         case EFFECT -> hasEffect(stack, this.value);
         case ENCHANT -> hasEnchant(stack, this.value);
         case SCRIPT -> {
            String[] parts = splitScript(this.value);
            LoadoutScripts.Filter filter = LoadoutScripts.filter(parts[0]);
            yield filter != null && filter.test(stack, parts[1]);
         }
      };
   }

   /** {@code 名字:参数} → {名字, 参数}；没有冒号时参数为空串。 */
   public static String[] splitScript(String text) {
      int colon = text == null ? -1 : text.indexOf(':');
      if (text == null) {
         return new String[]{"", ""};
      }
      return colon < 0 ? new String[]{text.trim(), ""} : new String[]{text.substring(0, colon).trim(), text.substring(colon + 1).trim()};
   }

   private static boolean hasEffect(ItemStack stack, String want) {
      PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
      if (contents == null) {
         return false;
      }
      for (MobEffectInstance effect : contents.getAllEffects()) {
         Identifier id = BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value());
         if (id != null && id.getPath().contains(want)) {
            return true;
         }
      }
      return false;
   }

   private static boolean hasEnchant(ItemStack stack, String want) {
      for (Holder<Enchantment> holder : stack.getEnchantments().keySet()) {
         String path = holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
         if (path.contains(want)) {
            return true;
         }
      }
      return false;
   }

   /** 编辑器里显示的图标：ID 用该物品，其余用代表性物品。 */
   public ItemStack icon() {
      return switch (this.kind) {
         case ID -> {
            Identifier id = Identifier.tryParse(this.value);
            Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
            yield item == null || item == Items.AIR ? new ItemStack(Items.BARRIER) : new ItemStack(item);
         }
         case TAG -> new ItemStack(Items.NAME_TAG);
         case NAME -> new ItemStack(Items.PAPER);
         case EFFECT -> new ItemStack(Items.POTION);
         case ENCHANT -> new ItemStack(Items.ENCHANTED_BOOK);
         case SCRIPT -> new ItemStack(Items.COMMAND_BLOCK);
      };
   }

   /** 一行摘要：ID 显示物品名，其它显示 "类型: 值"。 */
   public String label() {
      if (this.kind == Kind.ID) {
         Identifier id = Identifier.tryParse(this.value);
         Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
         return item == null || item == Items.AIR ? this.value : new ItemStack(item).getHoverName().getString();
      }
      return this.kind.label() + ": " + (this.kind == Kind.TAG ? "#" : "") + this.value;
   }
}
