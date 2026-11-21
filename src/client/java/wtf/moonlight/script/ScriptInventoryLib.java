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
import org.mozilla.javascript.Scriptable;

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

   static Scriptable stack(ItemStack s) {
      if (s == null || s.isEmpty()) {
         return null;
      }

      Scriptable t = Js.obj();
      // name 是 26.2 的物品 ID 路径（"diamond_sword"）；id 是注册表序号（26.2 没有 1.8 的固定数字 ID）
      Js.set(t, "name", Legacy18.itemName(s.getItem()));
      Js.set(t, "id", Legacy18.itemId(s.getItem()));
      Js.set(t, "count", s.getCount());
      Js.set(t, "damage", s.getDamageValue());
      Js.set(t, "maxDamage", s.getMaxDamage());
      Js.set(t, "display", Legacy18.formatted(s.getHoverName()));
      Js.set(t, "type", Legacy18.itemType(s));
      Scriptable ench = Js.obj();
      for (Holder<Enchantment> en : s.getEnchantments().keySet()) {
         Js.set(ench, Legacy18.enchantName(en), s.getEnchantments().getLevel(en));
      }

      Js.set(t, "enchants", ench);
      Js.set(t, "raw", s);
      return t;
   }

   private static void need() {
      if (mc.player == null) {
         throw Js.error("not in game");
      }
   }

   static Scriptable create() {
      Scriptable t = Js.obj();
      Js.def(t, "slot", a -> {
         need();
         return mc.player.getInventory().getSelectedSlot();
      });
      Js.defProc(t, "setSlot", a -> {
         need();
         mc.player.getInventory().setSelectedSlot(Math.max(0, Math.min(8, a.i(1, 0))));
      });
      Js.def(t, "held", a -> mc.player == null ? null : stack(mc.player.getMainHandItem()));
      // stack(i)：玩家物品栏 0-35（0-8 是快捷栏）
      Js.def(t, "stack", a -> {
         need();
         int i = a.i(1, 0);
         return i < 0 || i >= 36 ? null : stack(mc.player.getInventory().getItem(i));
      });
      Js.def(t, "armor", a -> {
         need();
         int i = a.i(1, 0);
         return i < 0 || i > 3 ? null : stack(mc.player.getItemBySlot(ARMOR[i]));
      });
      // find(name 或 fn(stack)->bool, [hotbarOnly]) -> {slot, item}
      Js.def(t, "find", a -> {
         need();
         Object q = a.arg1();
         int max = a.b(2, false) ? 9 : 36;
         for (int i = 0; i < max; i++) {
            Scriptable s = stack(mc.player.getInventory().getItem(i));
            if (s == null) {
               continue;
            }

            boolean ok = Js.isFn(q) ? Js.truthy(Js.call(q, Js.scope(), null, new Object[]{s})) : Js.str(Js.get(s, "name")).equalsIgnoreCase(Js.str(q));
            if (ok) {
               Scriptable out = Js.obj();
               Js.set(out, "slot", i);
               Js.set(out, "item", s);
               return out;
            }
         }

         return null;
      });
      Js.def(t, "count", a -> {
         need();
         String name = a.str(1);
         int n = 0;
         for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            Scriptable v = stack(s);
            if (v != null && Js.str(Js.get(v, "name")).equalsIgnoreCase(name)) {
               n += s.getCount();
            }
         }

         return n;
      });
      // click(slot, button=0, mode=0)：当前打开的容器（没开就是玩家背包）里点一下；slot 是容器槽位号
      Js.defProc(t, "click", a -> {
         need();
         AbstractContainerMenu c = mc.player.containerMenu;
         // mode 是 1.8 的点击模式编号（0 拾取 / 1 Shift / 2 数字键 / 3 中键 / 4 丢弃 / 5 拖动 / 6 双击），和 ContainerInput 的 id 一样
         int mode = a.i(3, 0);
         ContainerInput input = mode >= 0 && mode < ContainerInput.values().length ? ContainerInput.values()[mode] : ContainerInput.PICKUP;
         mc.gameMode.handleContainerInput(c.containerId, a.i(1, 0), a.i(2, 0), input, mc.player);
      });
      // container() -> {title, size, slots}，没开容器时 nil；containerStack(i) -> 容器槽位上的物品
      Js.def(t, "container", a -> {
         if (mc.player == null || !(mc.gui.screen() instanceof AbstractContainerScreen<?> screen) || screen instanceof InventoryScreen) {
            return null;
         }

         AbstractContainerMenu c = mc.player.containerMenu;
         Scriptable info = Js.obj();
         int size = c.slots.size() - 36;
         if (c instanceof ChestMenu chest) {
            Js.set(info, "title", screen.getTitle().getString());
            size = chest.getContainer().getContainerSize();
         } else {
            Js.set(info, "title", ScreenNames.name(screen));
         }

         Js.set(info, "size", Math.max(0, size));
         Js.set(info, "slots", c.slots.size());
         Js.set(info, "windowId", c.containerId);
         Js.set(info, "chest", screen instanceof ContainerScreen);
         Js.set(info, "raw", c);
         return info;
      });
      Js.def(t, "containerStack", a -> {
         need();
         AbstractContainerMenu c = mc.player.containerMenu;
         int i = a.i(1, 0);
         if (i < 0 || i >= c.slots.size()) {
            return null;
         }

         Slot s = c.slots.get(i);
         return stack(s.getItem());
      });
      Js.defProc(t, "open", a -> ScriptClientLib.main(() -> {
         if (mc.player != null) {
            mc.gui.setScreen(new InventoryScreen(mc.player));
         }
      }));
      Js.defProc(t, "close", a -> ScriptClientLib.main(() -> {
         if (mc.player != null) {
            mc.player.closeContainer();
         }
      }));
      return t;
   }
}
