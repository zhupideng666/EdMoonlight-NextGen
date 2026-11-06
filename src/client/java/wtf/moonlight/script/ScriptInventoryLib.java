package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

/**
 * inventory.*：物品栏 / 容器。物品用表表示：{name, id, count, damage, maxDamage, display, enchants, type, raw}；
 * 空格子是 nil。hotbar 槽位 0-8，背包 inventory.stack(9..35)，盔甲 inventory.armor(0 头 .. 3 脚)。
 */
final class ScriptInventoryLib {
   private static final Minecraft mc = Minecraft.getInstance();

   /** armor(0 头 .. 3 脚)。 */
   private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

   private ScriptInventoryLib() {
   }

   static LuaValue stack(ItemStack s) {
      if (s == null || s.isEmpty()) {
         return LuaValue.NIL;
      }

      LuaTable t = new LuaTable();
      // name 是 26.2 的物品 ID 路径（"diamond_sword"）；id 是注册表序号（26.2 没有 1.8 的固定数字 ID）
      t.set("name", Legacy18.itemName(s.getItem()));
      t.set("id", Legacy18.itemId(s.getItem()));
      t.set("count", s.getCount());
      t.set("damage", s.getDamageValue());
      t.set("maxDamage", s.getMaxDamage());
      t.set("display", Legacy18.formatted(s.getHoverName()));
      t.set("type", Legacy18.itemType(s));
      LuaTable ench = new LuaTable();
      for (Holder<Enchantment> en : s.getEnchantments().keySet()) {
         ench.set(Legacy18.enchantName(en), s.getEnchantments().getLevel(en));
      }

      t.set("enchants", ench);
      t.set("raw", Lua.of(s));
      return t;
   }

   private static void need() {
      if (mc.player == null) {
         throw new LuaError("not in game");
      }
   }

   static LuaTable create() {
      LuaTable t = new LuaTable();
      t.set("slot", Lua.fn("slot", a -> {
         need();
         return LuaValue.valueOf(mc.player.getInventory().getSelectedSlot());
      }));
      t.set("setSlot", Lua.proc("setSlot", a -> {
         need();
         mc.player.getInventory().setSelectedSlot(Math.max(0, Math.min(8, Lua.i(a, 1, 0))));
      }));
      t.set("held", Lua.fn("held", a -> mc.player == null ? LuaValue.NIL : stack(mc.player.getMainHandItem())));
      // stack(i)：玩家物品栏 0-35（0-8 是快捷栏）
      t.set("stack", Lua.fn("stack", a -> {
         need();
         int i = Lua.i(a, 1, 0);
         return i < 0 || i >= 36 ? LuaValue.NIL : stack(mc.player.getInventory().getItem(i));
      }));
      t.set("armor", Lua.fn("armor", a -> {
         need();
         int i = Lua.i(a, 1, 0);
         return i < 0 || i > 3 ? LuaValue.NIL : stack(mc.player.getItemBySlot(ARMOR[i]));
      }));
      // find(name 或 fn(stack)->bool, [hotbarOnly]) -> 第一个匹配的槽位（0-35）, stack
      t.set("find", Lua.fn("find", a -> {
         need();
         LuaValue q = a.arg1();
         int max = Lua.b(a, 2, false) ? 9 : 36;
         for (int i = 0; i < max; i++) {
            LuaValue s = stack(mc.player.getInventory().getItem(i));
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
         for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            LuaValue v = stack(s);
            if (!v.isnil() && v.get("name").tojstring().equalsIgnoreCase(name)) {
               n += s.getCount();
            }
         }

         return LuaValue.valueOf(n);
      }));
      // click(slot, button=0, mode=0)：当前打开的容器（没开就是玩家背包）里点一下；slot 是容器槽位号
      t.set("click", Lua.proc("click", a -> {
         need();
         AbstractContainerMenu c = mc.player.containerMenu;
         // mode 是 1.8 的点击模式编号（0 拾取 / 1 Shift / 2 数字键 / 3 中键 / 4 丢弃 / 5 拖动 / 6 双击），和 ContainerInput 的 id 一样
         int mode = Lua.i(a, 3, 0);
         ContainerInput input = mode >= 0 && mode < ContainerInput.values().length ? ContainerInput.values()[mode] : ContainerInput.PICKUP;
         mc.gameMode.handleContainerInput(c.containerId, Lua.i(a, 1, 0), Lua.i(a, 2, 0), input, mc.player);
      }));
      // container() -> {title, size, slots}，没开容器时 nil；containerStack(i) -> 容器槽位上的物品
      t.set("container", Lua.fn("container", a -> {
         if (mc.player == null || !(mc.gui.screen() instanceof AbstractContainerScreen<?> screen) || screen instanceof InventoryScreen) {
            return LuaValue.NIL;
         }

         AbstractContainerMenu c = mc.player.containerMenu;
         LuaTable info = new LuaTable();
         int size = c.slots.size() - 36;
         if (c instanceof ChestMenu chest) {
            info.set("title", screen.getTitle().getString());
            size = chest.getContainer().getContainerSize();
         } else {
            info.set("title", ScreenNames.name(screen));
         }

         info.set("size", Math.max(0, size));
         info.set("slots", c.slots.size());
         info.set("windowId", c.containerId);
         info.set("chest", LuaValue.valueOf(screen instanceof ContainerScreen));
         info.set("raw", Lua.of(c));
         return info;
      }));
      t.set("containerStack", Lua.fn("containerStack", a -> {
         need();
         AbstractContainerMenu c = mc.player.containerMenu;
         int i = Lua.i(a, 1, 0);
         if (i < 0 || i >= c.slots.size()) {
            return LuaValue.NIL;
         }

         Slot s = c.slots.get(i);
         return stack(s.getItem());
      }));
      t.set("open", Lua.proc("open", a -> ScriptClientLib.main(() -> {
         if (mc.player != null) {
            mc.gui.setScreen(new InventoryScreen(mc.player));
         }
      })));
      t.set("close", Lua.proc("close", a -> ScriptClientLib.main(() -> {
         if (mc.player != null) {
            mc.player.closeContainer();
         }
      })));
      return t;
   }
}
