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
 *   <li>{@link Kind#POTION}：药水种类，写 {@code 药水} 或 {@code 物品/药水}（{@code healing}、{@code splash_potion/strong_healing}）；
 *       只写药水时药水、喷溅、滞留、药箭都算。</li>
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
      POTION("Potion", "药水"),
      ENCHANT("Enchant", "附魔"),
      SCRIPT("Script", "脚本");

      private final String en;
      private final String zh;

      Kind(String en, String zh) {
         this.en = en;
         this.zh = zh;
      }

      public String label() {
         return this.en;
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

   /** 搜索里选中的物品：带药水种类的（药水、喷溅、滞留、药箭）按"物品/药水"匹配，其余按物品 ID。 */
   public static Matcher of(ItemStack stack) {
      String potion = potionId(stack);
      if (potion != null) {
         return new Matcher(Kind.POTION, BuiltInRegistries.ITEM.getKey(stack.getItem()) + "/" + potion);
      }
      return item(stack.getItem());
   }

   /** 物品上的药水种类 ID（{@code minecraft:healing}）；没有时为 null。 */
   public static String potionId(ItemStack stack) {
      PotionContents contents = stack == null ? null : stack.get(DataComponents.POTION_CONTENTS);
      if (contents == null || contents.potion().isEmpty()) {
         return null;
      }
      return contents.potion().get().unwrapKey().map(k -> k.identifier().toString()).orElse(null);
   }

   /** POTION 的值拆成 {物品 ID 或空串, 药水 ID}。 */
   private static String[] splitPotion(String value) {
      int slash = value.indexOf('/');
      return slash < 0 ? new String[]{"", value} : new String[]{value.substring(0, slash), value.substring(slash + 1)};
   }

   private static String withNamespace(String id) {
      return id.isEmpty() || id.contains(":") ? id : "minecraft:" + id;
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
         case POTION -> {
            String[] parts = splitPotion(text.toLowerCase(Locale.ROOT).replace(" ", ""));
            String potion = withNamespace(parts[1]);
            yield parts[0].isEmpty() ? potion : withNamespace(parts[0]) + "/" + potion;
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
         case POTION -> {
            String[] parts = splitPotion(this.value);
            boolean itemOk = parts[0].isEmpty() || parts[0].equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            yield itemOk && parts[1].equals(potionId(stack));
         }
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
         case POTION -> {
            ItemStack s = this.potionStack();
            yield s == null ? new ItemStack(Items.POTION) : s;
         }
         case ENCHANT -> new ItemStack(Items.ENCHANTED_BOOK);
         case SCRIPT -> new ItemStack(Items.COMMAND_BLOCK);
      };
   }

   /** 一行摘要：ID 显示物品名，其它显示 "类型: 值"。 */
   public String label() {
      if (this.kind == Kind.POTION) {
         ItemStack s = this.potionStack();
         if (s != null) {
            // 原版 II 级和延长版的显示名一样，加后缀区分；只写药水时说明各类药水都算
            String path = splitPotion(this.value)[1];
            path = path.substring(path.indexOf(':') + 1);
            String suffix = path.startsWith("strong_") ? " II" : path.startsWith("long_") ? " (Long)" : "";
            String name = s.getHoverName().getString() + suffix;
            return splitPotion(this.value)[0].isEmpty() ? "Any " + name : name;
         }
      }
      if (this.kind == Kind.ID) {
         Identifier id = Identifier.tryParse(this.value);
         Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
         return item == null || item == Items.AIR ? this.value : new ItemStack(item).getHoverName().getString();
      }
      return this.kind.label() + ": " + (this.kind == Kind.TAG ? "#" : "") + this.value;
   }
   /** POTION 对应的物品（显示名和图标用）；药水 ID 本客户端不认识时为 null。 */
   private ItemStack potionStack() {
      String[] parts = splitPotion(this.value);
      Identifier pid = Identifier.tryParse(parts[1]);
      var potion = pid == null ? java.util.Optional.<Holder.Reference<net.minecraft.world.item.alchemy.Potion>>empty() : BuiltInRegistries.POTION.get(pid);
      if (potion.isEmpty()) {
         return null;
      }
      Identifier iid = parts[0].isEmpty() ? null : Identifier.tryParse(parts[0]);
      Item item = iid == null ? Items.POTION : BuiltInRegistries.ITEM.getValue(iid);
      if (item == null || item == Items.AIR) {
         item = Items.POTION;
      }
      return PotionContents.createItemStack(item, potion.get());
   }
}
