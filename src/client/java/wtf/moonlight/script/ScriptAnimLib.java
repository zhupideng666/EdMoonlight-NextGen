package wtf.moonlight.script;

import org.mozilla.javascript.Scriptable;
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

   static Scriptable create() {
      Scriptable t = Js.obj();
      // 内置效果
      // ripple(cx, cy, size=18, progress 0..1, color=white)：Silent Chest View 的点击波纹
      Js.defProc(t, "ripple", a -> UiEffects.ripple(
         a.f(1, 0), a.f(2, 0), a.f(3, 18), a.f(4, 0), Js.awt(a.color(5, -1))
      ));
      // press(elapsedMs) -> 缩放：槽位按下 180ms 内缩小再弹回
      Js.def(t, "press", a -> UiEffects.press((long)a.d(1, 0)));
      // 弹出曲线：popOpen(from, t) / popClose(from, t) / popAlpha(value) / popScale(value)
      Js.def(t, "popOpen", a -> UiEffects.popOpen(a.f(1, 0), a.f(2, 0)));
      Js.def(t, "popClose", a -> UiEffects.popClose(a.f(1, 1), a.f(2, 0)));
      Js.def(t, "popAlpha", a -> UiEffects.popAlpha(a.f(1, 0)));
      Js.def(t, "popScale", a -> UiEffects.popScale(a.f(1, 0)));
      Js.def(t, "ease", a -> ScriptUtilLib.ease(a.s(1, "linear"), a.d(2, 0)));
      // pulse(periodMs=1000, [offsetMs]) -> 0..1..0 的正弦往复
      Js.def(t, "pulse", a -> {
         double period = Math.max(1.0, a.d(1, 1000));
         double ph = (System.currentTimeMillis() + a.d(2, 0)) % period / period;
         return 0.5 - 0.5 * Math.cos(ph * Math.PI * 2.0);
      });
      Js.set(t, "RIPPLE_MS", UiEffects.RIPPLE_MS);
      Js.def(t, "tween", a -> tween(a.d(1, 300), a.s(2, "outCubic")));
      Js.def(t, "spring", a -> spring(a.d(1, 0), a.d(2, 180), a.d(3, 18)));
      Js.def(t, "pop", a -> pop(a.f(1, UiEffects.POP_OPEN_TIME * 1000.0F) / 1000.0F, a.f(2, UiEffects.POP_CLOSE_TIME * 1000.0F) / 1000.0F));
      return t;
   }

   /**
    * tween(durationMs, easing)：0 ↔ 1 的定长过渡。w.forward() / w.backward() 换方向（从当前值接着走），
    * w.value() 缓动后的值，w.progress() 线性进度，w.finished()，w.set(0..1) 直接跳到。
    */
   private static Scriptable tween(double durationMs, String easing) {
      double[] st = {0.0, 1.0};
      long[] last = {0L};
      Scriptable w = Js.obj();
      Runnable step = () -> {
         float d = dt(last);
         st[0] = Math.max(0.0, Math.min(1.0, st[0] + st[1] * d * 1000.0 / Math.max(1.0, durationMs)));
      };
      Js.def(w, "forward", b -> {
         st[1] = 1.0;
         return w;
      });
      Js.def(w, "backward", b -> {
         st[1] = -1.0;
         return w;
      });
      Js.def(w, "toggle", b -> {
         st[1] = -st[1];
         return w;
      });
      Js.def(w, "direction", b -> st[1] > 0.0 ? "forward" : "backward");
      Js.def(w, "set", b -> {
         st[0] = Math.max(0.0, Math.min(1.0, b.d(1, 0)));
         return w;
      });
      Js.def(w, "progress", b -> {
         step.run();
         return st[0];
      });
      Js.def(w, "value", b -> {
         step.run();
         return ScriptUtilLib.ease(easing, st[0]);
      });
      Js.def(w, "finished", b -> st[1] > 0.0 ? st[0] >= 1.0 : st[0] <= 0.0);
      return w;
   }

   /** spring(start, stiffness=180, damping=18)：s.target(v) 设目标，s.value() 每帧推进并返回当前值，s.set(v) 直接跳到，s.settled()。 */
   private static Scriptable spring(double start, double stiffness, double damping) {
      double[] st = {start, 0.0, start};
      long[] last = {0L};
      Scriptable s = Js.obj();
      Js.def(s, "target", b -> {
         st[2] = b.d(1, st[2]);
         return s;
      });
      Js.def(s, "set", b -> {
         st[0] = st[2] = b.d(1, st[0]);
         st[1] = 0.0;
         return s;
      });
      Js.def(s, "value", b -> {
         float d = dt(last);
         // 小步积分，帧率低时也稳定
         int n = Math.max(1, (int)Math.ceil(d / 0.008));
         double h = d / n;
         for (int i = 0; i < n; i++) {
            double acc = stiffness * (st[2] - st[0]) - damping * st[1];
            st[1] += acc * h;
            st[0] += st[1] * h;
         }

         return st[0];
      });
      Js.def(s, "velocity", b -> st[1]);
      Js.def(s, "settled", b -> Math.abs(st[2] - st[0]) < 1.0E-3 && Math.abs(st[1]) < 1.0E-3);
      return s;
   }

   /**
    * pop([openMs], [closeMs])：和 Silent Chest View 一样的弹出 / 收回（打开结尾轻微回弹）。
    * p.open() / p.close() / p.set(open)，p.value() 进度（会略超过 1），p.alpha()、p.scale() 对应的透明度和缩放，p.visible()。
    */
   private static Scriptable pop(float openTime, float closeTime) {
      float[] st = {0.0F, 0.0F, 0.0F};
      boolean[] opening = {false};
      long[] last = {0L};
      Scriptable p = Js.obj();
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
      Js.def(p, "open", b -> {
         setOpen.accept(true);
         return p;
      });
      Js.def(p, "close", b -> {
         setOpen.accept(false);
         return p;
      });
      Js.def(p, "set", b -> {
         setOpen.accept(b.b(1, false));
         return p;
      });
      Js.def(p, "value", b -> {
         step.run();
         return st[0];
      });
      Js.def(p, "alpha", b -> {
         step.run();
         return UiEffects.popAlpha(st[0]);
      });
      Js.def(p, "scale", b -> {
         step.run();
         return UiEffects.popScale(st[0]);
      });
      Js.def(p, "visible", b -> {
         step.run();
         return st[0] > 0.01F;
      });
      Js.def(p, "opening", b -> opening[0]);
      return p;
   }
}
