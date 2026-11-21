package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.mozilla.javascript.Function;
import wtf.moonlight.Client;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.RangeValue;

/**
 * 模块开关 / 设置变化给脚本的通知：
 * - moduleToggle(name, enabled, module) 事件：任意模块（内置的和脚本的）开关时，下一个主线程循环里发出；
 * - settingChange(module, setting, value, old) 事件：有脚本监听时每 tick 对比一次所有设置；
 * - s.onChange(fn) / modules.onSetting(module, setting, fn)：只看一个设置。
 * 设置没有统一的 setter（各个 Value 子类直接改字段），所以按 tick 对比快照，不改 Value 类。
 */
public final class ScriptSettingWatch {
   private static final class Watch {
      final Script script;
      final Value value;
      final Function fn;
      Object last;

      Watch(Script script, Value value, Function fn) {
         this.script = script;
         this.value = value;
         this.fn = fn;
         this.last = snapshot(value);
      }
   }

   private static final List<Watch> WATCHES = new ArrayList<>();
   /** settingChange 事件用：模块名/设置名 → 快照。 */
   private static final Map<Value, Object> ALL = new HashMap<>();
   private static boolean allPrimed;

   private ScriptSettingWatch() {
   }

   /** Module.setEnabled 末尾调用（任意线程）。没有脚本时什么都不做。 */
   public static void moduleToggled(Module m, boolean enabled) {
      Script[] scripts = ScriptManager.activeScripts();
      if (scripts.length == 0) {
         return;
      }

      boolean any = false;
      for (Script s : scripts) {
         any |= s.listens("moduleToggle");
      }

      if (!any) {
         return;
      }

      String name = m.getName();
      Runnable fire = () -> {
         for (Script s : ScriptManager.activeScripts()) {
            if (s.listens("moduleToggle")) {
               s.dispatch("moduleToggle", name, enabled, m);
            }
         }
      };
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      // 下一轮再发：不在别的模块的 onEnable 中间调用脚本（脚本里再开关模块也不会递归）
      mc.execute(fire);
   }

   static synchronized void watch(Script script, Value value, Function fn) {
      WATCHES.add(new Watch(script, value, fn));
   }

   static synchronized void release(Script script) {
      WATCHES.removeIf(w -> w.script == script);
   }

   /** 设置当前值的快照（可以用 equals 比较）。 */
   static Object snapshot(Value v) {
      if (v instanceof MultiBoolValue m) {
         List<Boolean> l = new ArrayList<>();
         for (BoolValue b : m.getValues()) {
            l.add(b.get());
         }

         return l;
      }

      if (v instanceof RangeValue r) {
         return List.of(r.getLow(), r.getHigh());
      }

      if (v instanceof ColorValue c) {
         return c.getValue() == null ? 0 : c.getValue().getRGB();
      }

      Object o = ScriptValues.get(v);
      return Js.isObj(o) ? String.valueOf(o) : o;
   }

   /** 每个客户端 tick（ScriptEvents.onTick）。 */
   static void tick() {
      List<Watch> due = null;
      synchronized (ScriptSettingWatch.class) {
         for (Watch w : WATCHES) {
            Object now = snapshot(w.value);
            if (!Objects.equals(now, w.last)) {
               if (due == null) {
                  due = new ArrayList<>();
               }

               due.add(w);
            }
         }
      }

      if (due != null) {
         for (Watch w : due) {
            Object old = w.last;
            w.last = snapshot(w.value);
            if (w.script.active()) {
               w.script.invoke("onChange " + w.value.getName(), w.fn, null, new Object[]{ScriptValues.get(w.value), old}, Script.FRAME_BUDGET);
            }
         }
      }

      boolean any = false;
      for (Script s : ScriptManager.activeScripts()) {
         any |= s.listens("settingChange");
      }

      if (!any) {
         allPrimed = false;
         ALL.clear();
         return;
      }

      List<Object[]> changes = new ArrayList<>();
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         for (Value v : m.getValues()) {
            Object now = snapshot(v);
            Object old = ALL.put(v, now);
            if (allPrimed && old != null && !Objects.equals(now, old)) {
               changes.add(new Object[]{m.getName(), v.getName(), ScriptValues.get(v), old});
            }
         }
      }

      allPrimed = true;
      for (Object[] c : changes) {
         for (Script s : ScriptManager.activeScripts()) {
            if (s.listens("settingChange")) {
               s.dispatch("settingChange", c);
            }
         }
      }
   }
}
