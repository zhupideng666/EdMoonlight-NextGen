package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Scriptable;

/**
 * ipc.*：脚本之间通信。每个脚本有自己的作用域，对象不能直接共享，所以传的值都按 JSON 复制一份
 * （数字 / 字符串 / 布尔 / 数组 / 普通对象；Java 对象按引用传，比如实体）。
 * - 共享存储：ipc.set(key, v) / ipc.get(key)（游戏内存里，重启清空）
 * - 频道：ipc.on(channel, fn(data, from)) / ipc.emit(channel, data)（同步调用，每个接收方在自己的锁里）
 * - 导出函数：ipc.export(name, fn) / ipc.call(script, name, ...args) → 返回值
 */
final class ScriptIpc {
   private record Listener(Script script, String channel, Function fn) {
   }

   private record Export(Script script, Function fn) {
   }

   private static final Map<String, Object> SHARED = new ConcurrentHashMap<>();
   private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
  /** 脚本名（小写）→ 名字 → 导出函数。 */
   private static final Map<String, Map<String, Export>> EXPORTS = new ConcurrentHashMap<>();
   private static int depth;

   private ScriptIpc() {
   }

   static Object shared(String key) {
      return SHARED.get(key);
   }

   static void release(Script s) {
      LISTENERS.removeIf(l -> l.script == s);
      EXPORTS.remove(ScriptManager.key(s.name));
   }

  /** JS 值 → 与作用域无关的 Java 数据（Map / List / 原始值；Java 对象原样）。 */
   static Object detach(Object v) {
      return detach(v, 0);
   }

   private static Object detach(Object v, int depth) {
      if (depth > 32) {
         throw Js.error("ipc: value nested too deep (cycle?)");
      }

      if (Js.isNil(v)) {
         return null;
      }

      if (v instanceof Function) {
         throw Js.error("ipc: functions cannot be sent between scripts (use ipc.export)");
      }

      if (Js.isArr(v)) {
         List<Object> out = new ArrayList<>();
         for (Object x : Js.list(v)) {
            out.add(detach(x, depth + 1));
         }

         return out;
      }

      if (Js.isObj(v)) {
         Map<String, Object> out = new java.util.LinkedHashMap<>();
         for (Object k : Js.keys(v)) {
            String key = String.valueOf(k);
            out.put(key, detach(Js.get(v, key), depth + 1));
         }

         return out;
      }

      if (v instanceof CharSequence cs) {
         return cs.toString();
      }

      if (v instanceof Number || v instanceof Boolean) {
         return v;
      }

      return Js.java(v);
   }

  /** 在 target 脚本里调用 fn（target 自己的锁和看门狗），参数先复制。 */
   private static Object deliver(Script target, Function fn, String where, Object[] args) {
      if (!target.active()) {
         return Script.FAILED;
      }

      if (depth > 8) {
         throw Js.error("ipc: too many nested calls between scripts");
      }

      depth++;
      try {
  // Map / List 在目标脚本的作用域里转成 JS 对象 / 数组（Js.of 用当前脚本的作用域）
         return target.guarded(where, () -> {
            Object[] in = new Object[args.length];
            for (int i = 0; i < in.length; i++) {
               in[i] = Js.of(args[i]);
            }

            return Js.call(fn, target.scope, null, in);
         }, Script.FRAME_BUDGET);
      } finally {
         depth--;
      }
   }

   static Scriptable create(Script script) {
      Scriptable t = Js.obj();
      Js.defProc(t, "set", a -> {
         Object v = detach(a.arg(2));
         if (v == null) {
            SHARED.remove(a.str(1));
         } else {
            SHARED.put(a.str(1), v);
         }
      });
      Js.def(t, "get", a -> {
         Object v = SHARED.get(a.str(1));
         return v == null ? a.arg(2) : Js.of(v);
      });
      Js.def(t, "has", a -> SHARED.containsKey(a.str(1)));
      Js.defProc(t, "remove", a -> SHARED.remove(a.str(1)));
      Js.def(t, "keys", a -> Js.strings(new ArrayList<>(SHARED.keySet())));
  // on(channel, fn(data, fromScript)) -> 取消函数
      Js.def(t, "on", a -> {
         Listener l = new Listener(script, a.str(1), a.fn(2));
         LISTENERS.add(l);
         return Js.proc("off", b -> LISTENERS.remove(l));
      });
      Js.defProc(t, "off", a -> {
         String ch = a.str(1);
         LISTENERS.removeIf(l -> l.script == script && l.channel.equals(ch) && (a.nil(2) || l.fn == a.arg(2)));
      });
  // emit(channel, data) -> 收到的脚本数
      Js.def(t, "emit", a -> {
         String ch = a.str(1);
         Object data = detach(a.arg(2));
         int n = 0;
         for (Listener l : LISTENERS) {
            if (l.channel.equals(ch)) {
               n++;
               if (l.script == script) {
                  Js.call(l.fn, script.scope, null, new Object[]{Js.of(data), script.name});
               } else {
                  deliver(l.script, l.fn, "ipc " + ch, new Object[]{data, script.name});
               }
            }
         }

  // 也作为 message 事件发给所有脚本（script.on("message", fn(channel, data, from))）
         for (Script s : ScriptManager.activeScripts()) {
            if (s != script && s.listens("message")) {
               s.dispatch("message", ch, data, script.name);
            }
         }

         return n;
      });
  // export(name, fn)：别的脚本用 ipc.call(本脚本名, name, ...) 调用
      Js.defProc(t, "export", a -> EXPORTS.computeIfAbsent(ScriptManager.key(script.name), k -> new ConcurrentHashMap<>())
         .put(a.str(1), new Export(script, a.fn(2))));
      Js.def(t, "call", a -> {
         String target = a.str(1);
         String name = a.str(2);
         Map<String, Export> m = EXPORTS.get(ScriptManager.key(target));
         Export e = m == null ? null : m.get(name);
         if (e == null) {
            throw Js.error("ipc.call: script '" + target + "' does not export '" + name + "'");
         }

         Object[] rest = a.sub(3).raw();
         Object[] args = new Object[rest.length];
         for (int i = 0; i < rest.length; i++) {
            args[i] = detach(rest[i]);
         }

         if (e.script == script) {
            return Js.call(e.fn, script.scope, null, rest);
         }

         Object r = deliver(e.script, e.fn, "ipc.call " + name, args);
         if (r == Script.FAILED) {
            throw Js.error("ipc.call " + target + "." + name + " failed (see the other script's error)");
         }

  // 返回值从对方作用域复制回来
         Object back = detach(r);
         return Js.of(back);
      });
      Js.def(t, "exports", a -> {
         Map<String, Export> m = EXPORTS.get(ScriptManager.key(a.str(1)));
         return Js.strings(m == null ? List.of() : new ArrayList<>(m.keySet()));
      });
  // scripts() -> 已加载的脚本名
      Js.def(t, "scripts", a -> {
         List<String> out = new ArrayList<>();
         for (Script s : ScriptManager.activeScripts()) {
            if (s.file != null) {
               out.add(s.name);
            }
         }

         return Js.strings(out);
      });
      Js.def(t, "loaded", a -> {
         Script s = ScriptManager.get().find(a.str(1));
         return s != null && s.active();
      });
      return t;
   }
}
