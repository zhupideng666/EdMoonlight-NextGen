package wtf.moonlight.script;

import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.util.render.animations.UiEffects;

/**
 * animation.*：客户端自带的动画（Silent Chest View 的弹出 / 点击波纹 / 按下）可以直接调用，
 * 另有 tween（定长过渡）、spring（弹簧）、pop（Silent Chest View 那种弹出 / 收回）对象自己写动画。
 */
final class ScriptAnimLib {
   private ScriptAnimLib() {
   }

   private static float dt(long[] last) {
      long now = System.nanoTime();
      float d = last[0] == 0L ? 0.0F : Math.min(0.1F, (now - last[0]) / 1.0E9F);
      last[0] = now;
      return d;
   }

   static LuaTable create() {
      LuaTable t = new LuaTable();
      // 内置效果
      // ripple(cx, cy, size=18, progress 0..1, color=white)：Silent Chest View 的点击波纹
      t.set("ripple", Lua.proc("ripple", a -> UiEffects.ripple(
         Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 18), Lua.f(a, 4, 0), Lua.awt(Lua.color(a, 5, -1))
      )));
      // press(elapsedMs) -> 缩放：槽位按下 180ms 内缩小再弹回
      t.set("press", Lua.fn("press", a -> LuaValue.valueOf(UiEffects.press((long)Lua.d(a, 1, 0)))));
      // 弹出曲线：popOpen(from, t) / popClose(from, t) / popAlpha(value) / popScale(value)
      t.set("popOpen", Lua.fn("popOpen", a -> LuaValue.valueOf(UiEffects.popOpen(Lua.f(a, 1, 0), Lua.f(a, 2, 0)))));
      t.set("popClose", Lua.fn("popClose", a -> LuaValue.valueOf(UiEffects.popClose(Lua.f(a, 1, 1), Lua.f(a, 2, 0)))));
      t.set("popAlpha", Lua.fn("popAlpha", a -> LuaValue.valueOf(UiEffects.popAlpha(Lua.f(a, 1, 0)))));
      t.set("popScale", Lua.fn("popScale", a -> LuaValue.valueOf(UiEffects.popScale(Lua.f(a, 1, 0)))));
      t.set("ease", Lua.fn("ease", a -> LuaValue.valueOf(ScriptUtilLib.ease(Lua.s(a, 1, "linear"), Lua.d(a, 2, 0)))));
      // pulse(periodMs=1000, [offsetMs]) -> 0..1..0 的正弦往复
      t.set("pulse", Lua.fn("pulse", a -> {
         double period = Math.max(1.0, Lua.d(a, 1, 1000));
         double ph = (System.currentTimeMillis() + Lua.d(a, 2, 0)) % period / period;
         return LuaValue.valueOf(0.5 - 0.5 * Math.cos(ph * Math.PI * 2.0));
      }));
      t.set("RIPPLE_MS", LuaValue.valueOf(UiEffects.RIPPLE_MS));
      t.set("tween", Lua.fn("tween", a -> tween(Lua.d(a, 1, 300), Lua.s(a, 2, "outCubic"))));
      t.set("spring", Lua.fn("spring", a -> spring(Lua.d(a, 1, 0), Lua.d(a, 2, 180), Lua.d(a, 3, 18))));
      t.set("pop", Lua.fn("pop", a -> pop(Lua.f(a, 1, UiEffects.POP_OPEN_TIME * 1000.0F) / 1000.0F, Lua.f(a, 2, UiEffects.POP_CLOSE_TIME * 1000.0F) / 1000.0F)));
      return t;
   }

   /**
    * tween(durationMs, easing)：0 ↔ 1 的定长过渡。w:forward() / w:backward() 换方向（从当前值接着走），
    * w:value() 缓动后的值，w:progress() 线性进度，w:finished()，w:set(0..1) 直接跳到。
    */
   private static LuaTable tween(double durationMs, String easing) {
      double[] st = {0.0, 1.0};
      long[] last = {0L};
      LuaTable w = new LuaTable();
      Runnable step = () -> {
         float d = dt(last);
         st[0] = Math.max(0.0, Math.min(1.0, st[0] + st[1] * d * 1000.0 / Math.max(1.0, durationMs)));
      };
      w.set("forward", Lua.method(w, "forward", b -> {
         st[1] = 1.0;
         return w;
      }));
      w.set("backward", Lua.method(w, "backward", b -> {
         st[1] = -1.0;
         return w;
      }));
      w.set("toggle", Lua.method(w, "toggle", b -> {
         st[1] = -st[1];
         return w;
      }));
      w.set("direction", Lua.method(w, "direction", b -> LuaValue.valueOf(st[1] > 0.0 ? "forward" : "backward")));
      w.set("set", Lua.method(w, "set", b -> {
         st[0] = Math.max(0.0, Math.min(1.0, Lua.d(b, 1, 0)));
         return w;
      }));
      w.set("progress", Lua.method(w, "progress", b -> {
         step.run();
         return LuaValue.valueOf(st[0]);
      }));
      w.set("value", Lua.method(w, "value", b -> {
         step.run();
         return LuaValue.valueOf(ScriptUtilLib.ease(easing, st[0]));
      }));
      w.set("finished", Lua.method(w, "finished", b -> LuaValue.valueOf(st[1] > 0.0 ? st[0] >= 1.0 : st[0] <= 0.0)));
      return w;
   }

   /** spring(start, stiffness=180, damping=18)：s:target(v) 设目标，s:value() 每帧推进并返回当前值，s:set(v) 直接跳到，s:settled()。 */
   private static LuaTable spring(double start, double stiffness, double damping) {
      double[] st = {start, 0.0, start};
      long[] last = {0L};
      LuaTable s = new LuaTable();
      s.set("target", Lua.method(s, "target", b -> {
         st[2] = Lua.d(b, 1, st[2]);
         return s;
      }));
      s.set("set", Lua.method(s, "set", b -> {
         st[0] = st[2] = Lua.d(b, 1, st[0]);
         st[1] = 0.0;
         return s;
      }));
      s.set("value", Lua.method(s, "value", b -> {
         float d = dt(last);
         // 小步积分，帧率低时也稳定
         int n = Math.max(1, (int)Math.ceil(d / 0.008));
         double h = d / n;
         for (int i = 0; i < n; i++) {
            double acc = stiffness * (st[2] - st[0]) - damping * st[1];
            st[1] += acc * h;
            st[0] += st[1] * h;
         }

         return LuaValue.valueOf(st[0]);
      }));
      s.set("velocity", Lua.method(s, "velocity", b -> LuaValue.valueOf(st[1])));
      s.set("settled", Lua.method(s, "settled", b -> LuaValue.valueOf(Math.abs(st[2] - st[0]) < 1.0E-3 && Math.abs(st[1]) < 1.0E-3)));
      return s;
   }

   /**
    * pop([openMs], [closeMs])：和 Silent Chest View 一样的弹出 / 收回（打开结尾轻微回弹）。
    * p:open() / p:close() / p:set(open)，p:value() 进度（会略超过 1），p:alpha()、p:scale() 对应的透明度和缩放，p:visible()。
    */
   private static LuaTable pop(float openTime, float closeTime) {
      float[] st = {0.0F, 0.0F, 0.0F};
      boolean[] opening = {false};
      long[] last = {0L};
      LuaTable p = new LuaTable();
      Runnable step = () -> {
         float d = dt(last);
         boolean open = opening[0];
         if (open ? st[0] >= 1.0F && st[1] >= 1.0F : st[0] <= 0.0F) {
            return;
         }

         st[1] = Math.min(1.0F, st[1] + d / Math.max(0.01F, open ? openTime : closeTime));
         st[0] = open ? UiEffects.popOpen(st[2], st[1]) : UiEffects.popClose(st[2], st[1]);
         if (st[1] >= 1.0F) {
            st[0] = open ? 1.0F : 0.0F;
         }
      };
      java.util.function.Consumer<Boolean> setOpen = open -> {
         if (open != opening[0]) {
            opening[0] = open;
            st[2] = st[0];
            st[1] = 0.0F;
         }
      };
      p.set("open", Lua.method(p, "open", b -> {
         setOpen.accept(true);
         return p;
      }));
      p.set("close", Lua.method(p, "close", b -> {
         setOpen.accept(false);
         return p;
      }));
      p.set("set", Lua.method(p, "set", b -> {
         setOpen.accept(b.arg1().toboolean());
         return p;
      }));
      p.set("value", Lua.method(p, "value", b -> {
         step.run();
         return LuaValue.valueOf(st[0]);
      }));
      p.set("alpha", Lua.method(p, "alpha", b -> {
         step.run();
         return LuaValue.valueOf(UiEffects.popAlpha(st[0]));
      }));
      p.set("scale", Lua.method(p, "scale", b -> {
         step.run();
         return LuaValue.valueOf(UiEffects.popScale(st[0]));
      }));
      p.set("visible", Lua.method(p, "visible", b -> {
         step.run();
         return LuaValue.valueOf(st[0] > 0.01F);
      }));
      p.set("opening", Lua.method(p, "opening", b -> LuaValue.valueOf(opening[0])));
      return p;
   }
}
