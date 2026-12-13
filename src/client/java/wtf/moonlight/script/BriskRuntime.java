package wtf.moonlight.script;

import java.util.Set;
import java.util.function.Supplier;
import org.mozilla.javascript.Function;
import wtf.moonlight.script.brisk.Brisk;

/**
 * Brisk 风格的脚本：顶层定义了 onLoad / onPreUpdate / onPacketSent ... 这些全局函数（或调用了 modules.register*），
 * 就会有一个以脚本名命名的模块；这些事件只在这个模块开着时调用（onLoad 除外，加载时调用一次，在里面注册设置）。
 */
final class BriskRuntime {
   static final Set<String> EVENTS = Set.of(
      "onLoad", "onEnable", "onDisable", "onPreUpdate", "onPostUpdate", "onPreMotion", "onPostMotion", "onPrePlayerInput", "onPostPlayerInput",
      "onPlayerMove", "onPacketSent", "onPacketReceived", "onChat", "onKeyPress", "onMouse", "onRenderTick", "onRenderWorld",
      "onWorldJoin", "onDisconnect", "onGuiUpdate", "onAttackEntity", "onAntiCheatFlag", "getRotations", "onSwing", "onTick"
   );
   private static final Object[] NONE = new Object[0];
  /** client.enableMovementFix() 在本 tick 被调用过。 */
   static volatile boolean movementFix;

   private BriskRuntime() {
   }

  /** 脚本顶层代码跑完之后（还在加载锁里）：是 Brisk 风格就建模块并调用 onLoad。 */
   static void afterChunk(Script s) {
      boolean brisk = s.briskModule != null;
      for (String e : EVENTS) {
         if (Js.own(s.scope, e) instanceof Function) {
            brisk = true;
            break;
         }
      }

      if (!brisk) {
         return;
      }

      BriskSupport.module(s);
      Object onLoad = Js.own(s.scope, "onLoad");
      if (onLoad instanceof Function) {
         Js.call(onLoad, s.scope, null, NONE);
      }
   }

   private static Object handler(Script s, String event) {
      ScriptModule m = s.briskModule;
      if (m == null || !m.isEnabled() || !s.active()) {
         return null;
      }

      Object fn = Js.own(s.scope, event);
      return fn instanceof Function ? fn : null;
   }

   static boolean any(String event) {
      for (Script s : ScriptManager.activeScripts()) {
         try {
            if (handler(s, event) != null) {
               return true;
            }
         } catch (RuntimeException ignored) {
            return true;
         }
      }

      return false;
   }

  /** 调用所有开着的 Brisk 模块的 event；有一个返回 false 就返回 false（取消）。参数懒创建，没人监听时不创建对象。 */
   static boolean fire(String event, Supplier<Object[]> args) {
      boolean keep = true;
      Object[] a = null;
      for (Script s : ScriptManager.activeScripts()) {
         if (!s.acquire()) {
            continue;
         }

         try {
            Object fn = handler(s, event);
            if (fn != null) {
               if (a == null) {
                  a = args.get();
               }

               keep &= !Js.isFalse(s.invoke(event, fn, null, a, Script.FRAME_BUDGET));
            }
         } finally {
            s.lock.unlock();
         }
      }

      return keep;
   }

   static void fire0(String event) {
      fire(event, () -> NONE);
   }

  /** 模块开关时（只对脚本自己的 Brisk 模块）。 */
   static void moduleToggled(ScriptModule m, boolean enabled) {
      Script s = m.script;
      if (s.briskModule != m || !s.active()) {
         return;
      }

      Object fn = Js.own(s.scope, enabled ? "onEnable" : "onDisable");
      if (fn instanceof Function) {
         s.invoke(enabled ? "onEnable" : "onDisable", fn, null, NONE, Script.FRAME_BUDGET);
      }
   }

  /** getRotations：第一个返回 [yaw, pitch]（或 {yaw, pitch}）的脚本生效，本 tick 静默转头（enableMovementFix 时修正移动方向）。 */
   static float[] rotations() {
      movementFix = false;
      for (Script s : ScriptManager.activeScripts()) {
         Object fn = handler(s, "getRotations");
         if (fn == null) {
            continue;
         }

         Object r = s.invoke("getRotations", fn, null, NONE, Script.FRAME_BUDGET);
         if (r == Script.FAILED || Js.isNil(r)) {
            continue;
         }

         Object yaw = Js.get(r, "yaw");
         Object pitch = Js.get(r, "pitch");
         if (!(yaw instanceof Number)) {
            java.util.List<Object> l = Js.list(r);
            if (l.size() >= 2) {
               yaw = l.get(0);
               pitch = l.get(1);
            }
         }

         if (yaw instanceof Number y && pitch instanceof Number p) {
            return new float[]{y.floatValue(), p.floatValue()};
         }
      }

      return null;
   }

  /** 原版对象 → Brisk 包装（Entity、ItemStack ...）。 */
   static Object wrap(Object o) {
      return Brisk.Access.wrap(o);
   }
}
