package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.mozilla.javascript.Function;

/** 某个作用域（整个脚本或一个脚本模块）上用 on(name, fn) 注册的事件处理函数。 */
final class ScriptListeners {
  /** 可用事件名（规范写法）。onXxx 风格的处理函数名 = "on" + 首字母大写。 */
   static final List<String> EVENTS = List.of(
      "tick", "update", "preMotion", "postMotion", "move", "moveInput", "strafe", "jump", "attack",
      "packetSend", "packetReceive", "chat", "sendMessage", "key", "mouse",
      "render2D", "render3D", "shader2D", "nameTag", "worldChange", "teleport", "screen",
      "enable", "disable", "load", "unload",
      "moduleToggle", "settingChange", "message", "death", "respawn", "damage"
   );
   private static final Map<String, String> CANONICAL = new ConcurrentHashMap<>();
   private static final Map<String, String> HANDLER = new ConcurrentHashMap<>();

   static {
      for (String e : EVENTS) {
         CANONICAL.put(e.toLowerCase(Locale.ROOT), e);
         HANDLER.put(e, "on" + Character.toUpperCase(e.charAt(0)) + e.substring(1));
      }

      CANONICAL.put("render", "render2D");
      CANONICAL.put("world", "worldChange");
      CANONICAL.put("motion", "preMotion");
   }

   private final Map<String, List<Function>> map = new ConcurrentHashMap<>();

   static String canonical(String name) {
      String c = CANONICAL.get(name.toLowerCase(Locale.ROOT));
      if (c == null) {
         throw Js.error("unknown event '" + name + "'. Events: " + String.join(", ", EVENTS));
      }

      return c;
   }

  /** 事件名 → 处理函数字段名（"tick" → "onTick"）。 */
   static String handlerName(String event) {
      return HANDLER.get(event);
   }

   void add(String event, Object fn) {
      if (!(fn instanceof Function)) {
         throw Js.error("function expected for event '" + event + "'");
      }

      this.map.computeIfAbsent(canonical(event), k -> new CopyOnWriteArrayList<>()).add((Function)fn);
   }

  /** fn 为 nil 时去掉该事件的全部处理函数。 */
   void remove(String event, Object fn) {
      List<Function> list = this.map.get(canonical(event));
      if (list != null) {
         if (!(fn instanceof Function)) {
            list.clear();
         } else {
            list.remove(fn);
         }
      }
   }

   List<Function> get(String event) {
      List<Function> list = this.map.get(event);
      return list == null || list.isEmpty() ? null : list;
   }

   boolean has(String event) {
      List<Function> list = this.map.get(event);
      return list != null && !list.isEmpty();
   }

   List<String> names() {
      List<String> out = new ArrayList<>();
      this.map.forEach((k, v) -> {
         if (!v.isEmpty()) {
            out.add(k);
         }
      });
      return out;
   }

   void clear() {
      this.map.clear();
   }
}
