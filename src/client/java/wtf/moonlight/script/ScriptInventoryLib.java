package wtf.moonlight.script;

import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemTool;
import net.minecraft.util.ResourceLocation;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

/**
 * inventory.*：物品栏 / 容器。物品用表表示：{name, id, count, damage, maxDamage, display, enchants, type, raw}；
 * 空格子是 nil。hotbar 槽位 0-8，背包 inventory.stack(9..35)，盔甲 inventory.armor(0 头 .. 3 脚)。
 */
final class ScriptInventoryLib {
   private static final Minecraft mc = Minecraft.getMinecraft();

   private ScriptInventoryLib() {
   }

   static LuaValue stack(ItemStack s) {
      if (s == null || s.getItem() == null) {
         return LuaValue.NIL;
      }

      LuaTable t = new LuaTable();
      Item item = s.getItem();
      ResourceLocation r = Item.itemRegistry.getNameForObject(item);
      t.set("name", r == null ? "unknown" : r.getResourcePath());
      t.set("id", Item.getIdFromItem(item));
      t.set("count", s.stackSize);
      t.set("damage", s.getItemDamage());
      t.set("maxDamage", s.getMaxDamage());
      t.set("display", s.getDisplayName());
      t.set("type", item instanceof ItemSword ? "sword" : item instanceof ItemTool ? "tool" : item instanceof ItemArmor ? "armor"
         : item instanceof ItemBlock ? "block" : item instanceof ItemFood ? "food" : "item");
      LuaTable ench = new LuaTable();
      for (Map.Entry<Integer, Integer> e : EnchantmentHelper.getEnchantments(s).entrySet()) {
         Enchantment en = Enchantment.getEnchantmentById(e.getKey());
         if (en != null) {
            ench.set(en.getName().replace("enchantment.", ""), e.getValue());
         }
      }

      t.set("enchants", ench);
      t.set("raw", Lua.of(s));
      return t;
   }

   private static void need() {
      if (mc.thePlayer == null) {
         throw new LuaError("not in game");
      }
   }

   static LuaTable create() {
      LuaTable t = new LuaTable();
      t.set("slot", Lua.fn("slot", a -> {
         need();
         return LuaValue.valueOf(mc.thePlayer.inventory.currentItem);
      }));
      t.set("setSlot", Lua.proc("setSlot", a -> {
         need();
         mc.thePlayer.inventory.currentItem = Math.max(0, Math.min(8, Lua.i(a, 1, 0)));
      }));
      t.set("held", Lua.fn("held", a -> mc.thePlayer == null ? LuaValue.NIL : stack(mc.thePlayer.getHeldItem())));
      // stack(i)：玩家物品栏 0-35（0-8 是快捷栏）
      t.set("stack", Lua.fn("stack", a -> {
         need();
         int i = Lua.i(a, 1, 0);
         return i < 0 || i >= mc.thePlayer.inventory.mainInventory.length ? LuaValue.NIL : stack(mc.thePlayer.inventory.mainInventory[i]);
      }));
      t.set("armor", Lua.fn("armor", a -> {
         need();
         int i = Lua.i(a, 1, 0);
         return i < 0 || i > 3 ? LuaValue.NIL : stack(mc.thePlayer.inventory.armorInventory[3 - i]);
      }));
      // find(name 或 fn(stack)->bool, [hotbarOnly]) -> 第一个匹配的槽位（0-35）, stack
      t.set("find", Lua.fn("find", a -> {
         need();
         LuaValue q = a.arg1();
         int max = Lua.b(a, 2, false) ? 9 : 36;
         for (int i = 0; i < max; i++) {
            LuaValue s = stack(mc.thePlayer.inventory.mainInventory[i]);
            if (s.isnil()) {
               continue;
            }

            boolean ok = q.isfunction() ? q.call(s).toboolean() : s.get("name").tojstring().equalsIgnoreCase(q.tojstring());
            if (ok) {
               return LuaValue.varargsOf(LuaValue.valueOf(i), s);
            }
         }

         return LuaValue.NIL;
      }));
      t.set("count", Lua.fn("count", a -> {
         need();
         String name = a.checkjstring(1);
         int n = 0;
         for (ItemStack s : mc.thePlayer.inventory.mainInventory) {
            LuaValue v = stack(s);
            if (!v.isnil() && v.get("name").tojstring().equalsIgnoreCase(name)) {
               n += s.stackSize;
            }
         }

         return LuaValue.valueOf(n);
      }));
      // click(slot, button=0, mode=0)：当前打开的容器（没开就是玩家背包）里点一下；slot 是容器槽位号
      t.set("click", Lua.proc("click", a -> {
         need();
         Container c = mc.thePlayer.openContainer;
         mc.playerController.windowClick(c.windowId, Lua.i(a, 1, 0), Lua.i(a, 2, 0), Lua.i(a, 3, 0), mc.thePlayer);
      }));
      // container() -> {title, size, slots}，没开容器时 nil；containerStack(i) -> 容器槽位上的物品
      t.set("container", Lua.fn("container", a -> {
         if (mc.thePlayer == null || !(mc.currentScreen instanceof GuiContainer) || mc.currentScreen instanceof GuiInventory) {
            return LuaValue.NIL;
         }

         Container c = mc.thePlayer.openContainer;
         LuaTable info = new LuaTable();
         int size = c.inventorySlots.size() - 36;
         if (c instanceof ContainerChest chest) {
            info.set("title", chest.getLowerChestInventory().getDisplayName().getUnformattedText());
            size = chest.getLowerChestInventory().getSizeInventory();
         } else {
            info.set("title", mc.currentScreen.getClass().getSimpleName());
         }

         info.set("size", Math.max(0, size));
         info.set("slots", c.inventorySlots.size());
         info.set("windowId", c.windowId);
         info.set("chest", LuaValue.valueOf(mc.currentScreen instanceof GuiChest));
         info.set("raw", Lua.of(c));
         return info;
      }));
      t.set("containerStack", Lua.fn("containerStack", a -> {
         need();
         Container c = mc.thePlayer.openContainer;
         int i = Lua.i(a, 1, 0);
         if (i < 0 || i >= c.inventorySlots.size()) {
            return LuaValue.NIL;
         }

         Slot s = c.inventorySlots.get(i);
         return stack(s.getStack());
      }));
      t.set("open", Lua.proc("open", a -> ScriptClientLib.main(() -> {
         if (mc.thePlayer != null) {
            mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
         }
      })));
      t.set("close", Lua.proc("close", a -> ScriptClientLib.main(() -> {
         if (mc.thePlayer != null) {
            mc.thePlayer.closeScreen();
         }
      })));
      return t;
   }
}
