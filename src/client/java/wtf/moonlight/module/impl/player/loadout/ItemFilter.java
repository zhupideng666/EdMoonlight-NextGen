package wtf.moonlight.module.impl.player.loadout;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * One loadout rule target: one exact item id, stored as {@code i:minecraft:diamond_sword}.
 * The old item-family form {@code t:SWORD} is no longer supported and parses to null (the entry is dropped).
 *
 * <p>An exact id that this client does not know (custom server item, a registry entry that only exists on the
 * server) is still kept and shown: {@code rawId} holds the normalized id and {@link #matches} compares registry
 * ids instead of item identity, so the rule survives a config save/load round trip.
 */
public final class ItemFilter {
   private final Item item;
   private final String rawId;
   private final String key;

   private ItemFilter(Item item, String rawId, String key) {
      this.item = item;
      this.rawId = rawId;
      this.key = key;
   }

   public static ItemFilter of(Item item) {
      return new ItemFilter(item, null, "i:" + BuiltInRegistries.ITEM.getKey(item));
   }

   /** Exact id from user input; an id the registry doesn't know still produces a usable (never matching) filter. */
   public static ItemFilter ofId(String id) {
      if (id == null) {
         return null;
      }
      String text = id.trim().toLowerCase(java.util.Locale.ROOT);
      if (text.isEmpty()) {
         return null;
      }
      Identifier ident = Identifier.tryParse(text.contains(":") ? text : "minecraft:" + text);
      if (ident == null) {
         return null;
      }
      Item found = BuiltInRegistries.ITEM.getValue(ident);
      if (found != null && found != Items.AIR) {
         return of(found);
      }
      return new ItemFilter(null, ident.toString(), "i:" + ident);
   }

  /** Parses a stored entry; unknown kinds give null, unknown item ids are kept as raw ids. */
   public static ItemFilter parse(String text) {
      if (text == null) {
         return null;
      }
      text = text.trim();
      if (text.startsWith("t:")) {
         return null;
      }
      if (text.startsWith("i:")) {
         text = text.substring(2);
      }
      return ofId(text);
   }

   public boolean matches(ItemStack stack) {
      if (stack == null || stack.isEmpty() || stack.getCount() <= 0) {
         return false;
      }
      if (this.rawId != null) {
         return this.rawId.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
      }
      return stack.getItem() == this.item;
   }

   /** True when the id is not in this client's registry (shown with a barrier icon). */
   public boolean isUnknown() {
      return this.rawId != null;
   }

   public Item item() {
      return this.item;
   }

   public String rawId() {
      return this.rawId;
   }

  /** Item shown as the rule's icon. */
   public Item icon() {
      return this.item != null ? this.item : Items.BARRIER;
   }

   public ItemStack iconStack() {
      return this.isUnknown() ? new ItemStack(Items.BARRIER) : new ItemStack(this.icon());
   }

   public String displayName(boolean chinese) {
      if (this.rawId != null) {
         return this.rawId;
      }
      return new ItemStack(this.item).getHoverName().getString();
   }

  /** Registry id for exact items ("minecraft:diamond_sword"), null for kinds. */
   public String itemId() {
      if (this.rawId != null) {
         return this.rawId;
      }
      return this.item == null ? null : BuiltInRegistries.ITEM.getKey(this.item).toString();
   }

  /** Short human label for an exact item ("Diamond Sword" or "mod:thing"). */
   public String shortName() {
      return this.item != null ? new ItemStack(this.item).getHoverName().getString() : this.rawId;
   }

   public String key() {
      return this.key;
   }

   @Override
   public boolean equals(Object o) {
      return o instanceof ItemFilter other && other.key.equals(this.key);
   }

   @Override
   public int hashCode() {
      return this.key.hashCode();
   }

   @Override
   public String toString() {
      return this.key;
   }
}
