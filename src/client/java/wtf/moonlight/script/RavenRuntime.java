package wtf.moonlight.script;

import java.util.Set;
import java.util.function.Supplier;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import wtf.moonlight.script.raven.Raven;

/**
 * Raven B4 风格的脚本：顶层定义了 onLoad / onPreUpdate / onPacketSent ... 这些全局函数（或调用了 modules.register*），
 * 就会有一个以脚本名命名的模块；这些事件只在这个模块开着时调用（onLoad 除外，加载时调用一次，在里面注册设置）。
 */
final class RavenRuntime {
   static final Set<String> EVENTS = Set.of(
      "onLoad", "onEnable", "onDisable", "onPreUpdate", "onPreMotion", "onPostMotion", "onPrePlayerInput", "onPostPlayerInput",
      "onPlayerMove", "onPacketSent", "onPacketReceived", "onChat", "onKeyPress", "onMouse", "onRenderTick", "onRenderWorld",
      "onWorldJoin", "onDisconnect", "onGuiUpdate", "onAttackEntity", "onAntiCheatFlag", "getRotations"
   );
   /** client.enableMovementFix() 在本 tick 被调用过。 */
   static volatile boolean movementFix;

   private RavenRuntime() {
   }

   /** 脚本顶层代码跑完之后（还在加载锁里）：是 Raven 风格就建模块并调用 onLoad。 */
   static void afterChunk(Script s) {
      boolean raven = s.ravenModule != null;
      for (String e : EVENTS) {
         if (s.globals.rawget(e).isfunction()) {
            raven = true;
            break;
         }
      }

      if (!raven) {
         return;
      }

      RavenSupport.module(s);
      LuaValue onLoad = s.globals.rawget("onLoad");
      if (onLoad.isfunction()) {
         onLoad.call();
      }
   }

   private static LuaValue handler(Script s, String event) {
      ScriptModule m = s.ravenModule;
      if (m == null || !m.isEnabled() || !s.active()) {
         return null;
      }

      LuaValue fn = s.globals.rawget(event);
      return fn.isfunction() ? fn : null;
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

   /** 调用所有开着的 Raven 模块的 event；有一个返回 false 就返回 false（取消）。参数懒创建，没人监听时不创建对象。 */
   static boolean fire(String event, Supplier<Varargs> args) {
      boolean keep = true;
      Varargs a = null;
      for (Script s : ScriptManager.activeScripts()) {
         if (!s.acquire()) {
            continue;
         }

         try {
            LuaValue fn = handler(s, event);
            if (fn != null) {
               if (a == null) {
                  a = args.get();
               }

               Varargs r = s.invoke(event, fn, a, Script.FRAME_BUDGET);
               keep &= r == null || r.arg1() != LuaValue.FALSE;
            }
         } finally {
            s.lock.unlock();
         }
      }

      return keep;
   }

   static void fire0(String event) {
      fire(event, () -> LuaValue.NONE);
   }

   /** 模块开关时（只对脚本自己的 Raven 模块）。 */
   static void moduleToggled(ScriptModule m, boolean enabled) {
      Script s = m.script;
      if (s.ravenModule != m || !s.active()) {
         return;
      }

      LuaValue fn = s.globals.rawget(enabled ? "onEnable" : "onDisable");
      if (fn.isfunction()) {
         s.invoke(enabled ? "onEnable" : "onDisable", fn, LuaValue.NONE, Script.FRAME_BUDGET);
      }
   }

   /** getRotations：第一个返回 {yaw, pitch} 的脚本生效，本 tick 静默转头（enableMovementFix 时修正移动方向）。 */
   static float[] rotations() {
      movementFix = false;
      for (Script s : ScriptManager.activeScripts()) {
         LuaValue fn = handler(s, "getRotations");
         if (fn == null) {
            continue;
         }

         Varargs r = s.invoke("getRotations", fn, LuaValue.NONE, Script.FRAME_BUDGET);
         if (r == null || !r.arg1().istable()) {
            continue;
         }

         LuaValue t = r.arg1();
         LuaValue yaw = t.get(1);
         LuaValue pitch = t.get(2);
         if (yaw.isnumber() && pitch.isnumber()) {
            return new float[]{(float)yaw.todouble(), (float)pitch.todouble()};
         }
      }

      return null;
   }

   static LuaValue wrap(Object o) {
      return RavenLua.toLua(Raven.Access.wrap(o));
   }
}
