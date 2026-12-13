package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.module.impl.player.loadout.tree.LoadoutScripts;

/**
 * invmanager.*：给 InvManager 规则树注册自定义节点，注册的名字出现在思维导图编辑器里。
 * <pre>
 * invmanager.filter("满血药", function (stack, arg) { return stack.effects.indexOf("instant_health") >= 0; });
 * invmanager.score("药水优先", function (stack, arg) { return stack.count; });
 * invmanager.condition("残血", function (ctx, arg) { return ctx.health < Number(arg || 10); });
 * </pre>
 * stack 是 inventory 物品表（name / count / damage / enchants / raw …）再加 {@code effects}（药水效果 ID 路径）和
 * {@code tags}（物品标签 ID）；ctx 是 {health, maxHealth, absorption, food, items[0..35], offhand}。
 * 回调在主线程整理背包时调用，每次限时 {@link #BUDGET} ms；出错或超时当作不匹配 / 0 / 不成立。脚本卸载时自动注销。
 */
final class ScriptLoadoutLib {
   private static final long BUDGET = 20L;

   private ScriptLoadoutLib() {
   }

   static Scriptable create(Script s) {
      Scriptable lib = Js.obj();
      Js.def(lib, "filter", a -> {
         String name = a.str(1);
         Function fn = a.fn(2);
         LoadoutScripts.registerFilter(s, name, (stack, arg) -> Script.ok(
            s.guarded("invmanager.filter " + name, () -> Js.call(fn, s.scope, null, new Object[]{stackObj(stack), arg}), BUDGET)));
         return null;
      });
      Js.def(lib, "score", a -> {
         String name = a.str(1);
         Function fn = a.fn(2);
         LoadoutScripts.registerScore(s, name, (stack, arg) -> {
            Object r = s.guarded("invmanager.score " + name, () -> Js.call(fn, s.scope, null, new Object[]{stackObj(stack), arg}), BUDGET);
            if (r == Script.FAILED) {
               return 0.0;
            }
            double v = Js.num(r);
            return Double.isNaN(v) ? 0.0 : v;
         });
         return null;
      });
      Js.def(lib, "condition", a -> {
         String name = a.str(1);
         Function fn = a.fn(2);
         LoadoutScripts.registerCondition(s, name, arg -> Script.ok(
            s.guarded("invmanager.condition " + name, () -> Js.call(fn, s.scope, null, new Object[]{ctxObj(), arg}), BUDGET)));
         return null;
      });
      Js.def(lib, "names", a -> {
         Scriptable o = Js.obj();
         Js.set(o, "filters", Js.strings(LoadoutScripts.names(LoadoutScripts.Kind.FILTER)));
         Js.set(o, "scores", Js.strings(LoadoutScripts.names(LoadoutScripts.Kind.SCORE)));
         Js.set(o, "conditions", Js.strings(LoadoutScripts.names(LoadoutScripts.Kind.CONDITION)));
         return o;
      });
      return lib;
   }

   static void unregister(Script s) {
      LoadoutScripts.unregisterAll(s);
   }

   private static Object stackObj(ItemStack stack) {
      Scriptable t = ScriptInventoryLib.stack(stack);
      if (t == null) {
         return null;
      }
      List<String> effects = new ArrayList<>();
      PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
      if (contents != null) {
         for (MobEffectInstance e : contents.getAllEffects()) {
            var id = BuiltInRegistries.MOB_EFFECT.getKey(e.getEffect().value());
            if (id != null) {
               effects.add(id.getPath());
            }
         }
      }
      List<String> tags = new ArrayList<>();
      BuiltInRegistries.ITEM.wrapAsHolder(stack.getItem()).tags().forEach(tag -> tags.add(tag.location().toString()));
      Js.set(t, "effects", Js.strings(effects));
      Js.set(t, "tags", Js.strings(tags));
      Js.set(t, "id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
      return t;
   }

   private static Object ctxObj() {
      Scriptable ctx = Js.obj();
      LocalPlayer p = Minecraft.getInstance().player;
      if (p == null) {
         return ctx;
      }
      Js.set(ctx, "health", (double)p.getHealth());
      Js.set(ctx, "maxHealth", (double)p.getMaxHealth());
      Js.set(ctx, "absorption", (double)p.getAbsorptionAmount());
      Js.set(ctx, "food", p.getFoodData().getFoodLevel());
      Scriptable items = Js.newArr();
      for (int i = 0; i < 36; i++) {
         items.put(i, items, ScriptInventoryLib.stack(p.getInventory().getItem(i)));
      }
      Js.set(ctx, "items", items);
      Js.set(ctx, "offhand", ScriptInventoryLib.stack(p.getOffhandItem()));
      return ctx;
   }
}
