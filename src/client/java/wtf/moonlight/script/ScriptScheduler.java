package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** timer.after / timer.every：主线程上每 tick 和每帧检查一次（菜单里也跑）。 */
final class ScriptScheduler {
   private final Script script;
   private final List<Task> tasks = new ArrayList<>();
   private int nextId = 1;

   private static final class Task {
      final int id;
      final Object fn;
      final long period;
      long due;
      boolean dead;

      Task(int id, Object fn, long due, long period) {
         this.id = id;
         this.fn = fn;
         this.due = due;
         this.period = period;
      }
   }

   ScriptScheduler(Script script) {
      this.script = script;
   }

   synchronized int add(Object fn, long delayMs, long periodMs) {
      Task t = new Task(this.nextId++, fn, System.currentTimeMillis() + Math.max(0L, delayMs), periodMs);
      this.tasks.add(t);
      return t.id;
   }

   synchronized boolean cancel(int id) {
      for (Task t : this.tasks) {
         if (t.id == id && !t.dead) {
            t.dead = true;
            return true;
         }
      }

      return false;
   }

   synchronized void clear() {
      for (Task t : this.tasks) {
         t.dead = true;
      }

      this.tasks.clear();
   }

   synchronized int size() {
      int n = 0;
      for (Task t : this.tasks) {
         if (!t.dead) {
            n++;
         }
      }

      return n;
   }

  /** 先在锁里挑出到期的任务，再在锁外调用（调用时会拿脚本锁，避免两把锁交叉）。 */
   void run() {
      long now = System.currentTimeMillis();
      List<Task> due = null;
      synchronized (this) {
         Iterator<Task> it = this.tasks.iterator();
         while (it.hasNext()) {
            Task t = it.next();
            if (t.dead) {
               it.remove();
            } else if (now >= t.due) {
               if (due == null) {
                  due = new ArrayList<>();
               }

               due.add(t);
               if (t.period > 0L) {
  // 卡顿后不补跑积压的次数，直接排到下一个周期
                  t.due = Math.max(t.due + t.period, now + 1L);
               } else {
                  t.dead = true;
                  it.remove();
               }
            }
         }
      }

      if (due != null) {
         for (Task t : due) {
            if (!this.script.active()) {
               return;
            }

            if (t.period <= 0L || !t.dead) {
               this.script.invoke("timer", t.fn, null, new Object[]{t.id}, Script.FRAME_BUDGET);
            }
         }
      }
   }
}
